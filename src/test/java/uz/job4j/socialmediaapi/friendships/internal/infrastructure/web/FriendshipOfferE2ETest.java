package uz.job4j.socialmediaapi.friendships.internal.infrastructure.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import uz.job4j.socialmediaapi.E2ETest;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.persistence.jpa.FriendshipOfferJpaRepository;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.request.CreateFriendshipOfferWebRequest;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.response.CreateFriendshipOfferWebResponse;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.response.FriendshipOfferCursorWebResponse;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.response.FriendshipOfferPageWebResponse;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.response.FriendshipOfferWebResponse;
import uz.job4j.socialmediaapi.shared.web.ApiErrorCode;
import uz.job4j.socialmediaapi.shared.web.ApiErrorResponse;
import uz.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * E2E-тесты API заявок в друзья ({@code docs/api/modules/friendships.yaml}): настоящие HTTP-запросы
 * к запущенному приложению с PostgreSQL в Testcontainers. Одна вложенная группа на операцию:
 * успешные запросы, ошибки валидации и запрещённые переходы статусов
 * ({@code PENDING → ACCEPTED | REJECTED}, решённую заявку нельзя решить повторно).
 * Каждый тест использует новых случайных пользователей, поэтому тесты не зависят друг от друга и от порядка.
 */
@E2ETest
@DisplayName("E2E: API заявок в друзья /api/v1/friendship-offer")
class FriendshipOfferE2ETest extends PostgreSqlIntegrationTest {

    /** Базовый URL эндпоинтов заявок в друзья. */
    private static final String BASE = "/api/v1/friendship-offer";

    /** Ожидаемое тело {@code 400} для некорректного тела или параметров (пример из контракта). */
    private static final ApiErrorResponse INVALID_REQUEST =
            new ApiErrorResponse(400, "Некорректное тело или параметры запроса", ApiErrorCode.VALIDATION_ERROR);

    /** Заголовок текущего пользователя. */
    private static final String USER_HEADER = "X-User-Id";

    /** Текущий пользователь в проверках некорректного тела. */
    private static final UUID SELF = UUID.randomUUID();

    /** Ожидаемое тело {@code 401}: нет текущего пользователя (пример контракта {@code responses/unauthorized.yaml}). */
    private static final ApiErrorResponse UNAUTHORIZED =
            new ApiErrorResponse(401, "Пользователь не определён", ApiErrorCode.UNAUTHORIZED);

    /** Ожидаемое тело {@code 200} для повторной или встречной заявки, пока заявка пары ждёт решения. */
    private static final ApiErrorResponse ALREADY_PENDING =
            new ApiErrorResponse(200, "Предложение дружбы уже отправлено",
                    ApiErrorCode.FRIENDSHIP_OFFER_ALREADY_PENDING);

    /** Ожидаемое тело {@code 404}: заявки нет или действующий пользователь не её получатель. */
    private static final ApiErrorResponse NOT_FOUND =
            new ApiErrorResponse(404, "Предложение дружбы не найдено", ApiErrorCode.FRIENDSHIP_OFFER_NOT_FOUND);

    /** Ожидаемое тело {@code 409} для отклонённой заявки. */
    private static final ApiErrorResponse ALREADY_REJECTED =
            new ApiErrorResponse(409, "Предложение дружбы уже отклонено",
                    ApiErrorCode.FRIENDSHIP_OFFER_ALREADY_REJECTED);

    /** Ожидаемое тело {@code 409} для заявки самому себе. */
    private static final ApiErrorResponse TO_SELF =
            new ApiErrorResponse(409, "Нельзя предложить дружбу самому себе.", ApiErrorCode.FRIENDSHIP_OFFER_TO_SELF);

    /**
     * Поля тела, которые сравнение не учитывает: {@code title} и {@code instance} заполняет Spring,
     * {@code requestId} у каждого запроса свой (проверяет {@code FriendshipOfferLogE2ETest}),
     * {@code violations} проверяет {@code FriendshipOfferControllerTest}.
     */
    private static final String[] IGNORED_FIELDS = {"title", "instance", "requestId", "violations"};

    /** HTTP-клиент, привязанный к случайному порту запущенного приложения. */
    @Autowired
    private TestRestTemplate restTemplate;

    /** Репозиторий заявок: готовит заявку в БД в обход API и читает её после запроса. */
    @Autowired
    private FriendshipOfferJpaRepository offerRepository;

    @Nested
    @DisplayName("POST /create")
    class Create {

        @Test
        @DisplayName("Новая пара: 201 и заявка PENDING")
        void whenNewPairThenCreatedPending() {
            var fromUserId = UUID.randomUUID();
            var toUserId = UUID.randomUUID();

            var response = restTemplate.postForEntity(BASE + "/create",
                    asUser(fromUserId, new CreateFriendshipOfferWebRequest(toUserId)),
                    CreateFriendshipOfferWebResponse.class);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            var expected = new CreateFriendshipOfferWebResponse()
                    .fromUserId(fromUserId)
                    .toUserId(toUserId)
                    .status(CreateFriendshipOfferWebResponse.StatusEnum.PENDING);
            assertThat(response.getBody())
                    .usingRecursiveComparison()
                    .ignoringFields("id", "createdAt")
                    .isEqualTo(expected);
            assert response.getBody() != null;
            assertThat(response.getBody().getId()).isNotNull();
            assertThat(response.getBody().getCreatedAt()).isNotNull();
        }

