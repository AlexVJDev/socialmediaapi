package ru.job4j.socialmediaapi.friendships.internal.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import ru.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferAcceptCommand;
import ru.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferCreateCommand;
import ru.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;
import ru.job4j.socialmediaapi.friendships.internal.infrastructure.persistence.jpa.FriendshipJpaRepository;
import ru.job4j.socialmediaapi.friendships.internal.infrastructure.persistence.jpa.FriendshipOfferJpaRepository;
import ru.job4j.socialmediaapi.subscriptions.internal.infrastructure.persistence.jpa.SubscriptionJpaRepository;
import ru.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Без {@code @Transactional} на тесте: каждый сценарий фиксирует свою транзакцию,
 * и проверки читают данные, уже записанные в БД после commit.
 */
@SpringBootTest
@DisplayName("Сценарий принятия заявки: после commit — ACCEPTED, одна дружба и взаимные подписки")
class FriendshipOfferAcceptCommitTest extends PostgreSqlIntegrationTest {

    /** Создаёт заявку вместе с подпиской отправителя на получателя. */
    @Autowired
    private FriendshipOfferCreate friendshipOfferCreate;

    /** Проверяемый сценарий, с настоящей транзакцией. */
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

    @Test
    @DisplayName("accept получателем: заявка ACCEPTED, одна дружба пары, две подписки, "
            + "подписка отправителя — та же запись, что при создании заявки")
    void whenAcceptThenCommittedFriendshipAndMutualSubscriptions() {
        var sender = UUID.randomUUID();
        var recipient = UUID.randomUUID();
        var offerId = friendshipOfferCreate.create(new FriendshipOfferCreateCommand(sender, recipient)).id();
        var senderSubscriptionId = subscriptionRepository.findByFollowerIdAndFollowedId(sender, recipient)
                .orElseThrow().getId();

        friendshipOfferAccept.accept(new FriendshipOfferAcceptCommand(offerId, recipient));

        assertThat(offerRepository.findById(offerId).orElseThrow().getStatus())
                .isEqualTo(FriendshipOfferStatus.ACCEPTED);
        assertThat(friendshipRepository.countByFirstUserIdAndSecondUserId(sender, recipient)
                + friendshipRepository.countByFirstUserIdAndSecondUserId(recipient, sender)).isOne();
        assertThat(subscriptionRepository.findByFollowerIdAndFollowedId(sender, recipient))
                .hasValueSatisfying(subscription -> assertThat(subscription.getId()).isEqualTo(senderSubscriptionId));
        assertThat(subscriptionRepository.countByFollowerIdAndFollowedId(recipient, sender)).isOne();
    }
}
