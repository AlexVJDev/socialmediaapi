package uz.job4j.socialmediaapi.friendships.internal.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferCreateCommand;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.persistence.jpa.FriendshipOfferJpaRepository;
import uz.job4j.socialmediaapi.subscriptions.api.Subscriptions;
import uz.job4j.socialmediaapi.subscriptions.internal.infrastructure.persistence.jpa.SubscriptionJpaRepository;
import uz.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Атомарность создания заявки: заявка и подписка отправителя пишутся в одной транзакции,
 * поэтому ошибка записи подписки откатывает и уже вставленную заявку.
 *
 * <p>Сценарий вызывается через Spring-бин (с настоящей транзакцией {@code @Transactional}),
 * общей тестовой транзакции нет: таблицы читаются после того, как транзакция сценария завершилась.
 * Запись подписки подменена через API модуля {@code subscriptions}, чтобы тест не зависел
 * от внутренностей чужого модуля. Класс отдельный: {@link MockitoBean} создаёт свой контекст Spring.
 */
@SpringBootTest
@DisplayName("Сценарий создания заявки в друзья: откат заявки при ошибке записи подписки")
class FriendshipOfferCreateRollbackTest extends PostgreSqlIntegrationTest {

    /** Запись подписки, которая бросает исключение. */
    @MockitoBean
    private Subscriptions subscriptions;

    /** Проверяемый сценарий, с настоящей транзакцией. */
    @Autowired
    private FriendshipOfferCreate useCase;

    /** Заявки (JPA-репозиторий) — для проверки данных. */
    @Autowired
    private FriendshipOfferJpaRepository offerRepository;

    /** Подписки (JPA-репозиторий модуля subscriptions) — для проверки данных. */
    @Autowired
    private SubscriptionJpaRepository subscriptionRepository;

    @Test
    @DisplayName("Запись подписки бросает RuntimeException после вставки заявки: "
            + "после отката нет ни заявки, ни подписки пары")
    void whenSubscriptionFailsAfterOfferInsertedThenBothRolledBack() {
        var fromUserId = UUID.randomUUID();
        var toUserId = UUID.randomUUID();
        var failure = new RuntimeException("Запись подписки не удалась");
        var offersInTransaction = new AtomicLong(-1);
        when(subscriptions.subscribeIfAbsent(eq(fromUserId), eq(toUserId), any()))
                .thenAnswer(invocation -> {
                    offersInTransaction.set(offersOfPair(fromUserId, toUserId));
                    throw failure;
                });

        assertThatThrownBy(() -> useCase.create(new FriendshipOfferCreateCommand(fromUserId, toUserId)))
                .isSameAs(failure);

        verify(subscriptions).subscribeIfAbsent(eq(fromUserId), eq(toUserId), any());
        assertThat(offersInTransaction.get())
                .as("заявка была вставлена в транзакции сценария до ошибки подписки")
                .isOne();
        // Откат доказывает заявка: она была в транзакции и исчезла после неё.
        assertThat(offersOfPair(fromUserId, toUserId)).isZero();
        // Подменённая запись в БД не пишет, поэтому подписок 0 и без отката; проверка — по заданию.
        assertThat(subscriptionRepository.countByFollowerIdAndFollowedId(fromUserId, toUserId)).isZero();
    }

    private long offersOfPair(UUID userA, UUID userB) {
        return offerRepository.countByFromUserIdAndToUserId(userA, userB)
                + offerRepository.countByFromUserIdAndToUserId(userB, userA);
    }
}
