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
import uz.job4j.socialmediaapi.shared.logging.RequestIdFilter;
import uz.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * E2E-тест структурных логов процесса заявки: по {@code X-Request-Id} из ответа в консоли находится
 * ровно одна JSON-запись события с этим {@code request_id}.
 */
@E2ETest
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("E2E: структурные логи заявок в друзья")
class FriendshipOfferLogE2ETest extends PostgreSqlIntegrationTest {

    /** Базовый URL эндпоинтов заявок в друзья. */
    private static final String BASE = "/api/v1/friendship-offer";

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
     * @return единственная запись этого запроса, у которой есть поле {@code event}
     */
    private static JsonNode event(CapturedOutput output, ResponseEntity<?> response) {
        var requestId = response.getHeaders().getFirst(RequestIdFilter.HEADER);
        assertThat(requestId).isNotBlank();
        var events = output.getOut().lines()
                .filter(line -> line.startsWith("{") && line.contains(requestId))
                .map(JSON::readTree)
                .filter(entry -> requestId.equals(entry.path(RequestIdFilter.MDC_KEY).asString()))
                .filter(entry -> entry.has("event"))
                .toList();
        assertThat(events).hasSize(1);
        return events.getFirst();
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
