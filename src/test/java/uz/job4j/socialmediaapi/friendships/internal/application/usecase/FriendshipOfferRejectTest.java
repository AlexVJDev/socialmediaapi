package uz.job4j.socialmediaapi.friendships.internal.application.usecase;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferRejectCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.port.FriendshipOfferRepository;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.UpdateFriendshipOfferStatusRequest;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.UpdateFriendshipOfferStatusResponse;
import uz.job4j.socialmediaapi.friendships.internal.application.service.FriendshipOfferDecisionErrors;
import uz.job4j.socialmediaapi.friendships.internal.application.service.ProcessLog;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Сценарий отклонения заявки в друзья: ветка «3. Отклонение» friendship_transitions.puml")
class FriendshipOfferRejectTest {

    /** Фиксированное время тестовых часов. */
    private static final Instant NOW = Instant.parse("2026-10-16T10:20:00Z");

    /** Время создания заявки. */
    private static final Instant CREATED_AT = Instant.parse("2026-10-16T10:15:00Z");

    /** Подменённое хранилище заявок. */
    @Mock
    private FriendshipOfferRepository friendshipOfferRepository;

    /** Подменённый выбор ошибки: в успешном сценарии не вызывается. */
    @Mock
    private FriendshipOfferDecisionErrors decisionErrors;

    /** Подменённый журнал процесса. */
    @Mock
    private ProcessLog processLog;

    /** Проверяемый сценарий. */
    private FriendshipOfferReject useCase;

    @BeforeEach
    void setUp() {
        useCase = new FriendshipOfferReject(friendshipOfferRepository,
                decisionErrors,
                Clock.fixed(NOW, ZoneOffset.UTC),
                processLog);
    }

    @Test
    @DisplayName("PENDING: условный UPDATE в REJECTED со временем часов, ошибка не выбирается")
    void whenPendingThenRejected() {
        var offerId = UUID.randomUUID();
        var fromUserId = UUID.randomUUID();
        var toUserId = UUID.randomUUID();
        when(friendshipOfferRepository.updateStatusIfPending(any())).thenReturn(Optional.of(
                new UpdateFriendshipOfferStatusResponse(
                        offerId, fromUserId, toUserId, FriendshipOfferStatus.REJECTED, CREATED_AT, NOW
                )
        ));

        useCase.reject(new FriendshipOfferRejectCommand(offerId, toUserId));

        verify(friendshipOfferRepository).updateStatusIfPending(new UpdateFriendshipOfferStatusRequest(
                offerId, toUserId, FriendshipOfferStatus.REJECTED, NOW
        ));
        verifyNoInteractions(decisionErrors);
    }

    @Test
    @DisplayName("Повтор: заявка уже REJECTED — UPDATE ничего не изменил, ошибки нет, успех без записей")
    void whenOfferAlreadyRejectedThenSuccess() {
        var offerId = UUID.randomUUID();
        var toUserId = UUID.randomUUID();
        when(friendshipOfferRepository.updateStatusIfPending(any())).thenReturn(Optional.empty());
        when(decisionErrors.failure(offerId, toUserId, FriendshipOfferStatus.REJECTED, NOW))
                .thenReturn(Optional.empty());

        assertThatCode(() -> useCase.reject(new FriendshipOfferRejectCommand(offerId, toUserId)))
                .doesNotThrowAnyException();
    }
}
