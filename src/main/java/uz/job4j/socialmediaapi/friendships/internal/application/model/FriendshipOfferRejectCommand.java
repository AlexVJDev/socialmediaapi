package uz.job4j.socialmediaapi.friendships.internal.application.model;

import java.util.UUID;

/**
 * Команда сценария «отклонить заявку в друзья».
 *
 * @param offerId отклоняемая заявка
 * @param actorId пользователь, который отклоняет заявку; должен быть её получателем
 */
public record FriendshipOfferRejectCommand(
        UUID offerId,
        UUID actorId
) {
}
