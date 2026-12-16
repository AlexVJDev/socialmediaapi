package ru.job4j.socialmediaapi.friendships.internal.domain.exception;

import java.util.UUID;

/**
 * Решение по заявке принимает не её получатель: принять или отклонить заявку может только {@code toUserId}.
 * Сообщение не раскрывает участников чужой заявки.
 */
public class FriendshipOfferActorMismatchException extends RuntimeException {

    /**
     * @param friendshipOfferId заявка, по которой пытались принять решение
     * @param actorId           пользователь, который пытался принять решение
     */
    public FriendshipOfferActorMismatchException(UUID friendshipOfferId, UUID actorId) {
        super("User %s is not the recipient of offer friendship %s".formatted(actorId, friendshipOfferId));
    }
}
