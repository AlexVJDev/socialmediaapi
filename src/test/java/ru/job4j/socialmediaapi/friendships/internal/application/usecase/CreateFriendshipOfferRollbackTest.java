package ru.job4j.socialmediaapi.friendships.internal.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import ru.job4j.socialmediaapi.friendships.internal.application.model.CreateFriendshipOfferCommand;
import ru.job4j.socialmediaapi.subscriptions.api.Subscriptions;
import ru.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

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
class CreateFriendshipOfferRollbackTest extends PostgreSqlIntegrationTest {

    /** Запись подписки, которая бросает исключение. */
    @MockitoBean
    private Subscriptions subscriptions;

    /** Проверяемый сценарий, с настоящей транзакцией. */
    @Autowired
    private CreateFriendshipOffer useCase;

    /** Прямой доступ к БД для проверки данных. */
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Запись подписки бросает RuntimeException после вставки заявки: "
            + "после отката нет ни заявки, ни подписки пары")
    void whenSubscriptionFailsAfterOfferInsertedThenBothRolledBack() {
        var fromUserId = UUID.randomUUID();
        var toUserId = UUID.randomUUID();
        var failure = new RuntimeException("Запись подписки не удалась");
        var offersInTransaction = new AtomicInteger(-1);
        when(subscriptions.subscribeIfAbsent(eq(fromUserId), eq(toUserId), any()))
                .thenAnswer(invocation -> {
                    offersInTransaction.set(offersOfPair(fromUserId, toUserId));
                    throw failure;
                });

        assertThatThrownBy(() -> useCase.create(new CreateFriendshipOfferCommand(fromUserId, toUserId)))
                .isSameAs(failure);

        verify(subscriptions).subscribeIfAbsent(eq(fromUserId), eq(toUserId), any());
        assertThat(offersInTransaction.get())
                .as("заявка была вставлена в транзакции сценария до ошибки подписки")
                .isOne();
        // Откат доказывает заявка: она была в транзакции и исчезла после неё.
        assertThat(offersOfPair(fromUserId, toUserId)).isZero();
        // Подменённая запись в БД не пишет, поэтому подписок 0 и без отката; проверка — по заданию.
        assertThat(count(
                "SELECT count(*) FROM subscriptions WHERE follower_id = ? AND followed_id = ?",
                fromUserId, toUserId
        )).isZero();
    }

    private int offersOfPair(UUID userA, UUID userB) {
        return count("""
                SELECT count(*) FROM friendship_offer
                WHERE (from_user_id = ? AND to_user_id = ?) OR (from_user_id = ? AND to_user_id = ?)
                """, userA, userB, userB, userA);
    }

    private int count(String sql, Object... args) {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(sql, Integer.class, args));
    }
}
