package uz.job4j.socialmediaapi.friendships.internal.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import uz.job4j.socialmediaapi.friendships.internal.application.mapper.FriendshipApplicationMapper;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferAcceptCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.port.FriendshipOfferRepository;
import uz.job4j.socialmediaapi.friendships.internal.application.port.FriendshipsRepository;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.UpdateFriendshipOfferStatusRequest;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.UpdateFriendshipOfferStatusResponse;
import uz.job4j.socialmediaapi.friendships.internal.application.service.FriendshipOfferDecisionErrors;
import uz.job4j.socialmediaapi.friendships.internal.application.service.ProcessLog;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferActorMismatchException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyRejectedException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferNotFoundException;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.Friendship;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;
import uz.job4j.socialmediaapi.subscriptions.api.Subscriptions;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Принятие заявки в друзья, см. «2. Принятие заявки» в {@code docs/process/friendship_transitions.puml}.
 *
 * <p>Одна транзакция: заявка переходит в {@code ACCEPTED} с новым {@code updatedAt}, создаётся одна дружба
 * со ссылкой на заявку и обе направленные подписки. Ошибка любой записи откатывает все изменения вызова.
 *
 * <p>Статус меняется одним условным {@code UPDATE} (заявка ещё {@code PENDING}, действует её получатель),
 * без предварительного чтения: из одновременных решений по одной заявке записывает ровно одно.
 * Если {@code UPDATE} ничего не изменил, {@link FriendshipOfferDecisionErrors} отличает повтор того же решения
 * (успех без записей) от ошибки.
 *
 * <p>После фиксации транзакции в журнал пишется событие о принятии ({@link ProcessLog}); повтор его не пишет.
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

    /** Выбирает ошибку, если заявку не удалось принять. */
    private final FriendshipOfferDecisionErrors decisionErrors;

    /** Преобразует доменную дружбу в запрос порта. */
    private final FriendshipApplicationMapper friendshipMapper;

    /** Источник времени решения. */
    private final Clock clock;

    /** Пишет событие процесса после фиксации транзакции. */
    private final ProcessLog processLog;

    /**
     * Принимает заявку в статусе {@code PENDING}: дружба и взаимные подписки создаются атомарно.
     * Подписка отправителя на получателя обычно уже есть (создана вместе с заявкой) и остаётся той же записью.
     * Повтор для уже принятой заявки — успех без записей: дружба и подписки не меняются.
     *
     * @param command заявка и пользователь, который её принимает
     * @throws FriendshipOfferNotFoundException        заявки нет
     * @throws FriendshipOfferActorMismatchException   принимает не получатель заявки
     * @throws FriendshipOfferAlreadyRejectedException заявка уже отклонена
     */
    @Transactional
    public void accept(FriendshipOfferAcceptCommand command) {
        Instant now = clock.instant();
        UpdateFriendshipOfferStatusRequest request = new UpdateFriendshipOfferStatusRequest(
                command.offerId(), command.actorId(), FriendshipOfferStatus.ACCEPTED, now
        );
        Optional<UpdateFriendshipOfferStatusResponse> updated =
                friendshipOfferRepository.updateStatusIfPending(request);
        if (updated.isEmpty()) {
            Optional<RuntimeException> failure = decisionErrors.failure(
                    command.offerId(), command.actorId(), FriendshipOfferStatus.ACCEPTED, now);
            if (failure.isPresent()) {
                throw failure.get();
            }
            return;
        }
        UpdateFriendshipOfferStatusResponse accepted = updated.get();
        Friendship friendship = Friendship.between(accepted.fromUserId(), accepted.toUserId(), accepted.id(), now);
        friendshipsRepository.createFriendship(friendshipMapper.toRequest(friendship));
        subscriptions.subscribeIfAbsent(accepted.fromUserId(), accepted.toUserId(), now);
        subscriptions.subscribeIfAbsent(accepted.toUserId(), accepted.fromUserId(), now);
        processLog.accepted(command.actorId(), accepted.id());
    }
}
