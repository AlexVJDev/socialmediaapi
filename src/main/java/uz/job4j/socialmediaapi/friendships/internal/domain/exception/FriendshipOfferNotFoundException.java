package uz.job4j.socialmediaapi.friendships.internal.domain.exception;

import java.util.UUID;

/**
 * Заявки в друзья с таким id нет. Если заявка есть, но решение принимает не её получатель, —
 * {@link FriendshipOfferActorMismatchException}.
 */
public class FriendshipOfferNotFoundException extends RuntimeException {

    public FriendshipOfferNotFoundException(UUID friendshipOfferId) {
        this(friendshipOfferId, null);
    }

    public FriendshipOfferNotFoundException(UUID friendshipOfferId, Throwable cause) {
        super("Offer friendship %s not found".formatted(friendshipOfferId), cause);
    }
}
