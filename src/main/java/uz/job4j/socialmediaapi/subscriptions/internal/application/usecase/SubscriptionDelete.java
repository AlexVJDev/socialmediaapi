package uz.job4j.socialmediaapi.subscriptions.internal.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import uz.job4j.socialmediaapi.subscriptions.internal.application.model.SubscriptionDeleteCommand;
import uz.job4j.socialmediaapi.subscriptions.internal.application.port.SubscriptionRepository;

/**
 * Отписка текущего пользователя от пользователя: после команды подписки в этом направлении нет.
 * Удаляется только она: обратная подписка, дружба и заявки не меняются. Подписки не было
 * (повтор, отписка от самого себя) — успех без изменений.
 */
@Service
@RequiredArgsConstructor
public class SubscriptionDelete {

    /** Хранилище подписок. */
    private final SubscriptionRepository subscriptionRepository;

    /**
     * @param command подписчик и пользователь, от которого он отписывается
     */
    @Transactional
    public void delete(SubscriptionDeleteCommand command) {
        subscriptionRepository.deleteSubscription(command.followerId(), command.followedId());
    }
}
