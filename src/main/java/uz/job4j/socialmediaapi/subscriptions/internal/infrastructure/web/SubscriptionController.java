package uz.job4j.socialmediaapi.subscriptions.internal.infrastructure.web;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import uz.job4j.socialmediaapi.subscriptions.internal.application.usecase.FollowersGet;
import uz.job4j.socialmediaapi.subscriptions.internal.application.usecase.SubscriptionsGet;
import uz.job4j.socialmediaapi.subscriptions.internal.infrastructure.web.mapper.SubscriptionWebMapper;

import java.util.UUID;

/**
 * Endpoints {@code /api/v1/subscribes} and {@code /api/v1/subscribes/followers}.
 * Paths, HTTP methods, parameters and their validation come from {@link SubscriptionApi},
 * generated from the OpenAPI contract ({@code docs/api/paths/subscribes.yaml},
 * {@code followers-get.yaml}); the annotations are not repeated here.
 * <p>
 * Списки подписок и подписчиков читаются по параметру {@code userId}.
 */
@RestController
@RequiredArgsConstructor
public class SubscriptionController implements SubscriptionApi {

    /** Use case that reads the subscriptions of a user. */
    private final SubscriptionsGet getSubscriptions;

    /** Use case that reads the followers of a user. */
    private final FollowersGet getFollowers;

    /** Maps the parameters to the scenario commands and the results back. */
    private final SubscriptionWebMapper mapper;

    /**
     * {@code 200} with the users the user is subscribed to, newest subscriptions first;
     * an empty list if there are none. На {@code 400} ({@code userId} отсутствует или не UUID)
     * отвечает {@code GlobalExceptionHandler}.
     *
     * @param userId user whose subscriptions are read
     * @return the subscriptions
     */
    @Override
    public ResponseEntity<?> getSubscriptions(UUID userId) {
        return ResponseEntity.ok(mapper.toSubscriptionResponses(
                getSubscriptions.get(mapper.toSubscriptionsCommand(userId))
        ));
    }

    /**
     * {@code 200} with the users subscribed to the user, newest subscriptions first;
     * an empty list if there are none. На {@code 400} ({@code userId} отсутствует или не UUID)
     * отвечает {@code GlobalExceptionHandler}.
     *
     * @param userId user whose followers are read
     * @return the followers
     */
    @Override
    public ResponseEntity<?> getFollowers(UUID userId) {
        return ResponseEntity.ok(mapper.toFollowerResponses(
                getFollowers.get(mapper.toFollowersCommand(userId))
        ));
    }
}
