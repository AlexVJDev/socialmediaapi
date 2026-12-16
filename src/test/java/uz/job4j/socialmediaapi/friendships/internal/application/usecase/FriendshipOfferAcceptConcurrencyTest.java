package uz.job4j.socialmediaapi.friendships.internal.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferAcceptCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferCreateCommand;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyAcceptedException;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.persistence.jpa.FriendshipJpaRepository;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.persistence.jpa.FriendshipOfferJpaRepository;
import uz.job4j.socialmediaapi.subscriptions.internal.infrastructure.persistence.jpa.SubscriptionJpaRepository;
import uz.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@DisplayName("Сценарий принятия заявки: одновременные accept одной заявки")
class FriendshipOfferAcceptConcurrencyTest extends PostgreSqlIntegrationTest {

    /** Число одновременных accept одной заявки. */
    private static final int THREADS = 2;

    /** Создаёт заявку для принятия. */
    @Autowired
    private FriendshipOfferCreate friendshipOfferCreate;

    /** Проверяемый сценарий, с настоящими транзакциями. */
    @Autowired
    private FriendshipOfferAccept friendshipOfferAccept;

    /** Заявки (JPA-репозиторий) — для проверки данных. */
    @Autowired
    private FriendshipOfferJpaRepository offerRepository;

    /** Дружбы (JPA-репозиторий) — для проверки данных. */
    @Autowired
    private FriendshipJpaRepository friendshipRepository;

    /** Подписки (JPA-репозиторий модуля subscriptions) — для проверки данных. */
    @Autowired
    private SubscriptionJpaRepository subscriptionRepository;

    @RepeatedTest(10)
    @DisplayName("Два accept одновременно: один успех, второй — FriendshipOfferAlreadyAcceptedException; "
            + "в БД ACCEPTED, одна дружба и по одной подписке в каждую сторону")
    void whenTwoAcceptsConcurrentlyThenOneFriendship() throws Exception {
        var sender = UUID.randomUUID();
        var recipient = UUID.randomUUID();
        var offerId = friendshipOfferCreate.create(new FriendshipOfferCreateCommand(sender, recipient)).id();
        var command = new FriendshipOfferAcceptCommand(offerId, recipient);

        var start = new CountDownLatch(1);
        var successes = 0;
        var errors = new ArrayList<Throwable>();
        // shutdownNow() вместо try-with-resources: close() ждал бы зависшую задачу бесконечно
        var executor = Executors.newFixedThreadPool(THREADS);
        try {
            var futures = new ArrayList<Future<?>>();
            for (var i = 0; i < THREADS; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    friendshipOfferAccept.accept(command);
                    return null;
                }));
            }
            start.countDown();
            for (var future : futures) {
                try {
                    future.get(30, TimeUnit.SECONDS);
                    successes++;
                } catch (ExecutionException e) {
                    errors.add(e.getCause());
                }
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(successes).isOne();
        assertThat(errors).singleElement().isInstanceOf(FriendshipOfferAlreadyAcceptedException.class);
        assertThat(offerRepository.findById(offerId).orElseThrow().getStatus())
                .isEqualTo(FriendshipOfferStatus.ACCEPTED);
        assertThat(friendshipRepository.countByFriendshipOfferId(offerId)).isOne();
        assertThat(subscriptionRepository.countByFollowerIdAndFollowedId(sender, recipient)).isOne();
        assertThat(subscriptionRepository.countByFollowerIdAndFollowedId(recipient, sender)).isOne();
    }
}
