package uz.job4j.socialmediaapi.friendships.internal.infrastructure.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import uz.job4j.socialmediaapi.E2ETest;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.persistence.jpa.FriendshipJpaRepository;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.persistence.jpa.FriendshipOfferJpaRepository;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.request.CreateFriendshipOfferWebRequest;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.request.DecideFriendshipOfferWebRequest;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.response.CreateFriendshipOfferWebResponse;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.response.FriendPageWebResponse;
import uz.job4j.socialmediaapi.shared.web.ApiErrorCode;
import uz.job4j.socialmediaapi.shared.web.ApiErrorResponse;
import uz.job4j.socialmediaapi.subscriptions.internal.infrastructure.persistence.jpa.SubscriptionJpaRepository;
import uz.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * E2E-тесты {@code GET /api/v1/friendships} и {@code DELETE /api/v1/friendships/{friendId}}:
 * настоящие HTTP-запросы к запущенному приложению с PostgreSQL
 * в Testcontainers. Каждый тест использует новых случайных пользователей.
 */
@E2ETest
@DisplayName("E2E: друзья /api/v1/friendships")
class FriendshipE2ETest extends PostgreSqlIntegrationTest {

    /** URL страницы друзей. */
    private static final String FRIENDS = "/api/v1/friendships";

    /** URL заявок в друзья. */
    private static final String OFFERS = "/api/v1/friendship-offer";

    /** Заголовок текущего пользователя. */
    private static final String USER_HEADER = "X-User-Id";

    /** HTTP-клиент, привязанный к случайному порту запущенного приложения. */
    @Autowired
    private TestRestTemplate restTemplate;

    /** Проверка заявок в БД. */
    @Autowired
    private FriendshipOfferJpaRepository offerRepository;

    /** Проверка дружб в БД. */
    @Autowired
    private FriendshipJpaRepository friendshipRepository;

    /** Проверка подписок в БД. */
    @Autowired
    private SubscriptionJpaRepository subscriptionRepository;

    @Test
    @DisplayName("Нет друзей (или неизвестный пользователь): 200, пустая страница и next = null")
    void whenNoFriendsThenEmptyPage() {
        assertThat(getPage(UUID.randomUUID())).isEqualTo(new FriendPageWebResponse(List.of(), null));
    }

    @Test
    @DisplayName("userId не UUID: 400 VALIDATION_ERROR")
    void whenUserIdNotUuidThenBadRequest() {
        var response = restTemplate.getForEntity(FRIENDS + "?userId=abc", ApiErrorResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(response.getBody()).usingRecursiveComparison().ignoringFields("title", "instance", "requestId")
                .isEqualTo(new ApiErrorResponse(400, "Некорректное тело или параметры запроса",
                        ApiErrorCode.VALIDATION_ERROR));
    }

    @Test
    @DisplayName("Алиса удаляет Бориса: 204; дружбы и подписки Алиса → Борис нет, Борис → Алиса есть, заявка ACCEPTED")
    void whenRemoveFriendThenFriendshipAndOwnSubscriptionDeleted() {
        var alice = UUID.randomUUID();
        var boris = UUID.randomUUID();
        var offer = restTemplate.postForEntity(OFFERS + "/create",
                asUser(alice, new CreateFriendshipOfferWebRequest(boris)), CreateFriendshipOfferWebResponse.class);
        assertThat(offer.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assert offer.getBody() != null;
        var offerId = offer.getBody().getId();
        var accept = restTemplate.postForEntity(OFFERS + "/accept",
                asUser(boris, new DecideFriendshipOfferWebRequest(offerId)), Void.class);
        assertThat(accept.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(friendshipRepository.countByFriendshipOfferId(offerId)).isEqualTo(1);

        var response = restTemplate.exchange(FRIENDS + "/{friendId}", HttpMethod.DELETE,
                asUser(alice, null), Void.class, boris);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(friendshipRepository.countByFriendshipOfferId(offerId)).isZero();
        assertThat(subscriptionRepository.countByFollowerIdAndFollowedId(alice, boris)).isZero();
        assertThat(subscriptionRepository.countByFollowerIdAndFollowedId(boris, alice)).isEqualTo(1);
        assertThat(offerRepository.findById(offerId)).get()
                .extracting("status").isEqualTo(FriendshipOfferStatus.ACCEPTED);
    }

    private FriendPageWebResponse getPage(UUID userId) {
        var response = restTemplate.getForEntity(FRIENDS + "?userId={userId}", FriendPageWebResponse.class, userId);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assert response.getBody() != null;
        return response.getBody();
    }

    /**
     * @param <T>  тип тела
     * @param user текущий пользователь — значение заголовка {@code X-User-Id}
     * @param body тело запроса, {@code null} — без тела
     * @return запрос с заголовком текущего пользователя
     */
    private static <T> HttpEntity<T> asUser(UUID user, T body) {
        var headers = new HttpHeaders();
        headers.set(USER_HEADER, user.toString());
        return new HttpEntity<>(body, headers);
    }
}
