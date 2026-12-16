package uz.job4j.socialmediaapi.friendships.internal.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferAcceptCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferCreateCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferRejectCommand;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyAcceptedException;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.persistence.jpa.FriendshipJpaRepository;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.persistence.jpa.FriendshipOfferJpaRepository;
import uz.job4j.socialmediaapi.subscriptions.internal.infrastructure.persistence.jpa.SubscriptionJpaRepository;
import uz.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Последовательная проверка условного {@code UPDATE}: принятие фиксируется, затем отклонение той же заявки
 * получает прикладной отказ. Без {@code @Transactional} на тесте — каждый сценарий фиксирует свою транзакцию.
 * Одновременный запуск потоками здесь не проверяется: он не гарантирует, что второй {@code UPDATE} дойдёт до БД,
 * пока первая транзакция держит строку.
 */
@SpringBootTest
@DisplayName("Решения по заявке: отклонение после принятия получает отказ, состояние после принятия сохранено")
class FriendshipOfferRejectAfterAcceptTest extends PostgreSqlIntegrationTest {

    /** Создаёт заявку вместе с подпиской отправителя на получателя. */
    @Autowired
    private FriendshipOfferCreate friendshipOfferCreate;

    /** Принимает заявку. */
    @Autowired
    private FriendshipOfferAccept friendshipOfferAccept;

    /** Проверяемое отклонение. */
    @Autowired
    private FriendshipOfferReject friendshipOfferReject;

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
    @DisplayName("accept, затем reject: FriendshipOfferAlreadyAcceptedException; ACCEPTED, одна дружба, две подписки")
    void whenRejectAfterAcceptThenAlreadyAcceptedAndStateKept() {
        var sender = UUID.randomUUID();
        var recipient = UUID.randomUUID();
        var offerId = friendshipOfferCreate.create(new FriendshipOfferCreateCommand(sender, recipient)).id();
        friendshipOfferAccept.accept(new FriendshipOfferAcceptCommand(offerId, recipient));

        assertThatThrownBy(() -> friendshipOfferReject.reject(new FriendshipOfferRejectCommand(offerId, recipient)))
                .isInstanceOf(FriendshipOfferAlreadyAcceptedException.class);

        assertThat(offerRepository.findById(offerId).orElseThrow().getStatus())
                .isEqualTo(FriendshipOfferStatus.ACCEPTED);
        assertThat(friendshipRepository.countByFriendshipOfferId(offerId)).isOne();
        assertThat(subscriptionRepository.countByFollowerIdAndFollowedId(sender, recipient)).isOne();
        assertThat(subscriptionRepository.countByFollowerIdAndFollowedId(recipient, sender)).isOne();
    }
}