        @Test
        @DisplayName("Повтор той же заявки, пока она PENDING: 200 FRIENDSHIP_OFFER_ALREADY_PENDING")
        void whenRepeatedWhilePendingThenAlreadyPending() {
            var fromUserId = UUID.randomUUID();
            var toUserId = UUID.randomUUID();
            createOffer(fromUserId, toUserId);

            expectError(create(fromUserId, toUserId), HttpStatus.OK, ALREADY_PENDING);
        }

        @Test
        @DisplayName("Встречная заявка, пока первая PENDING: 200 FRIENDSHIP_OFFER_ALREADY_PENDING")
        void whenCounterOfferWhilePendingThenAlreadyPending() {
            var fromUserId = UUID.randomUUID();
            var toUserId = UUID.randomUUID();
            createOffer(fromUserId, toUserId);

            expectError(create(toUserId, fromUserId), HttpStatus.OK, ALREADY_PENDING);
        }

        @Test
        @DisplayName("Заявка пары уже REJECTED в БД: 409 FRIENDSHIP_OFFER_ALREADY_REJECTED, заявка не изменилась")
        void whenRejectedOfferSavedThenCreateConflictAndOfferKept() {
            var offerId = UUID.randomUUID();
            var fromUserId = UUID.randomUUID();
            var toUserId = UUID.randomUUID();
            var decidedAt = Instant.parse("2026-01-15T10:00:00.123456Z");
            offerRepository.create(offerId, fromUserId, toUserId, FriendshipOfferStatus.REJECTED.name(), decidedAt);
            var saved = offerRepository.findById(offerId).orElseThrow();
            assertThat(saved.getStatus()).isEqualTo(FriendshipOfferStatus.REJECTED);
            assertThat(saved.getCreatedAt()).isEqualTo(decidedAt);
            assertThat(saved.getUpdatedAt()).isEqualTo(decidedAt);

            expectError(create(fromUserId, toUserId), HttpStatus.CONFLICT, ALREADY_REJECTED);

            assertThat(offerRepository.findById(offerId))
                    .get()
                    .usingRecursiveComparison()
                    .isEqualTo(saved);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidBodies")
        @DisplayName("Некорректное тело: 400 VALIDATION_ERROR")
        void whenInvalidBodyThenBadRequest(String situation, String body) {
            expectError(postJson("/create", SELF, body), HttpStatus.BAD_REQUEST, INVALID_REQUEST);
        }

        /**
         * @return ситуация и тело запроса для некорректных запросов create из контракта;
         *         текущий пользователь — {@link #SELF}
         */
        static Stream<Arguments> invalidBodies() {
            return Stream.of(
                    Arguments.of("нет toUserId", "{}"),
                    Arguments.of("toUserId null", "{\"toUserId\":null}"),
                    Arguments.of("toUserId не UUID", "{\"toUserId\":\"x\"}")
            );
        }

        @Test
        @DisplayName("Заявка самому себе (toUserId = X-User-Id): 409 FRIENDSHIP_OFFER_TO_SELF")
        void whenOfferToSelfThenConflict() {
            expectError(postJson("/create", SELF, "{\"toUserId\":\"%s\"}".formatted(SELF)),
                    HttpStatus.CONFLICT, TO_SELF);
        }

        @Test
        @DisplayName("Без X-User-Id: 401 UNAUTHORIZED, заявка не создаётся")
        void whenNoCurrentUserThenUnauthorized() {
            var response = restTemplate.postForEntity(BASE + "/create",
                    new CreateFriendshipOfferWebRequest(UUID.randomUUID()), ApiErrorResponse.class);

            expectError(response, HttpStatus.UNAUTHORIZED, UNAUTHORIZED);
        }
    }

    @Nested
    @DisplayName("GET /{offerId}")
    class GetById {

        @Test
        @DisplayName("PENDING-заявка: 200 и все поля, updatedAt = createdAt")
        void whenPendingOfferThenOk() {
            var offer = createOffer(UUID.randomUUID(), UUID.randomUUID());

            var response = getOffer(offer.getId().toString(), FriendshipOfferWebResponse.class);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isEqualTo(pending(offer));
        }

        @Test
        @DisplayName("Заявки нет: 404 FRIENDSHIP_OFFER_NOT_FOUND")
        void whenOfferMissingThenNotFound() {
            expectError(getOffer(UUID.randomUUID().toString(), ApiErrorResponse.class),
                    HttpStatus.NOT_FOUND, NOT_FOUND);
        }

        @Test
        @DisplayName("id не UUID: 400 VALIDATION_ERROR")
        void whenIdNotUuidThenBadRequest() {
            expectError(getOffer("42", ApiErrorResponse.class), HttpStatus.BAD_REQUEST, INVALID_REQUEST);
        }

