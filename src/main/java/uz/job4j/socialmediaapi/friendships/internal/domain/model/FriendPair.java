package uz.job4j.socialmediaapi.friendships.internal.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * Пара пользователей в каноническом порядке дружбы: {@code firstUserId} не больше {@code secondUserId}
 * в порядке PostgreSQL {@code uuid}. Строится только через {@link Friendship#pairOf}.
 *
 * <p>Пара одного пользователя допустима: она ищет дружбу, которой в таблице быть не может
 * ({@code chk_friendships_canonical_order}), поэтому удаление по ней ничего не затрагивает.
 *
 * @param firstUserId  первый пользователь пары
 * @param secondUserId второй пользователь пары
 */
public record FriendPair(
        UUID firstUserId,
        UUID secondUserId
) {

    public FriendPair {
        Objects.requireNonNull(firstUserId, "firstUserId");
        Objects.requireNonNull(secondUserId, "secondUserId");
    }
}
