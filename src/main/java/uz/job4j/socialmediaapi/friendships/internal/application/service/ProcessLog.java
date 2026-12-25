package uz.job4j.socialmediaapi.friendships.internal.application.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

/**
 * Журнал процесса заявки в друзья (создание, принятие и отклонение) и чтения списка друзей.
 * <p>
 * Событие заявки пишется только после фиксации транзакции: при откате записи об успехе не будет.
 * Чтение данных не меняет, поэтому его событие пишется сразу.
 * Отказы здесь не пишутся: отказ откатывает транзакцию, поэтому его записывает обработчик исключений модуля.
 */
@Component
public class ProcessLog {

    /** Имя логгера не зависит от класса: по нему отбираются события процесса. */
    private static final Logger LOG = LoggerFactory.getLogger("process");

    /**
     * Заявка создана.
     *
     * @param actorId отправитель заявки
     * @param offerId id заявки
     */
    public void created(UUID actorId, UUID offerId) {
        infoAfterCommit("friendship_offer_created", "create_friendship_offer", actorId, offerId);
    }

    /**
     * Заявка принята.
     *
     * @param actorId получатель, принявший заявку
     * @param offerId id заявки
     */
    public void accepted(UUID actorId, UUID offerId) {
        infoAfterCommit("friendship_offer_accepted", "accept_friendship_offer", actorId, offerId);
    }

    /**
     * Заявка отклонена.
     *
     * @param actorId пользователь, отклонивший заявку
     * @param offerId id заявки
     */
    public void rejected(UUID actorId, UUID offerId) {
        infoAfterCommit("friendship_offer_rejected", "reject_friendship_offer", actorId, offerId);
    }

    /**
     * Прочитана страница друзей. Список публичный, читатель неизвестен, поэтому {@code actor_id} в записи нет.
     *
     * @param userId      пользователь, чьи друзья прочитаны
     * @param limit       запрошенный размер страницы
     * @param afterId     курсор — id последней показанной дружбы; {@code null} для первой страницы,
     *                    тогда поля {@code after_id} в записи нет
     * @param resultCount число друзей на странице
     */
    public void friendsListed(UUID userId, int limit, UUID afterId, int resultCount) {
        LoggingEventBuilder entry = LOG.atInfo()
                .addKeyValue("event", "friends_listed")
                .addKeyValue("operation", "list_friends")
                .addKeyValue("result", "success")
                .addKeyValue("user_id", userId)
                .addKeyValue("limit", limit)
                .addKeyValue("result_count", resultCount);
        if (afterId != null) {
            entry = entry.addKeyValue("after_id", afterId);
        }
        entry.log("friends_listed");
    }

    /**
     * Откладывает запись до фиксации текущей транзакции; без транзакции пишет сразу.
     *
     * @param event     имя события
     * @param operation имя операции
     * @param actorId   пользователь, выполнивший операцию
     * @param offerId   id заявки
     */
    private static void infoAfterCommit(String event, String operation, UUID actorId, UUID offerId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            info(event, operation, actorId, offerId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                info(event, operation, actorId, offerId);
            }
        });
    }

    private static void info(String event, String operation, UUID actorId, UUID offerId) {
        LOG.atInfo()
                .addKeyValue("event", event)
                .addKeyValue("operation", operation)
                .addKeyValue("result", "success")
                .addKeyValue("actor_id", actorId)
                .addKeyValue("friendship_offer_id", offerId)
                .log(event);
    }
}
