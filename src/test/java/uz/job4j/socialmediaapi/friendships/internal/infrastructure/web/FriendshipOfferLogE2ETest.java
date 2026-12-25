package uz.job4j.socialmediaapi.friendships.internal.infrastructure.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import uz.job4j.socialmediaapi.E2ETest;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.request.CreateFriendshipOfferWebRequest;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.request.DecideFriendshipOfferWebRequest;
import uz.job4j.socialmediaapi.shared.logging.HttpAccessLogFilter;
import uz.job4j.socialmediaapi.shared.logging.RequestIdFilter;
import uz.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * E2E-тест структурных логов процесса заявки: по {@code X-Request-Id} из ответа в консоли находится
 * ровно одна JSON-запись события с этим {@code request_id}; отдельно — запись об итоге HTTP-запроса.
 */
@E2ETest
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("E2E: структурные логи заявок в друзья")
class FriendshipOfferLogE2ETest extends PostgreSqlIntegrationTest {

    /** Базовый URL эндпоинтов заявок в друзья. */
    private static final String BASE = "/api/v1/friendship-offer";

    /** URL списка друзей. */
    private static final String FRIENDS = "/api/v1/friendships";

    /** Читает JSON-записи лога и тело созданной заявки. */
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** HTTP-клиент, привязанный к случайному порту запущенного приложения. */
    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    @DisplayName("Создание, принятие, отказ и отклонение: запись события находится по X-Request-Id ответа")
    void whenOfferProcessedThenEventsFoundByRequestId(CapturedOutput output) {
        var fromUserId = UUID.randomUUID();
        var toUserId = UUID.randomUUID();

        var created = create(fromUserId, toUserId);
        var offerId = offerId(created);
        expectSuccess(event(output, created),
                "friendship_offer_created", "create_friendship_offer", fromUserId, offerId);

        var accepted = decide("/accept", toUserId, offerId);
        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        expectSuccess(event(output, accepted),
                "friendship_offer_accepted", "accept_friendship_offer", toUserId, offerId);

        var refused = decide("/reject", toUserId, offerId);
        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        var failure = event(output, refused);
        expectField(failure, "level", "WARN");
        expectField(failure, "event", "friendship_offer_failed");
        expectField(failure, "operation", "reject_friendship_offer");
        expectField(failure, "result", "conflict");
        expectField(failure, "code", "FRIENDSHIP_OFFER_ALREADY_ACCEPTED");

        var otherUserId = UUID.randomUUID();
        var otherOfferId = offerId(create(fromUserId, otherUserId));
        var rejected = decide("/reject", otherUserId, otherOfferId);
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        expectSuccess(event(output, rejected),
                "friendship_offer_rejected", "reject_friendship_offer", otherUserId, otherOfferId);
    }

    @Test
    @DisplayName("X-Request-Id клиента: корректный принимается, короткий заменяется UUID; "
            + "заголовок, тело и лог совпадают")
    void whenClientSendsRequestIdThenSameIdInHeaderBodyAndLog(CapturedOutput output) {
        var accepted = offerToSelf("client-req-0001");
        assertThat(accepted.getHeaders().getFirst(RequestIdFilter.HEADER)).isEqualTo("client-req-0001");
        expectSameIdInBodyAndLog(output, accepted);

        var replaced = offerToSelf("abc");
        var generated = replaced.getHeaders().getFirst(RequestIdFilter.HEADER);
        assertThat(generated).isNotNull();
        assertThat(UUID.fromString(generated)).hasToString(generated);
        expectSameIdInBodyAndLog(output, replaced);
    }

    @Test
    @DisplayName("Чтение друзей: friends_listed с числом друзей и итог HTTP-запроса с одним request_id")
    void whenFriendsReadThenListedAndHttpResultLogged(CapturedOutput output) {
        var fromUserId = UUID.randomUUID();
        var toUserId = UUID.randomUUID();
        decide("/accept", toUserId, offerId(create(fromUserId, toUserId)));

        var response = restTemplate.getForEntity(
                FRIENDS + "?userId={userId}&limit=5", String.class, toUserId);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);

        var listed = event(output, response);
        expectField(listed, "level", "INFO");
        expectField(listed, "event", "friends_listed");
        expectField(listed, "operation", "list_friends");
        expectField(listed, "result", "success");
        expectField(listed, "user_id", toUserId.toString());
        assertThat(listed.path("limit").asInt()).isEqualTo(5);
        assertThat(listed.path("result_count").asInt()).isEqualTo(1);
        assertThat(listed.has("after_id")).isFalse();

