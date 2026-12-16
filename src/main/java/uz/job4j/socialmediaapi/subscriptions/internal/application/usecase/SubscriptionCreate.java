package uz.job4j.socialmediaapi.subscriptions.internal.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import uz.job4j.socialmediaapi.subscriptions.internal.application.model.SubscriptionCreateCommand;
import uz.job4j.socialmediaapi.subscriptions.internal.application.port.SubscriptionRepository;
import uz.job4j.socialmediaapi.subscriptions.internal.application.port.model.CreateSubscriptionRequest;
import uz.job4j.socialmediaapi.subscriptions.internal.domain.exception.SubscriptionToSelfException;

import java.time.Clock;
import java.util.UUID;

/**
 * Подписка текущего пользователя на пользователя: после команды подписка существует.
 * Вставка атомарна ({@code ON CONFLICT DO NOTHING}), без проверки перед ней: повтор и одновременная подписка
 * не ошибка и новых записей не создают. Дружба и заявки не меняются.
 */
@Service
@RequiredArgsConstructor
public class SubscriptionCreate {

    /** Хранилище подписок. */
    private final SubscriptionRepository subscriptionRepository;

    /** Источник времени подписки. */
    private final Clock clock;

    /**
     * @param command подписчик и пользователь, на которого он подписывается
     * @throws SubscriptionToSelfException пользователь подписывается на самого себя
     */
    @Transactional
    public void create(SubscriptionCreateCommand command) {
        if (command.followerId().equals(command.followedId())) {
            throw new SubscriptionToSelfException(command.followerId());
        }
        subscriptionRepository.createSubscriptionIfAbsent(new CreateSubscriptionRequest(
                UUID.randomUUID(), command.followerId(), command.followedId(), clock.instant()));
    }
}
