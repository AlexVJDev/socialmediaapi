package ru.job4j.socialmediaapi.subscriptions.internal.infrastructure.persistence.adapter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import ru.job4j.socialmediaapi.subscriptions.internal.application.port.SubscriptionRepository;
import ru.job4j.socialmediaapi.subscriptions.internal.application.port.model.CreateSubscriptionRequest;
import ru.job4j.socialmediaapi.subscriptions.internal.application.port.model.SubscriptionResponse;
import ru.job4j.socialmediaapi.subscriptions.internal.infrastructure.persistence.jpa.SubscriptionJpaRepository;
import ru.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@DisplayName("Persistence-адаптер подписок: сохранение в таблицу subscriptions")
class SubscriptionPersistenceAdapterTest extends PostgreSqlIntegrationTest {

    /** Fixed time used for created rows. */
    private static final Instant NOW = Instant.parse("2026-10-06T10:15:00Z");

    /** Repository under test. */
    @Autowired
    private SubscriptionRepository repository;

    /** JPA-репозиторий таблицы — для подсчёта строк. */
    @Autowired
    private SubscriptionJpaRepository jpaRepository;

    @Test
    @DisplayName("Подписку на самого себя отклонит CHECK в БД, адаптер её не переводит")
    void whenCreateSubscriptionToSelfThenThrowException() {
        var userId = UUID.randomUUID();

        assertThatThrownBy(() -> repository.createSubscriptionIfAbsent(
                request(UUID.randomUUID(), userId, userId)
        )).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_subscriptions_different_users");
    }

    @Test
    @DisplayName("Подписку без followed_id отклонит NOT NULL в БД, адаптер её не переводит")
    void whenCreateSubscriptionToNullUserThenThrowException() {
        var followerId = UUID.randomUUID();

        assertThatThrownBy(() -> repository.createSubscriptionIfAbsent(
                request(UUID.randomUUID(), followerId, null)
        )).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("followed_id");
    }

    @Test
    @DisplayName("createSubscriptionIfAbsent: новая подписка сохраняется и возвращается")
    void whenCreateSubscriptionIfAbsentThenReturnStoredData() {
        var id = UUID.randomUUID();
        var followerId = UUID.randomUUID();
        var followedId = UUID.randomUUID();

        var result = repository.createSubscriptionIfAbsent(request(id, followerId, followedId));

        assertThat(result).contains(new SubscriptionResponse(
                id, followerId, followedId, NOW
        ));
    }

    @Test
    @DisplayName("createSubscriptionIfAbsent: при существующей подписке возвращает пустой результат, "
            + "вторая строка не создаётся")
    void whenCreateSubscriptionIfAbsentForExistingThenEmptyAndNoDuplicate() {
        var followerId = UUID.randomUUID();
        var followedId = UUID.randomUUID();
        repository.createSubscriptionIfAbsent(request(UUID.randomUUID(), followerId, followedId));

        var result = repository.createSubscriptionIfAbsent(request(UUID.randomUUID(), followerId, followedId));

        assertThat(result).isEmpty();
        assertThat(jpaRepository.countByFollowerIdAndFollowedId(followerId, followedId)).isEqualTo(1);
    }

    private static CreateSubscriptionRequest request(
            UUID id,
            UUID followerId,
            UUID followedId
    ) {
        return new CreateSubscriptionRequest(
                id, followerId, followedId, NOW
        );
    }
}
