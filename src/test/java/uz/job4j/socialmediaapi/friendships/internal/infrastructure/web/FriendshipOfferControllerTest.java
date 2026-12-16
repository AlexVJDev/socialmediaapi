package uz.job4j.socialmediaapi.friendships.internal.infrastructure.web;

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
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferCreateCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.usecase.FriendshipOfferCreate;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.persistence.jpa.FriendshipJpaRepository;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.persistence.jpa.FriendshipOfferJpaRepository;
import uz.job4j.socialmediaapi.subscriptions.internal.infrastructure.persistence.jpa.SubscriptionJpaRepository;
import uz.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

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
@DisplayName("POST /api/v1/friendship-offer/create, /accept, /reject: ответы и ошибки по friendship_transitions.puml")
class FriendshipOfferControllerTest extends PostgreSqlIntegrationTest {

    /** Базовый URL операций с заявками в друзья. */
    private static final String BASE = "/api/v1/friendship-offer";

    /** Заголовок с текущим пользователем: отправитель, принимающий или отклоняющий заявку. */
    private static final String USER_HEADER = "X-User-Id";

    /** URL создания заявки. */
    private static final String CREATE = BASE + "/create";

    /** URL принятия заявки. */
    private static final String ACCEPT = BASE + "/accept";

    /** URL отклонения заявки. */
    private static final String REJECT = BASE + "/reject";

    /** MockMvc: вызовы API без запущенного сервера. */
    @Autowired
    private MockMvc mockMvc;

    /** Чтение заявок через Spring Data JPA: результат HTTP-запроса проверяется по сохранённой строке. */
    @Autowired
    private FriendshipOfferJpaRepository offers;

    /** Подписки (JPA-репозиторий модуля subscriptions) — для проверки данных. */
    @Autowired
    private SubscriptionJpaRepository subscriptionRepository;

    /** Дружбы (JPA-репозиторий) — для проверки данных. */
    @Autowired
    private FriendshipJpaRepository friendshipRepository;

    /** Создаёт заявку для решений через сервис, как в задании урока. */
    @Autowired
    private FriendshipOfferCreate friendshipOfferCreate;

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
        decideInDb(aliceId, borisId, offerStatus);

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
        decideInDb(fromUserId, toUserId, offerStatus);

        expectError(create(fromUserId, body(toUserId)), 409, code)
                .andExpect(jsonPath("$.instance").value(CREATE));

