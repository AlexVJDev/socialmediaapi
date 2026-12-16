package ru.job4j.socialmediaapi.friendships.internal.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import ru.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferCreateCommand;
import ru.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferCreateResult;
import ru.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyPendingException;
import ru.job4j.socialmediaapi.friendships.internal.infrastructure.persistence.jpa.FriendshipOfferJpaRepository;
import ru.job4j.socialmediaapi.subscriptions.internal.infrastructure.persistence.jpa.SubscriptionJpaRepository;
import ru.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@DisplayName("Сценарий создания заявки в друзья: одновременное создание заявок одной пары")
class FriendshipOfferCreateConcurrencyTest extends PostgreSqlIntegrationTest {

    /** Number of concurrent requests for the same pair of users. */
    private static final int THREADS = 2;

    /** Use case under test, with real transactions. */
    @Autowired
    private FriendshipOfferCreate useCase;

    /** Заявки (JPA-репозиторий) — для проверки данных. */
    @Autowired
    private FriendshipOfferJpaRepository offerRepository;

    /** Подписки (JPA-репозиторий модуля subscriptions) — для проверки данных. */
    @Autowired
    private SubscriptionJpaRepository subscriptionRepository;

    @RepeatedTest(10)
    @DisplayName("Два одновременных одинаковых запроса: один создаёт заявку, второй получает "
            + "FriendshipOfferAlreadyPendingException, без дубликатов в БД")
    void whenCreateSameOfferConcurrentlyThenOneCreatedAndOneAlreadyPending() throws Exception {
        var command = new FriendshipOfferCreateCommand(UUID.randomUUID(), UUID.randomUUID());

        assertOneCreatedAndOneAlreadyPending(command, command);

        assertThat(subscriptionRepository.countByFollowerIdAndFollowedId(command.fromUserId(), command.toUserId()
        )).isOne();
    }

    @RepeatedTest(10)
    @DisplayName("Две одновременные встречные заявки: одна создаётся, вторая получает "
            + "FriendshipOfferAlreadyPendingException, в БД одна заявка пары")
    void whenCreateCounterOffersConcurrentlyThenOneCreatedAndOneAlreadyPending() throws Exception {
        var aliceId = UUID.randomUUID();
        var borisId = UUID.randomUUID();

        var created = assertOneCreatedAndOneAlreadyPending(
                new FriendshipOfferCreateCommand(aliceId, borisId),
                new FriendshipOfferCreateCommand(borisId, aliceId)
        );

        assertThat(subscriptionRepository.countByFollowerIdAndFollowedId(created.fromUserId(), created.toUserId()
        )).isOne();
        assertThat(subscriptionRepository.countByFollowerIdAndFollowedId(created.toUserId(), created.fromUserId()
        )).isZero();
    }

    /**
     * Runs the two commands at the same time and checks that exactly one offer of the pair
     * is created and the other command fails with {@link FriendshipOfferAlreadyPendingException}.
     *
     * @param first  first command
     * @param second second command, for the same pair of users
     * @return the created offer
     */
    private FriendshipOfferCreateResult assertOneCreatedAndOneAlreadyPending(
            FriendshipOfferCreateCommand first, FriendshipOfferCreateCommand second
    ) throws Exception {
        var start = new CountDownLatch(1);
        var results = new ArrayList<FriendshipOfferCreateResult>();
        var errors = new ArrayList<Throwable>();
        // shutdownNow() instead of try-with-resources: close() would wait forever for a hung task
        var executor = Executors.newFixedThreadPool(THREADS);
        try {
            var futures = new ArrayList<Future<FriendshipOfferCreateResult>>();
            for (var command : List.of(first, second)) {
                Callable<FriendshipOfferCreateResult> task = () -> {
                    start.await();
                    return useCase.create(command);
                };
                futures.add(executor.submit(task));
            }
            start.countDown();

            for (var future : futures) {
                try {
                    results.add(future.get(30, TimeUnit.SECONDS));
                } catch (ExecutionException e) {
                    errors.add(e.getCause());
                }
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(results).hasSize(1);
        assertThat(errors).singleElement().isInstanceOf(FriendshipOfferAlreadyPendingException.class);
        assertThat(offersOfPair(first.fromUserId(), first.toUserId())).isOne();
        return results.getFirst();
    }

    private long offersOfPair(UUID userA, UUID userB) {
        return offerRepository.countByFromUserIdAndToUserId(userA, userB)
                + offerRepository.countByFromUserIdAndToUserId(userB, userA);
    }
}
