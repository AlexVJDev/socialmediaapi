package uz.job4j.socialmediaapi.subscriptions.internal.infrastructure.web;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import uz.job4j.socialmediaapi.shared.security.CurrentUserProvider;
import uz.job4j.socialmediaapi.subscriptions.internal.application.usecase.FollowersGet;
import uz.job4j.socialmediaapi.subscriptions.internal.application.usecase.SubscriptionCreate;
import uz.job4j.socialmediaapi.subscriptions.internal.application.usecase.SubscriptionDelete;
import uz.job4j.socialmediaapi.subscriptions.internal.application.usecase.SubscriptionsGet;
import uz.job4j.socialmediaapi.subscriptions.internal.infrastructure.web.mapper.SubscriptionWebMapper;

import java.util.UUID;

/**
 * Endpoints {@code /api/v1/subscribes}, {@code /api/v1/subscribes/followers}
 * and {@code PUT|DELETE /api/v1/subscribes/{followedUserId}}.
 * Paths, HTTP methods, parameters and their validation come from {@link SubscriptionApi},
 * generated from the OpenAPI contract ({@code docs/api/paths/subscribes.yaml},
 * {@code followers-get.yaml}, {@code subscribe-by-user.yaml}); the annotations are not repeated here.
 * <p>
 * Списки подписок и подписчиков читаются по параметру {@code userId}; подписывается и отписывается
 * текущий пользователь. Подписку на себя переводит в {@code 409} {@link SubscriptionExceptionHandler}.
 */
@RestController
@RequiredArgsConstructor
public class SubscriptionController implements SubscriptionApi {

    /** Use case that reads the subscriptions of a user. */
    private final SubscriptionsGet getSubscriptions;

    /** Use case that reads the followers of a user. */
    private final FollowersGet getFollowers;

    /** Use case that subscribes the current user. */
    private final SubscriptionCreate createSubscription;

    /** Use case that unsubscribes the current user. */
    private final SubscriptionDelete deleteSubscription;

    /**
     * Текущий пользователь (заголовок {@code X-User-Id}) — подписчик.
     * Нет заголовка или не UUID — {@code 401} ({@code GlobalExceptionHandler}).
     */
    private final CurrentUserProvider currentUser;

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

    /**
     * {@code 204}: подписка текущего пользователя на {@code followedUserId} есть — создана сейчас или уже была.
     * Подписка на себя — {@code 409} SELF_SUBSCRIPTION; {@code followedUserId} не UUID — {@code 400}.
     *
     * @param followedUserId пользователь, на которого подписываются
     * @return пустой ответ
     */
    @Override
    public ResponseEntity<?> subscribe(UUID followedUserId) {
        createSubscription.create(mapper.toCreateCommand(currentUser.currentUserId(), followedUserId));
        return ResponseEntity.noContent().build();
    }

    /**
     * {@code 204}: подписки текущего пользователя на {@code followedUserId} нет — удалена сейчас или её не было.
     * {@code followedUserId} не UUID — {@code 400}.
     *
     * @param followedUserId пользователь, от которого отписываются
     * @return пустой ответ
     */
    @Override
    public ResponseEntity<?> unsubscribe(UUID followedUserId) {
        deleteSubscription.delete(mapper.toDeleteCommand(currentUser.currentUserId(), followedUserId));
        return ResponseEntity.noContent().build();
    }
}
