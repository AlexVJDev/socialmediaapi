package uz.job4j.socialmediaapi.friendships.internal.application.usecase;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uz.job4j.socialmediaapi.friendships.internal.application.mapper.FriendshipOfferApplicationMapper;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferCreateCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferCreateResult;
import uz.job4j.socialmediaapi.friendships.internal.application.port.FriendshipOfferRepository;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.CreateFriendshipOfferRequest;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.CreateFriendshipOfferResponse;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.FindFriendshipOfferResponse;
import uz.job4j.socialmediaapi.friendships.internal.application.service.ProcessLog;
import uz.job4j.socialmediaapi.subscriptions.api.Subscriptions;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyAcceptedException;
import uz.job4j.socialmediaapi.friendships.internal.application.exception.FriendshipOfferAlreadyExistsException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyPendingException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyRejectedException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferToSelfException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Сценарий создания заявки в друзья: создание заявки по схеме friendship_transitions.puml")
class FriendshipOfferCreateTest {

    /** Fixed time returned by the test clock. */
    private static final Instant NOW = Instant.parse("2026-10-12T10:15:00Z");

    /** Sender of the offer. */
    private static final UUID FROM_USER_ID = UUID.randomUUID();

    /** Recipient of the offer. */
    private static final UUID TO_USER_ID = UUID.randomUUID();

    /** Mocked offer repository. */
    @Mock
    private FriendshipOfferRepository friendshipOfferRepository;

    /** Mocked API of the subscriptions module. */
    @Mock
    private Subscriptions subscriptions;

    /** Mocked process log. */
    @Mock
    private ProcessLog processLog;

    /** Use case under test. */
    private FriendshipOfferCreate useCase;

    @BeforeEach
    void setUp() {
        useCase = new FriendshipOfferCreate(
                friendshipOfferRepository,
                subscriptions,
                Mappers.getMapper(FriendshipOfferApplicationMapper.class),
                Clock.fixed(NOW, ZoneOffset.UTC),
                processLog
        );
    }

    @Test
    @DisplayName("Заявка самому себе выбросит FriendshipOfferToSelfException без обращения к БД")
    void whenOfferToSelfThenThrowExceptionAndNoRepositoryCalls() {
        var command = new FriendshipOfferCreateCommand(FROM_USER_ID, FROM_USER_ID);

        assertThatThrownBy(() -> useCase.create(command))
                .isInstanceOf(FriendshipOfferToSelfException.class);
        verifyNoInteractions(friendshipOfferRepository, subscriptions);
    }

    @Test
    @DisplayName("Заявки нет: создаётся заявка PENDING и подписка инициатора на получателя")
    void whenOfferNotExistsThenCreateOfferAndSubscription() {
        when(friendshipOfferRepository.createFriendshipOffer(any()))
                .thenAnswer(invocation -> saved(invocation.getArgument(0)));

        var result = useCase.create(command());

        var offerCaptor = ArgumentCaptor.forClass(CreateFriendshipOfferRequest.class);
        verify(friendshipOfferRepository).createFriendshipOffer(offerCaptor.capture());
        var offer = offerCaptor.getValue();
        assertThat(offer.fromUserId()).isEqualTo(FROM_USER_ID);
        assertThat(offer.toUserId()).isEqualTo(TO_USER_ID);
        assertThat(offer.status()).isEqualTo(FriendshipOfferStatus.PENDING);
        assertThat(offer.createdAt()).isEqualTo(NOW);
        assertThat(offer.updatedAt()).isEqualTo(NOW);

        verify(subscriptions).subscribeIfAbsent(FROM_USER_ID, TO_USER_ID, NOW);

        assertThat(result).isEqualTo(new FriendshipOfferCreateResult(
                offer.id(), FROM_USER_ID, TO_USER_ID, FriendshipOfferStatus.PENDING, NOW
        ));
    }

