package ru.job4j.socialmediaapi.friendships.internal.infrastructure.web;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import ru.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;
import ru.job4j.socialmediaapi.friendships.internal.infrastructure.persistence.jpa.FriendshipOfferJpaRepository;
import ru.job4j.socialmediaapi.subscriptions.internal.infrastructure.persistence.jpa.SubscriptionJpaRepository;
import ru.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.time.OffsetDateTime;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("POST /api/v1/friendship-offer/create: ответы и ошибки по friendship_transitions.puml")
class FriendshipOfferControllerTest extends PostgreSqlIntegrationTest {

    /** Базовый URL операций с заявками в друзья. */
    private static final String BASE = "/api/v1/friendship-offer";

    /** Заголовок с текущим пользователем: отправитель, принимающий или отклоняющий заявку. */
    private static final String USER_HEADER = "X-User-Id";

    /** URL создания заявки. */
    private static final String CREATE = BASE + "/create";

    /** MockMvc: вызовы API без запущенного сервера. */
    @Autowired
    private MockMvc mockMvc;

    /** Чтение заявок через Spring Data JPA: результат HTTP-запроса проверяется по сохранённой строке. */
    @Autowired
    private FriendshipOfferJpaRepository offers;

    /** Подписки (JPA-репозиторий модуля subscriptions) — для проверки данных. */
    @Autowired
    private SubscriptionJpaRepository subscriptionRepository;

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "нет toUserId                | {}",
            "toUserId null               | {\"toUserId\":null}"
    })
    @DisplayName("create без toUserId: 400 VALIDATION_ERROR, в violations поле toUserId, заявка не создаётся")
    void whenCreateWithoutToUserIdThenViolation(String situation, String template) throws Exception {
        var fromUserId = UUID.randomUUID();

        expectError(create(fromUserId, template), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.violations.length()").value(1))
                .andExpect(jsonPath("$.violations[0].field").value("toUserId"))
                .andExpect(jsonPath("$.violations[0].message").value("Поле обязательно"));

        assertThat(offersFrom(fromUserId)).isZero();
        assertThat(subscriptionsOf(fromUserId)).isZero();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "toUserId не UUID            | {\"toUserId\":\"not-a-uuid\"}",
            "toUserId пустая строка      | {\"toUserId\":\"\"}",
            "toUserId UUID без дефисов   | {\"toUserId\":\"0b6f3c9e6a1d4c2e9f5a2d7b8e1c4a01\"}",
            "toUserId число, не строка   | {\"toUserId\":123}"
    })
    @DisplayName("create с пустым или не UUID toUserId: 400 VALIDATION_ERROR, "
            + "заявка и подписка не создаются")
    void whenCreateWithInvalidIdsThenBadRequest(String situation, String template) throws Exception {
        var fromUserId = UUID.randomUUID();

        expectError(create(fromUserId, template), 400, "VALIDATION_ERROR");

        assertThat(offersFrom(fromUserId)).isZero();
        assertThat(subscriptionsOf(fromUserId)).isZero();
    }

    @Test
    @DisplayName("Повреждённый JSON: 400 MALFORMED_JSON")
    void whenBodyNotJsonThenMalformedJson() throws Exception {
        expectError(create(UUID.randomUUID(), "{not json"), 400, "MALFORMED_JSON");
    }

    @Test
    @DisplayName("Неподдерживаемый метод (PUT /create): штатный 405 Spring, Allow содержит POST")
    void whenUnsupportedMethodThenMethodNotAllowed() throws Exception {
        mockMvc.perform(put(CREATE))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", containsString("POST")));
    }

    @Test
    @DisplayName("Заявка самому себе (toUserId = X-User-Id): 409 FRIENDSHIP_OFFER_TO_SELF, "
            + "заявка и подписка не создаются")
    void whenOfferToSelfThenConflict() throws Exception {
        var userId = UUID.randomUUID();

        expectError(create(userId, body(userId)), 409, "FRIENDSHIP_OFFER_TO_SELF");
        assertThat(offersFrom(userId)).isZero();
        assertThat(subscriptionsOf(userId)).isZero();
    }

    @Test
    @DisplayName("Новая заявка: 201, PENDING, создаются заявка и подписка инициатора на получателя")
    void whenNewOfferThenCreated() throws Exception {
        var fromUserId = UUID.randomUUID();
        var toUserId = UUID.randomUUID();

        var json = create(fromUserId, body(toUserId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fromUserId").value(fromUserId.toString()))
                .andExpect(jsonPath("$.toUserId").value(toUserId.toString()))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.updatedAt").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        var stored = offers.findById(UUID.fromString(JsonPath.read(json, "$.id"))).orElseThrow();
        assertThat(stored.getFromUserId()).isEqualTo(fromUserId);
        assertThat(stored.getToUserId()).isEqualTo(toUserId);
        assertThat(stored.getStatus()).isEqualTo(FriendshipOfferStatus.PENDING);
        assertThat(OffsetDateTime.parse(JsonPath.read(json, "$.createdAt")).toInstant())
                .isEqualTo(stored.getCreatedAt());
        assertThat(subscriptions(fromUserId, toUserId)).isOne();
    }

    @Test
    @DisplayName("Повтор заявки в статусе PENDING: 200 FRIENDSHIP_OFFER_ALREADY_PENDING, данные не меняются")
    void whenRepeatPendingOfferThenOkWithPendingCode() throws Exception {
        var fromUserId = UUID.randomUUID();
        var toUserId = UUID.randomUUID();
        var offerId = createOffer(fromUserId, toUserId);
        var created = offers.findById(offerId).orElseThrow();

        expectError(create(fromUserId, body(toUserId)), 200, "FRIENDSHIP_OFFER_ALREADY_PENDING");

        assertThat(offersFrom(fromUserId)).isOne();
        assertThat(offers.findById(offerId).orElseThrow()).usingRecursiveComparison().isEqualTo(created);
        assertThat(subscriptions(fromUserId, toUserId)).isOne();
    }

    @Test
    @DisplayName("Встречная заявка при PENDING: 200 FRIENDSHIP_OFFER_ALREADY_PENDING, "
            + "заявка пары одна, подписки получателя на инициатора нет")
    void whenCounterOfferPendingThenOkWithPendingCode() throws Exception {
        var aliceId = UUID.randomUUID();
        var borisId = UUID.randomUUID();
        create(aliceId, body(borisId)).andExpect(status().isCreated());

        expectError(create(borisId, body(aliceId)), 200, "FRIENDSHIP_OFFER_ALREADY_PENDING");

        assertThat(offersFrom(aliceId)).isOne();
        assertThat(offersFrom(borisId)).isZero();
        assertThat(offerStatus(aliceId, borisId)).isEqualTo("PENDING");
        assertThat(subscriptions(aliceId, borisId)).isOne();
        assertThat(subscriptions(borisId, aliceId)).isZero();
    }

    @ParameterizedTest
    @CsvSource({
            "ACCEPTED, FRIENDSHIP_OFFER_ALREADY_ACCEPTED",
            "REJECTED, FRIENDSHIP_OFFER_ALREADY_REJECTED"
    })
    @DisplayName("Встречная заявка при ACCEPTED/REJECTED: 409 с кодом статуса заявки пары, данные не меняются")
    void whenCounterOfferDecidedThenConflict(String offerStatus, String code) throws Exception {
        var aliceId = UUID.randomUUID();
        var borisId = UUID.randomUUID();
        create(aliceId, body(borisId)).andExpect(status().isCreated());
        decide(aliceId, borisId, offerStatus);

        expectError(create(borisId, body(aliceId)), 409, code);

        assertThat(offersFrom(borisId)).isZero();
        assertThat(offerStatus(aliceId, borisId)).isEqualTo(offerStatus);
        assertThat(subscriptions(borisId, aliceId)).isZero();
    }

    @ParameterizedTest
    @CsvSource({
            "ACCEPTED, FRIENDSHIP_OFFER_ALREADY_ACCEPTED",
            "REJECTED, FRIENDSHIP_OFFER_ALREADY_REJECTED"
    })
    @DisplayName("Повтор ACCEPTED/REJECTED: 409 с кодом статуса существующей заявки и instance, данные не меняются")
    void whenRepeatOfferThenConflict(String offerStatus, String code) throws Exception {
        var fromUserId = UUID.randomUUID();
        var toUserId = UUID.randomUUID();
        create(fromUserId, body(toUserId)).andExpect(status().isCreated());
        decide(fromUserId, toUserId, offerStatus);

        expectError(create(fromUserId, body(toUserId)), 409, code)
                .andExpect(jsonPath("$.instance").value(CREATE));

        assertThat(offersFrom(fromUserId)).isOne();
        assertThat(offerStatus(fromUserId, toUserId)).isEqualTo(offerStatus);
        assertThat(subscriptions(fromUserId, toUserId)).isOne();
    }

    private UUID createOffer(UUID fromUserId, UUID toUserId) throws Exception {
        var json = create(fromUserId, body(toUserId))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(json, "$.id"));
    }

    private ResultActions create(UUID fromUserId, String json) throws Exception {
        return mockMvc.perform(post(CREATE)
                .header(USER_HEADER, fromUserId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private static ResultActions expectError(ResultActions actions, int status, String code) throws Exception {
        return actions.andExpect(status().is(status))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }

    private static String body(UUID toUserId) {
        return "{\"toUserId\":\"%s\"}".formatted(toUserId);
    }

    /**
     * Решение получателя по заявке для подготовки данных: тот же условный {@code UPDATE}, что и в сценариях.
     *
     * @param fromUserId отправитель заявки
     * @param toUserId   получатель заявки
     * @param status     новый статус ({@code ACCEPTED} или {@code REJECTED})
     */
    private void decide(UUID fromUserId, UUID toUserId, String status) {
        var offerId = offers.findByFromUserIdAndToUserId(fromUserId, toUserId).orElseThrow().getId();
        offers.updateStatusIfPending(offerId, toUserId, FriendshipOfferStatus.valueOf(status), Instant.now());
    }

    private long offersFrom(UUID userId) {
        return offers.countByFromUserId(userId);
    }

    private long subscriptionsOf(UUID followerId) {
        return subscriptionRepository.countByFollowerId(followerId);
    }

    private long subscriptions(UUID followerId, UUID followedId) {
        return subscriptionRepository.countByFollowerIdAndFollowedId(followerId, followedId);
    }

    private String offerStatus(UUID fromUserId, UUID toUserId) {
        return offers.findByFromUserIdAndToUserId(fromUserId, toUserId).orElseThrow().getStatus().name();
    }
}
