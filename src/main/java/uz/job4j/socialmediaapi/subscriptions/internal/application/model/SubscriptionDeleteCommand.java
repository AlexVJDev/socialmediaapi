package uz.job4j.socialmediaapi.subscriptions.internal.application.model;

import java.util.UUID;

/**
 * Команда сценария «отписаться от пользователя».
 *
 * @param followerId подписчик — текущий пользователь
 * @param followedId пользователь, от которого отписываются
 */
public record SubscriptionDeleteCommand(
        UUID followerId,
        UUID followedId
) {
}
