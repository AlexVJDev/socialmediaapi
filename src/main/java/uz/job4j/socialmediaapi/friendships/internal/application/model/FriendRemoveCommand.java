package uz.job4j.socialmediaapi.friendships.internal.application.model;

import java.util.UUID;

/**
 * Команда сценария «удалить из друзей».
 *
 * @param actorId  пользователь, который удаляет друга
 * @param friendId удаляемый друг
 */
public record FriendRemoveCommand(
        UUID actorId,
        UUID friendId
) {
}
