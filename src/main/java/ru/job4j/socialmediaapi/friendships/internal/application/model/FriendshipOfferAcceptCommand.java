package ru.job4j.socialmediaapi.friendships.internal.application.model;

import java.util.UUID;

/**
 * Команда сценария «принять заявку в друзья».
 *
 * @param offerId принимаемая заявка
 * @param actorId пользователь, который принимает заявку; должен быть её получателем
 */
public record FriendshipOfferAcceptCommand(
        UUID offerId,
        UUID actorId
) {
}
