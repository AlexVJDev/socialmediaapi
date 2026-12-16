package uz.job4j.socialmediaapi.friendships.internal.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import uz.job4j.socialmediaapi.friendships.internal.application.mapper.FriendshipApplicationMapper;
import uz.job4j.socialmediaapi.friendships.internal.application.mapper.FriendshipOfferApplicationMapper;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferAcceptCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.port.FriendshipOfferRepository;
import uz.job4j.socialmediaapi.friendships.internal.application.port.FriendshipsRepository;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.FindFriendshipOfferResponse;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.UpdateFriendshipOfferStatusRequest;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.UpdateFriendshipOfferStatusResponse;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferActorMismatchException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyAcceptedException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyRejectedException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferNotFoundException;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.Friendship;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;
import uz.job4j.socialmediaapi.subscriptions.api.Subscriptions;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Принятие заявки в друзья, см. «2. Принятие заявки» в {@code docs/process/friendship_transitions.puml}.
 *
 * <p>Одна транзакция: заявка переходит в {@code ACCEPTED} с новым {@code updatedAt}, создаётся одна дружба
 * со ссылкой на заявку и обе направленные подписки. Ошибка любой записи откатывает все изменения вызова.
 *
 * <p>Статус меняется одним условным {@code UPDATE} (заявка ещё {@code PENDING}, действует её получатель),
 * без предварительного чтения: из одновременных решений по одной заявке успешно ровно одно.
 * Если {@code UPDATE} ничего не изменил, заявка читается только для выбора ошибки.
 */
@Service
@RequiredArgsConstructor
public class FriendshipOfferAccept {

    /** Хранилище заявок в друзья. */
    private final FriendshipOfferRepository friendshipOfferRepository;

    /** Хранилище дружб. */
    private final FriendshipsRepository friendshipsRepository;

    /** Подписки (api модуля subscriptions): выполняются в транзакции сценария. */
    private final Subscriptions subscriptions;

    /** Восстанавливает доменную заявку, чтобы выбрать ошибку по её статусу. */
    private final FriendshipOfferApplicationMapper offerMapper;

    /** Преобразует доменную дружбу в запрос порта. */
    private final FriendshipApplicationMapper friendshipMapper;

    /** Источник времени решения. */
    private final Clock clock;

    /**
     * Принимает заявку в статусе {@code PENDING}: дружба и взаимные подписки создаются атомарно.
     * Подписка отправителя на получателя обычно уже есть (создана вместе с заявкой) и остаётся той же записью.
     *
     * @param command заявка и пользователь, который её принимает
     * @throws FriendshipOfferNotFoundException        заявки нет
     * @throws FriendshipOfferActorMismatchException   принимает не получатель заявки
     * @throws FriendshipOfferAlreadyAcceptedException заявка уже принята
     * @throws FriendshipOfferAlreadyRejectedException заявка уже отклонена
     */
    @Transactional
    public void accept(FriendshipOfferAcceptCommand command) {
        Instant now = clock.instant();
        UpdateFriendshipOfferStatusRequest request = new UpdateFriendshipOfferStatusRequest(
                command.offerId(), command.actorId(), FriendshipOfferStatus.ACCEPTED, now
        );
        UpdateFriendshipOfferStatusResponse accepted = friendshipOfferRepository.updateStatusIfPending(request)
                .orElseThrow(() -> acceptFailure(command.offerId(), command.actorId(), now));
        Friendship friendship = Friendship.between(accepted.fromUserId(), accepted.toUserId(), accepted.id(), now);
        friendshipsRepository.createFriendship(friendshipMapper.toRequest(friendship));
        subscriptions.subscribeIfAbsent(accepted.fromUserId(), accepted.toUserId(), now);
        subscriptions.subscribeIfAbsent(accepted.toUserId(), accepted.fromUserId(), now);
    }

    /**
     * Выбирает ошибку после того, как условный {@code UPDATE} ничего не изменил. Какой статус даёт какую
     * ошибку — правило домена: решение повторяется на доменной заявке.
     *
     * @param offerId заявка, которую не удалось принять
     * @param actorId пользователь, который пытался её принять
     * @param now     время попытки
     * @return ошибка, которую нужно бросить; {@link IllegalStateException}, если заявка всё ещё
     *         {@code PENDING} у этого получателя — после пустого условного {@code UPDATE} так быть не может
     */
    private RuntimeException acceptFailure(UUID offerId, UUID actorId, Instant now) {
        Optional<FindFriendshipOfferResponse> stored = friendshipOfferRepository.findById(offerId);
        if (stored.isEmpty()) {
            return new FriendshipOfferNotFoundException(offerId);
        }
        if (!stored.get().toUserId().equals(actorId)) {
            return new FriendshipOfferActorMismatchException(offerId, actorId);
        }
        try {
            offerMapper.toDomain(stored.get()).accept(now);
        } catch (FriendshipOfferAlreadyAcceptedException | FriendshipOfferAlreadyRejectedException e) {
            return e;
        }
        return new IllegalStateException("Offer %s is PENDING, but was not accepted".formatted(offerId));
    }
}
