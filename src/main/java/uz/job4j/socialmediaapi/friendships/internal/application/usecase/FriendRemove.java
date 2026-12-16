package uz.job4j.socialmediaapi.friendships.internal.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import uz.job4j.socialmediaapi.friendships.internal.application.mapper.FriendshipApplicationMapper;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendRemoveCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.port.FriendshipsRepository;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.Friendship;
import uz.job4j.socialmediaapi.subscriptions.api.Subscriptions;

/**
 * Удаление из друзей, см. «4. Удаление из друзей» в {@code docs/process/friendship_transitions.puml}.
 *
 * <p>Одна транзакция: удаляется дружба пары и, только если она была, подписка инициатора на друга.
 * Подписка друга на инициатора и принятая заявка остаются. Если дружбы уже нет (повтор, одновременное
 * удаление, пара с самим собой), команда успешна и ничего не меняет: так обычная подписка
 * не удаляется повторным удалением дружбы.
 */
@Service
@RequiredArgsConstructor
public class FriendRemove {

    /** Хранилище дружб. */
    private final FriendshipsRepository friendshipsRepository;

    /** Подписки (api модуля subscriptions): выполняются в транзакции сценария. */
    private final Subscriptions subscriptions;

    /** Преобразует пару пользователей в запрос порта. */
    private final FriendshipApplicationMapper friendshipMapper;

    /**
     * Удаляет друга {@code friendId} у {@code actorId}.     *
     * @param command инициатор и удаляемый друг
     */
    @Transactional
    public void remove(FriendRemoveCommand command) {
        boolean deleted = friendshipsRepository.deleteFriendship(
                friendshipMapper.toDeleteRequest(Friendship.pairOf(command.actorId(), command.friendId())));
        if (deleted) {
            subscriptions.unsubscribe(command.actorId(), command.friendId());
        }
    }
}
