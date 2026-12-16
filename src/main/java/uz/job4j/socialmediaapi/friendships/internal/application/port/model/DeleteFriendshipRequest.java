package uz.job4j.socialmediaapi.friendships.internal.application.port.model;

import java.util.UUID;

/**
 * Дружба пары для удаления; пользователи в каноническом порядке
 * ({@code firstUserId < secondUserId}, как PostgreSQL сравнивает UUID).
 *
 * @param firstUserId  первый пользователь пары
 * @param secondUserId второй пользователь пары
 */
public record DeleteFriendshipRequest(
        UUID firstUserId,
        UUID secondUserId
) {
}
