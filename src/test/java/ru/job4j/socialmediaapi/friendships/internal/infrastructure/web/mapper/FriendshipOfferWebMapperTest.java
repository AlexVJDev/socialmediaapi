package ru.job4j.socialmediaapi.friendships.internal.infrastructure.web.mapper;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mapstruct.factory.Mappers;
import ru.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferCursorResult;
import ru.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferPageResult;
import ru.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferResult;
import ru.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferGetCommand;
import ru.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOffersGetCommand;
import ru.job4j.socialmediaapi.friendships.internal.application.port.model.FriendshipOfferDirection;
import ru.job4j.socialmediaapi.friendships.internal.infrastructure.web.request.CreateFriendshipOfferWebRequest;
import ru.job4j.socialmediaapi.friendships.internal.infrastructure.web.request.FriendshipOfferDirectionWebRequest;
import ru.job4j.socialmediaapi.friendships.internal.infrastructure.web.request.FriendshipOfferStatusWebRequest;
import ru.job4j.socialmediaapi.friendships.internal.infrastructure.web.response.CreateFriendshipOfferWebResponse;
import ru.job4j.socialmediaapi.friendships.internal.infrastructure.web.response.FriendshipOfferCursorWebResponse;
import ru.job4j.socialmediaapi.friendships.internal.infrastructure.web.response.FriendshipOfferPageWebResponse;
import ru.job4j.socialmediaapi.friendships.internal.infrastructure.web.response.FriendshipOfferWebResponse;
import ru.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferCreateCommand;
import ru.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferCreateResult;
import ru.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Web-маппер заявок в друзья: преобразование между web-DTO и входным портом")
class FriendshipOfferWebMapperTest {

    /** Фиксированное время создания заявки. */
    private static final Instant CREATED_AT = Instant.parse("2026-10-12T10:15:00Z");

    /** Фиксированное время решения по заявке. */
    private static final Instant DECIDED_AT = Instant.parse("2026-10-12T10:20:00Z");

    /** Проверяемый маппер, создан без Spring. */
    private final FriendshipOfferWebMapper mapper =
            Mappers.getMapper(FriendshipOfferWebMapper.class);

    @Test
    @DisplayName("toCommand: текущий пользователь — отправитель, toUserId из тела — получатель")
    void whenToCommandThenCopyUserIds() {
        var fromUserId = UUID.randomUUID();
        var request = new CreateFriendshipOfferWebRequest(UUID.randomUUID());

        var command = mapper.toCommand(fromUserId, request);

        assertThat(command).isEqualTo(new FriendshipOfferCreateCommand(fromUserId, request.getToUserId()));
    }

    @Test
    @DisplayName("toResponse: доменный статус становится StatusEnum ответа по имени")
    void whenToResponseThenStatusAsName() {
        var created = new FriendshipOfferCreateResult(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                FriendshipOfferStatus.PENDING, CREATED_AT
        );

        var response = mapper.toResponse(created);

        assertThat(response).isEqualTo(new CreateFriendshipOfferWebResponse(
                created.id(), created.fromUserId(), created.toUserId(),
                CreateFriendshipOfferWebResponse.StatusEnum.PENDING, CREATED_AT
        ));
    }

    @ParameterizedTest
    @EnumSource(value = FriendshipOfferStatus.class, names = "PENDING", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("toResponse create: статус, кроме PENDING, запрещён контрактом — IllegalArgumentException")
    void whenCreateResultNotPendingThenException(FriendshipOfferStatus status) {
        var created = new FriendshipOfferCreateResult(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), status, CREATED_AT
        );

        assertThatThrownBy(() -> mapper.toResponse(created)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("toGetCommand / toGetPageCommand: параметры пути и запроса переносятся в команды")
    void whenToGetCommandsThenCopyParameters() {
        var id = UUID.randomUUID();
        var userId = UUID.randomUUID();

        assertThat(mapper.toGetCommand(id)).isEqualTo(new FriendshipOfferGetCommand(id));
        assertThat(mapper.toGetPageCommand(userId, FriendshipOfferDirectionWebRequest.OUTGOING,
                FriendshipOfferStatusWebRequest.REJECTED, 5, CREATED_AT, id))
                .isEqualTo(new FriendshipOffersGetCommand(userId, FriendshipOfferDirection.OUTGOING,
                        FriendshipOfferStatus.REJECTED, CREATED_AT, id, 5));
    }

    @Test
    @DisplayName("toResponse страницы: заявки со статусом-StatusEnum и курсор; null next остаётся null")
    void whenToPageResponseThenOffersAndNext() {
        var offer = new FriendshipOfferResult(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                FriendshipOfferStatus.ACCEPTED, CREATED_AT, DECIDED_AT
        );
        var expectedOffer = new FriendshipOfferWebResponse(
                offer.id(), offer.fromUserId(), offer.toUserId(),
                FriendshipOfferWebResponse.StatusEnum.ACCEPTED, CREATED_AT, DECIDED_AT
        );

        var withNext = mapper.toResponse(new FriendshipOfferPageResult(
                List.of(offer), new FriendshipOfferCursorResult(CREATED_AT, offer.id())));
        var last = mapper.toResponse(new FriendshipOfferPageResult(List.of(offer), null));

        assertThat(withNext).isEqualTo(new FriendshipOfferPageWebResponse(List.of(expectedOffer),
                new FriendshipOfferCursorWebResponse(CREATED_AT, offer.id())));
        assertThat(last.getOffers()).containsExactly(expectedOffer);
        assertThat(last.getNext()).isNull();
    }
}