    @Test
    @DisplayName("Заявки нет, подписка уже есть (в том числе создана параллельно): заявка всё равно создаётся")
    void whenOfferNotExistsAndSubscriptionExistsThenOfferCreated() {
        when(friendshipOfferRepository.createFriendshipOffer(any()))
                .thenAnswer(invocation -> saved(invocation.getArgument(0)));
        when(subscriptions.subscribeIfAbsent(FROM_USER_ID, TO_USER_ID, NOW)).thenReturn(false);

        var result = useCase.create(command());

        assertThat(result.fromUserId()).isEqualTo(FROM_USER_ID);
        verify(friendshipOfferRepository, never()).findByPair(any(), any());
    }

    @ParameterizedTest
    @MethodSource("existingStatusErrors")
    @DisplayName("Заявка уже есть (в том числе создана параллельно): исключение по её статусу, подписка не создаётся")
    void whenOfferAlreadyExistsThenThrowExceptionOfItsStatus(
            FriendshipOfferStatus status, Class<? extends RuntimeException> expected
    ) {
        when(friendshipOfferRepository.createFriendshipOffer(any()))
                .thenThrow(new FriendshipOfferAlreadyExistsException(FROM_USER_ID, TO_USER_ID, null));
        when(friendshipOfferRepository.findByPair(FROM_USER_ID, TO_USER_ID))
                .thenReturn(Optional.of(existing(status)));

        assertThatThrownBy(() -> useCase.create(command())).isInstanceOf(expected);
        verifyNoInteractions(subscriptions);
    }

    @Test
    @DisplayName("Встречная заявка уже есть и ждёт решения: FriendshipOfferAlreadyPendingException "
            + "с направлением существующей заявки, подписка не создаётся")
    void whenCounterOfferPendingThenThrowAlreadyPendingWithItsDirection() {
        var counterId = UUID.randomUUID();
        when(friendshipOfferRepository.createFriendshipOffer(any()))
                .thenThrow(new FriendshipOfferAlreadyExistsException(FROM_USER_ID, TO_USER_ID, null));
        when(friendshipOfferRepository.findByPair(FROM_USER_ID, TO_USER_ID))
                .thenReturn(Optional.of(new FindFriendshipOfferResponse(
                        counterId, TO_USER_ID, FROM_USER_ID, FriendshipOfferStatus.PENDING, NOW, NOW
                )));

        assertThatThrownBy(() -> useCase.create(command()))
                .isInstanceOf(FriendshipOfferAlreadyPendingException.class)
                .hasMessage("Offer friendship %s from user %s to user %s already waits for a decision"
                        .formatted(counterId, TO_USER_ID, FROM_USER_ID));
        verifyNoInteractions(subscriptions);
    }

    @Test
    @DisplayName("Дубликат по уникальному ключу, но заявка не найдена: пробрасывается исходное исключение")
    void whenDuplicateButOfferNotFoundThenThrowOriginalException() {
        var duplicate = new FriendshipOfferAlreadyExistsException(FROM_USER_ID, TO_USER_ID, null);
        when(friendshipOfferRepository.createFriendshipOffer(any())).thenThrow(duplicate);
        when(friendshipOfferRepository.findByPair(FROM_USER_ID, TO_USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.create(command())).isSameAs(duplicate);
        verifyNoInteractions(subscriptions);
    }

    private static Stream<Arguments> existingStatusErrors() {
        return Stream.of(
                Arguments.of(FriendshipOfferStatus.PENDING, FriendshipOfferAlreadyPendingException.class),
                Arguments.of(FriendshipOfferStatus.ACCEPTED, FriendshipOfferAlreadyAcceptedException.class),
                Arguments.of(FriendshipOfferStatus.REJECTED, FriendshipOfferAlreadyRejectedException.class)
        );
    }

    private static FriendshipOfferCreateCommand command() {
        return new FriendshipOfferCreateCommand(FROM_USER_ID, TO_USER_ID);
    }

    private static FindFriendshipOfferResponse existing(FriendshipOfferStatus status) {
        return new FindFriendshipOfferResponse(
                UUID.randomUUID(), FROM_USER_ID, TO_USER_ID, status, NOW, NOW
        );
    }

    private static CreateFriendshipOfferResponse saved(CreateFriendshipOfferRequest request) {
        return new CreateFriendshipOfferResponse(
                request.id(), request.fromUserId(), request.toUserId(),
                request.status(), request.createdAt(), request.updatedAt()
        );
    }
}