        assertThat(offersFrom(fromUserId)).isOne();
        assertThat(offerStatus(fromUserId, toUserId)).isEqualTo(offerStatus);
        assertThat(subscriptions(fromUserId, toUserId)).isOne();
    }

    @Test
    @DisplayName("reject получателем: 204; статус REJECTED, дружбы нет, исходная подписка отправителя на месте")
    void whenRecipientRejectsThenNoContentAndOfferRejected() throws Exception {
        var sender = UUID.randomUUID();
        var recipient = UUID.randomUUID();
        var offerId = friendshipOfferCreate.create(new FriendshipOfferCreateCommand(sender, recipient)).id();
        var subscriptionId = subscriptionRepository.findByFollowerIdAndFollowedId(sender, recipient)
                .orElseThrow().getId();

        decide(REJECT, recipient, offerId)
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        assertThat(offers.findById(offerId).orElseThrow().getStatus()).isEqualTo(FriendshipOfferStatus.REJECTED);
        assertThat(friendshipRepository.countByFriendshipOfferId(offerId)).isZero();
        assertThat(subscriptionRepository.findByFollowerIdAndFollowedId(sender, recipient))
                .hasValueSatisfying(subscription -> assertThat(subscription.getId()).isEqualTo(subscriptionId));
        assertThat(subscriptions(recipient, sender)).isZero();
    }

    @Test
    @DisplayName("accept получателем: 204; статус ACCEPTED, одна дружба, подписки в обе стороны")
    void whenRecipientAcceptsThenNoContentAndFriendship() throws Exception {
        var sender = UUID.randomUUID();
        var recipient = UUID.randomUUID();
        var offerId = friendshipOfferCreate.create(new FriendshipOfferCreateCommand(sender, recipient)).id();

        decide(ACCEPT, recipient, offerId)
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        assertThat(offers.findById(offerId).orElseThrow().getStatus()).isEqualTo(FriendshipOfferStatus.ACCEPTED);
        assertThat(friendshipRepository.countByFriendshipOfferId(offerId)).isOne();
        assertThat(subscriptions(sender, recipient)).isOne();
        assertThat(subscriptions(recipient, sender)).isOne();
    }

    @Test
    @DisplayName("Повтор accept: 204 и 204; одна дружба, две подписки; заявка и связи после повтора те же")
    void whenAcceptTwiceThenNoContentTwiceAndNothingChanged() throws Exception {
        var sender = UUID.randomUUID();
        var recipient = UUID.randomUUID();
        var offerId = friendshipOfferCreate.create(new FriendshipOfferCreateCommand(sender, recipient)).id();
        decide(ACCEPT, recipient, offerId).andExpect(status().isNoContent());
        var offerBefore = offers.findById(offerId).orElseThrow();
        var friendshipBefore = friendshipRepository.findByFriendshipOfferId(offerId).orElseThrow();
        var forwardBefore = subscriptionRepository.findByFollowerIdAndFollowedId(sender, recipient).orElseThrow();
        var backBefore = subscriptionRepository.findByFollowerIdAndFollowedId(recipient, sender).orElseThrow();

        decide(ACCEPT, recipient, offerId)
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        assertThat(offers.findById(offerId).orElseThrow()).usingRecursiveComparison().isEqualTo(offerBefore);
        assertThat(friendshipRepository.findByFriendshipOfferId(offerId).orElseThrow())
                .usingRecursiveComparison().isEqualTo(friendshipBefore);
        assertThat(subscriptionRepository.findByFollowerIdAndFollowedId(sender, recipient).orElseThrow())
                .usingRecursiveComparison().isEqualTo(forwardBefore);
        assertThat(subscriptionRepository.findByFollowerIdAndFollowedId(recipient, sender).orElseThrow())
                .usingRecursiveComparison().isEqualTo(backBefore);
        assertThat(friendshipRepository.countByFriendshipOfferId(offerId)).isOne();
        assertThat(subscriptions(sender, recipient)).isOne();
        assertThat(subscriptions(recipient, sender)).isOne();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "accept отправителем         | NONE   | ACCEPT | SENDER    | 403 | ACCESS_DENIED",
            "reject посторонним          | NONE   | REJECT | STRANGER  | 403 | ACCESS_DENIED",
            "accept несуществующей       | NONE   | ACCEPT | NO_OFFER  | 404 | FRIENDSHIP_OFFER_NOT_FOUND",
            "reject после accept         | ACCEPT | REJECT | RECIPIENT | 409 | FRIENDSHIP_OFFER_ALREADY_ACCEPTED",
            "accept после reject         | REJECT | ACCEPT | RECIPIENT | 409 | FRIENDSHIP_OFFER_ALREADY_REJECTED"
    })
    @DisplayName("Решение отклонено: 403 / 404 / 409 с кодом и instance, статус заявки не меняется")
    void whenDecisionRefusedThenError(String situation, String before, String action, String actor,
                                      int httpStatus, String code) throws Exception {
        var sender = UUID.randomUUID();
        var recipient = UUID.randomUUID();
        var offerId = friendshipOfferCreate.create(new FriendshipOfferCreateCommand(sender, recipient)).id();
        if (!"NONE".equals(before)) {
            decide(path(before), recipient, offerId).andExpect(status().isNoContent());
        }
        var expected = offers.findById(offerId).orElseThrow().getStatus();
        var actorId = switch (actor) {
            case "SENDER" -> sender;
            case "RECIPIENT", "NO_OFFER" -> recipient;
            default -> UUID.randomUUID();
        };
        var target = "NO_OFFER".equals(actor) ? UUID.randomUUID() : offerId;

        expectError(decide(path(action), actorId, target), httpStatus, code)
                .andExpect(jsonPath("$.instance").value(path(action)));

        assertThat(offers.findById(offerId).orElseThrow().getStatus()).isEqualTo(expected);
        assertThat(friendshipRepository.countByFriendshipOfferId(offerId))
                .isEqualTo("ACCEPT".equals(before) ? 1 : 0);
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

    private ResultActions decide(String path, UUID actorId, UUID offerId) throws Exception {
        return mockMvc.perform(post(path)
                .header(USER_HEADER, actorId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"offerId\":\"%s\"}".formatted(offerId)));
    }

    private static String path(String action) {
        return "ACCEPT".equals(action) ? ACCEPT : REJECT;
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
    private void decideInDb(UUID fromUserId, UUID toUserId, String status) {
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
