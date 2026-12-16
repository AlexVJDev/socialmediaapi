package uz.job4j.socialmediaapi.subscriptions.internal.application.model;

import java.util.UUID;

/**
 * Команда сценария «подписаться на пользователя».
 *
 * @param followerId подписчик — текущий пользователь
 * @param followedId пользователь, на которого подписываются
 */
public record SubscriptionCreateCommand(
        UUID followerId,
        UUID followedId
) {
}