        private <T> ResponseEntity<T> getOffer(String offerId, Class<T> type) {
            return restTemplate.getForEntity(BASE + "/{offerId}", type, offerId);
        }
    }

    @Nested
    @DisplayName("GET (страница заявок текущего пользователя)")
    class GetPage {

        @Test
        @DisplayName("INCOMING: новые первыми, next — последняя заявка, по next — дальше; исходящие не попадают")
        void whenIncomingPagedThenNewestFirstAndNextLeadsOn() {
            var user = UUID.randomUUID();
            var first = pending(createOffer(UUID.randomUUID(), user));
            var second = pending(createOffer(UUID.randomUUID(), user));
            var third = pending(createOffer(UUID.randomUUID(), user));
            createOffer(user, UUID.randomUUID());

            var page = getPage(user, "?direction=INCOMING&limit=2");
            assertThat(page.getOffers()).containsExactly(third, second);
            assertThat(page.getNext())
                    .isEqualTo(new FriendshipOfferCursorWebResponse(second.getCreatedAt(), second.getId()));

            var last = getPage(user, "?direction=INCOMING&limit=2&afterCreatedAt={createdAt}&afterId={id}",
                    page.getNext().getCreatedAt(), page.getNext().getId());
            assertThat(last).isEqualTo(new FriendshipOfferPageWebResponse(List.of(first), null));
        }

        @Test
        @DisplayName("Нет заявок: 200, пустая страница и next = null")
        void whenNoOffersThenEmptyPage() {
            assertThat(getPage(UUID.randomUUID(), "?direction=INCOMING"))
                    .isEqualTo(new FriendshipOfferPageWebResponse(List.of(), null));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "",
                "?direction=FOO",
                "?direction=INCOMING&status=FOO",
                "?direction=INCOMING&limit=0",
                "?direction=INCOMING&limit=101",
                "?direction=INCOMING&afterCreatedAt=2026-10-12T10:15:00Z"
        })
        @DisplayName("Нет direction или некорректные параметры: 400 VALIDATION_ERROR")
        void whenInvalidParamsThenBadRequest(String query) {
            expectError(get(UUID.randomUUID().toString(), query, ApiErrorResponse.class),
                    HttpStatus.BAD_REQUEST, INVALID_REQUEST);
        }

        @Test
        @DisplayName("Без X-User-Id: 401 UNAUTHORIZED")
        void whenNoCurrentUserThenUnauthorized() {
            expectError(restTemplate.getForEntity(BASE + "?direction=INCOMING", ApiErrorResponse.class),
                    HttpStatus.UNAUTHORIZED, UNAUTHORIZED);
        }

        private FriendshipOfferPageWebResponse getPage(UUID user, String query, Object... uriVariables) {
            var response = get(user.toString(), query, FriendshipOfferPageWebResponse.class, uriVariables);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assert response.getBody() != null;
            return response.getBody();
        }

        private <T> ResponseEntity<T> get(String user, String query, Class<T> type, Object... uriVariables) {
            var headers = new HttpHeaders();
            headers.set(USER_HEADER, user);
            return restTemplate.exchange(BASE + query, HttpMethod.GET, new HttpEntity<>(headers), type, uriVariables);
        }
    }

    private CreateFriendshipOfferWebResponse createOffer(UUID fromUserId, UUID toUserId) {
        var response = restTemplate.postForEntity(BASE + "/create",
                asUser(fromUserId, new CreateFriendshipOfferWebRequest(toUserId)),
                CreateFriendshipOfferWebResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    private ResponseEntity<ApiErrorResponse> create(UUID fromUserId, UUID toUserId) {
        return restTemplate.postForEntity(BASE + "/create",
                asUser(fromUserId, new CreateFriendshipOfferWebRequest(toUserId)), ApiErrorResponse.class);
    }

    private ResponseEntity<ApiErrorResponse> postJson(String path, UUID user, String json) {
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(USER_HEADER, user.toString());
        return restTemplate.postForEntity(BASE + path, new HttpEntity<>(json, headers), ApiErrorResponse.class);
    }

    /**
     * @param <T>  тип тела
     * @param user текущий пользователь — значение заголовка {@code X-User-Id}
     * @param body тело запроса
     * @return запрос с заголовком текущего пользователя
     */
    private static <T> HttpEntity<T> asUser(UUID user, T body) {
        var headers = new HttpHeaders();
        headers.set(USER_HEADER, user.toString());
        return new HttpEntity<>(body, headers);
    }

    private static FriendshipOfferWebResponse pending(CreateFriendshipOfferWebResponse offer) {
        return new FriendshipOfferWebResponse(offer.getId(), offer.getFromUserId(), offer.getToUserId(),
                FriendshipOfferWebResponse.StatusEnum.PENDING, offer.getCreatedAt(), offer.getCreatedAt());
    }

    private static void expectError(ResponseEntity<?> response, HttpStatus status, ApiErrorResponse expected) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(response.getBody()).usingRecursiveComparison().ignoringFields(IGNORED_FIELDS).isEqualTo(expected);
    }
}
