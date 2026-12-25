package uz.job4j.socialmediaapi.friendships.internal.application.usecase;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uz.job4j.socialmediaapi.friendships.internal.application.mapper.FriendshipApplicationMapper;
import uz.job4j.socialmediaapi.friendships.internal.application.mapper.FriendshipOfferApplicationMapper;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferAcceptCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.port.FriendshipOfferRepository;
import uz.job4j.socialmediaapi.friendships.internal.application.port.FriendshipsRepository;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.CreateFriendshipRequest;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.FindFriendshipOfferResponse;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.UpdateFriendshipOfferStatusRequest;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.UpdateFriendshipOfferStatusResponse;
import uz.job4j.socialmediaapi.friendships.internal.application.service.FriendshipOfferDecisionErrors;
import uz.job4j.socialmediaapi.friendships.internal.application.service.ProcessLog;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferActorMismatchException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyRejectedException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferNotFoundException;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipStatus;
import uz.job4j.socialmediaapi.subscriptions.api.Subscriptions;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Сценарий принятия заявки в друзья: ветка «2. Принятие» friendship_transitions.puml")
class FriendshipOfferAcceptTest {

    /** Фиксированное время тестовых часов. */
    private static final Instant NOW = Instant.parse("2026-10-16T10:20:00Z");

    /** Время создания заявки. */
    private static final Instant CREATED_AT = Instant.parse("2026-10-16T10:15:00Z");

    /** Отправитель заявки; в порядке PostgreSQL больше {@link #TO_USER_ID}. */
    private static final UUID FROM_USER_ID = UUID.fromString("80000000-0000-0000-0000-000000000000");

    /** Получатель заявки, который её принимает. */
    private static final UUID TO_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    /** Принимаемая заявка. */
    private static final UUID OFFER_ID = UUID.randomUUID();

    /** Подменённое хранилище заявок. */
    @Mock
    private FriendshipOfferRepository friendshipOfferRepository;

    /** Подменённое хранилище дружб. */
    @Mock
    private FriendshipsRepository friendshipsRepository;

    /** Подменённое api модуля subscriptions. */
    @Mock
    private Subscriptions subscriptions;

    /** Подменённый журнал процесса. */
    @Mock
    private ProcessLog processLog;

    /** Проверяемый сценарий. */
    private FriendshipOfferAccept useCase;

    @BeforeEach
    void setUp() {
        useCase = new FriendshipOfferAccept(
                friendshipOfferRepository,
                friendshipsRepository,
                subscriptions,
                new FriendshipOfferDecisionErrors(
                        friendshipOfferRepository, Mappers.getMapper(FriendshipOfferApplicationMapper.class)),
                Mappers.getMapper(FriendshipApplicationMapper.class),
                Clock.fixed(NOW, ZoneOffset.UTC),
                processLog
        );
    }

    @Test
    @DisplayName("PENDING: статус ACCEPTED, дружба в каноническом порядке и подписки в обе стороны")
    void whenPendingThenAcceptedFriendshipAndMutualSubscriptions() {
        when(friendshipOfferRepository.updateStatusIfPending(any())).thenReturn(Optional.of(
                new UpdateFriendshipOfferStatusResponse(
                        OFFER_ID, FROM_USER_ID, TO_USER_ID, FriendshipOfferStatus.ACCEPTED, CREATED_AT, NOW
                )
        ));

        useCase.accept(command(TO_USER_ID));

        verify(friendshipOfferRepository).updateStatusIfPending(new UpdateFriendshipOfferStatusRequest(
                OFFER_ID, TO_USER_ID, FriendshipOfferStatus.ACCEPTED, NOW
        ));
        var friendship = ArgumentCaptor.forClass(CreateFriendshipRequest.class);
        verify(friendshipsRepository).createFriendship(friendship.capture());
        assertThat(friendship.getValue().id()).isNotNull();
        assertThat(friendship.getValue().firstUserId()).isEqualTo(TO_USER_ID);
        assertThat(friendship.getValue().secondUserId()).isEqualTo(FROM_USER_ID);
        assertThat(friendship.getValue().friendshipOfferId()).isEqualTo(OFFER_ID);
        assertThat(friendship.getValue().status()).isEqualTo(FriendshipStatus.ACTIVE);
        assertThat(friendship.getValue().createdAt()).isEqualTo(NOW);
        verify(subscriptions).subscribeIfAbsent(FROM_USER_ID, TO_USER_ID, NOW);
        verify(subscriptions).subscribeIfAbsent(TO_USER_ID, FROM_USER_ID, NOW);
    }

    @Test
    @DisplayName("Заявки нет: FriendshipOfferNotFoundException, дружбы и подписок нет")
    void whenOfferNotFoundThenThrowNotFound() {
        when(friendshipOfferRepository.updateStatusIfPending(any())).thenReturn(Optional.empty());
        when(friendshipOfferRepository.findById(OFFER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.accept(command(TO_USER_ID)))
                .isInstanceOf(FriendshipOfferNotFoundException.class);
        verifyNoInteractions(friendshipsRepository, subscriptions);
    }

    @Test
    @DisplayName("Принимает не получатель: FriendshipOfferActorMismatchException, дружбы и подписок нет")
    void whenActorIsNotRecipientThenThrowActorMismatch() {
        when(friendshipOfferRepository.updateStatusIfPending(any())).thenReturn(Optional.empty());
        when(friendshipOfferRepository.findById(OFFER_ID))
                .thenReturn(Optional.of(stored(FriendshipOfferStatus.PENDING)));

        assertThatThrownBy(() -> useCase.accept(command(FROM_USER_ID)))
                .isInstanceOf(FriendshipOfferActorMismatchException.class);
        verifyNoInteractions(friendshipsRepository, subscriptions);
    }

    @Test
    @DisplayName("Повтор: заявка уже ACCEPTED — успех без записей, дружбы и подписок не создаётся")
    void whenOfferAlreadyAcceptedThenSuccessWithoutWrites() {
        when(friendshipOfferRepository.updateStatusIfPending(any())).thenReturn(Optional.empty());
        when(friendshipOfferRepository.findById(OFFER_ID))
                .thenReturn(Optional.of(stored(FriendshipOfferStatus.ACCEPTED)));

        assertThatCode(() -> useCase.accept(command(TO_USER_ID))).doesNotThrowAnyException();
        verifyNoInteractions(friendshipsRepository, subscriptions);
    }

    @Test
    @DisplayName("Заявка уже REJECTED: FriendshipOfferAlreadyRejectedException, дружбы и подписок нет")
    void whenOfferRejectedThenThrowAlreadyRejected() {
        when(friendshipOfferRepository.updateStatusIfPending(any())).thenReturn(Optional.empty());
        when(friendshipOfferRepository.findById(OFFER_ID))
                .thenReturn(Optional.of(stored(FriendshipOfferStatus.REJECTED)));

        assertThatThrownBy(() -> useCase.accept(command(TO_USER_ID)))
                .isInstanceOf(FriendshipOfferAlreadyRejectedException.class);
        verifyNoInteractions(friendshipsRepository, subscriptions);
    }

    private static FindFriendshipOfferResponse stored(FriendshipOfferStatus status) {
        return new FindFriendshipOfferResponse(OFFER_ID, FROM_USER_ID, TO_USER_ID, status, CREATED_AT, CREATED_AT);
    }

    private static FriendshipOfferAcceptCommand command(UUID actorId) {
        return new FriendshipOfferAcceptCommand(OFFER_ID, actorId);
    }
}
