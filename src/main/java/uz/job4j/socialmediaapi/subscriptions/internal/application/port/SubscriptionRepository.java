package uz.job4j.socialmediaapi.subscriptions.internal.application.port;

import uz.job4j.socialmediaapi.subscriptions.internal.application.port.model.CreateSubscriptionRequest;
import uz.job4j.socialmediaapi.subscriptions.internal.application.port.model.SubscriptionResponse;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionRepository {

    /**
     * Saves the subscription unless the follower is already subscribed to the user;
     * a duplicate is reported by an empty result, so a concurrent insert
     * does not abort the caller's transaction.
     *
     * @param request subscription to save
     * @return the saved subscription, or empty if it already exists
     */
    Optional<SubscriptionResponse> createSubscriptionIfAbsent(
            CreateSubscriptionRequest request
    );

    /**
     * Removes the subscription of the follower to the followed user. The subscription
     * of the opposite direction is kept. Runs in the caller's transaction.
     *
     * @param followerId user who unsubscribes
     * @param followedId user being unsubscribed from
     * @return {@code true} if the subscription existed and was removed,
     *         {@code false} if there was nothing to remove
     */
    boolean deleteSubscription(UUID followerId, UUID followedId);

    /**
     * Subscriptions of the follower: the users the follower is subscribed to, newest first
     * ({@code created_at DESC, id DESC}).
     *
     * @param followerId user whose subscriptions are read
     * @return the subscriptions, empty if the user is subscribed to nobody
     */
    List<SubscriptionResponse> findByFollower(UUID followerId);

    /**
     * Followers of the user: the subscriptions to the user, newest first
     * ({@code created_at DESC, id DESC}).
     *
     * @param followedId user whose followers are read
     * @return the subscriptions, empty if nobody is subscribed to the user
     */
    List<SubscriptionResponse> findByFollowed(UUID followedId);
}