        var http = httpResult(output, response);
        expectField(http, "method", "GET");
        expectField(http, "path", FRIENDS);
        assertThat(http.path("status").asInt()).isEqualTo(200);
        assertThat(http.has("duration_ms")).isTrue();
    }

    private ResponseEntity<String> offerToSelf(String requestId) {
        var userId = UUID.randomUUID();
        var headers = new HttpHeaders();
        headers.set("X-User-Id", userId.toString());
        headers.set(RequestIdFilter.HEADER, requestId);
        var response = restTemplate.postForEntity(BASE + "/create",
                new HttpEntity<>(new CreateFriendshipOfferWebRequest(userId), headers), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        return response;
    }

    private static void expectSameIdInBodyAndLog(CapturedOutput output, ResponseEntity<String> response) {
        var requestId = response.getHeaders().getFirst(RequestIdFilter.HEADER);
        expectField(JSON.readTree(response.getBody()), "requestId", requestId);
        var failure = event(output, response);
        expectField(failure, RequestIdFilter.MDC_KEY, requestId);
        expectField(failure, "event", "friendship_offer_failed");
        expectField(failure, "code", "FRIENDSHIP_OFFER_TO_SELF");
    }

    private ResponseEntity<String> create(UUID fromUserId, UUID toUserId) {
        var response = post("/create", fromUserId, new CreateFriendshipOfferWebRequest(toUserId));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response;
    }

    private ResponseEntity<String> decide(String path, UUID actorId, UUID offerId) {
        return post(path, actorId, new DecideFriendshipOfferWebRequest(offerId));
    }

    private ResponseEntity<String> post(String path, UUID userId, Object body) {
        var headers = new HttpHeaders();
        headers.set("X-User-Id", userId.toString());
        return restTemplate.postForEntity(BASE + path, new HttpEntity<>(body, headers), String.class);
    }

    private static UUID offerId(ResponseEntity<String> created) {
        return UUID.fromString(JSON.readTree(created.getBody()).path("id").asString());
    }

    /**
     * @param output   вывод консоли с начала теста
     * @param response ответ, по заголовку которого ищется запись
     * @return единственная запись события процесса у этого запроса; итог HTTP-запроса не учитывается
     */
    private static JsonNode event(CapturedOutput output, ResponseEntity<?> response) {
        var events = entries(output, response).stream()
                .filter(entry -> !isHttpResult(entry))
                .toList();
        assertThat(events).hasSize(1);
        return events.getFirst();
    }

    /**
     * Итог HTTP-запроса пишется после отправки ответа, поэтому запись нужно дождаться.
     *
     * @param output   вывод консоли с начала теста
     * @param response ответ, по заголовку которого ищется запись
     * @return единственная запись об итоге этого запроса
     */
    private static JsonNode httpResult(CapturedOutput output, ResponseEntity<?> response) {
        return await().atMost(Duration.ofSeconds(5)).until(
                () -> entries(output, response).stream()
                        .filter(FriendshipOfferLogE2ETest::isHttpResult)
                        .toList(),
                found -> found.size() == 1).getFirst();
    }

    private static boolean isHttpResult(JsonNode entry) {
        return HttpAccessLogFilter.EVENT.equals(entry.path("event").asString());
    }

    /**
     * @param output   вывод консоли с начала теста
     * @param response ответ, по заголовку которого ищется запись
     * @return все записи запроса, у которых есть поле {@code event}
     */
    private static List<JsonNode> entries(CapturedOutput output, ResponseEntity<?> response) {
        var requestId = response.getHeaders().getFirst(RequestIdFilter.HEADER);
        assertThat(requestId).isNotBlank();
        return output.getOut().lines()
                .filter(line -> line.startsWith("{") && line.endsWith("}") && line.contains(requestId))
                .map(JSON::readTree)
                .filter(entry -> requestId.equals(entry.path(RequestIdFilter.MDC_KEY).asString()))
                .filter(entry -> entry.has("event"))
                .toList();
    }

    private static void expectSuccess(JsonNode entry, String event, String operation, UUID actorId, UUID offerId) {
        expectField(entry, "level", "INFO");
        expectField(entry, "event", event);
        expectField(entry, "operation", operation);
        expectField(entry, "result", "success");
        expectField(entry, "actor_id", actorId.toString());
        expectField(entry, "friendship_offer_id", offerId.toString());
    }

    private static void expectField(JsonNode entry, String field, String expected) {
        assertThat(entry.path(field).asString()).as(field).isEqualTo(expected);
    }
}
