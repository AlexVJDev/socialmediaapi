package ru.job4j.socialmediaapi.subscriptions.internal.application.port;

import ru.job4j.socialmediaapi.subscriptions.internal.application.port.model.CreateSubscriptionRequest;
import ru.job4j.socialmediaapi.subscriptions.internal.application.port.model.SubscriptionResponse;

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
