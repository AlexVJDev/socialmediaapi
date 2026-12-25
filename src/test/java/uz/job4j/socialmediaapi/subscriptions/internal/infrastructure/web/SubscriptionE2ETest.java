package uz.job4j.socialmediaapi.subscriptions.internal.infrastructure.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import uz.job4j.socialmediaapi.E2ETest;
import uz.job4j.socialmediaapi.shared.web.ApiErrorCode;
import uz.job4j.socialmediaapi.shared.web.ApiErrorResponse;
import uz.job4j.socialmediaapi.subscriptions.internal.infrastructure.persistence.jpa.SubscriptionJpaRepository;
import uz.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * E2E-тесты {@code PUT|DELETE /api/v1/subscribes/{followedUserId}}: настоящие HTTP-запросы к запущенному
 * приложению с PostgreSQL в Testcontainers. Каждый тест использует новых случайных пользователей.
 */
@E2ETest
@DisplayName("E2E: подписка и отписка /api/v1/subscribes/{followedUserId}")
class SubscriptionE2ETest extends PostgreSqlIntegrationTest {

    /** URL подписки на пользователя. */
    private static final String SUBSCRIBE = "/api/v1/subscribes/{followedUserId}";

    /** Заголовок текущего пользователя. */
    private static final String USER_HEADER = "X-User-Id";

    /** HTTP-клиент, привязанный к случайному порту запущенного приложения. */
    @Autowired
    private TestRestTemplate restTemplate;

    /** Проверка подписок в БД. */
    @Autowired
    private SubscriptionJpaRepository subscriptionRepository;

    @Test
    @DisplayName("Дважды подписаться: 204, 204, ровно одна связь; дважды отписаться: 204, 204, связи нет")
    void whenSubscribeTwiceAndUnsubscribeTwiceThenOneLinkThenNone() {
        var reader = UUID.randomUUID();
        var author = UUID.randomUUID();

        assertThat(call(HttpMethod.PUT, reader, author, Void.class).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(call(HttpMethod.PUT, reader, author, Void.class).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(subscriptionRepository.countByFollowerIdAndFollowedId(reader, author)).isEqualTo(1);

        assertThat(call(HttpMethod.DELETE, reader, author, Void.class).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(call(HttpMethod.DELETE, reader, author, Void.class).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(subscriptionRepository.countByFollowerIdAndFollowedId(reader, author)).isZero();
    }

    @Test
    @DisplayName("Подписка на себя: 409 SELF_SUBSCRIPTION, связи нет")
    void whenSubscribeToSelfThenConflict() {
        var user = UUID.randomUUID();

        var response = call(HttpMethod.PUT, user, user, ApiErrorResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).usingRecursiveComparison().ignoringFields("title", "instance", "requestId")
                .isEqualTo(new ApiErrorResponse(409, "Нельзя подписаться на самого себя",
                        ApiErrorCode.SELF_SUBSCRIPTION));
        assertThat(subscriptionRepository.countByFollowerId(user)).isZero();
    }

    /**
     * @param <T>      тип тела ответа
     * @param method   {@code PUT} или {@code DELETE}
     * @param follower текущий пользователь — значение заголовка {@code X-User-Id}
     * @param followed пользователь из пути
     * @param type     тип тела ответа
     * @return ответ
     */
    private <T> ResponseEntity<T> call(HttpMethod method, UUID follower, UUID followed, Class<T> type) {
        var headers = new HttpHeaders();
        headers.set(USER_HEADER, follower.toString());
        return restTemplate.exchange(SUBSCRIBE, method, new HttpEntity<>(headers), type, followed);
    }
}
