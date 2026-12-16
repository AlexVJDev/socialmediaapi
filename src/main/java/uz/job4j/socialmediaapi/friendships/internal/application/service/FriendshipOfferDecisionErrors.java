package uz.job4j.socialmediaapi.friendships.internal.application.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import uz.job4j.socialmediaapi.friendships.internal.application.mapper.FriendshipOfferApplicationMapper;
import uz.job4j.socialmediaapi.friendships.internal.application.port.FriendshipOfferRepository;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.FindFriendshipOfferResponse;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferActorMismatchException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyAcceptedException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyRejectedException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferNotFoundException;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOffer;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Выбор ошибки для решения по заявке (принять или отклонить), когда условный {@code UPDATE}
 * ({@code PENDING} и действует получатель) не изменил ни одной строки. Заявка читается только для выбора ошибки.
 * Сначала проверяется участник (заявка есть, действует получатель), затем состояние: повтор того же решения —
 * не ошибка (команды идемпотентны), противоположное решение — ошибка по статусу заявки.
 */
@Component
@RequiredArgsConstructor
public class FriendshipOfferDecisionErrors {

    /** Хранилище заявок в друзья. */
    private final FriendshipOfferRepository friendshipOfferRepository;

    /** Восстанавливает доменную заявку, чтобы выбрать ошибку по её статусу. */
    private final FriendshipOfferApplicationMapper mapper;

    /**
     * Какой статус даёт какую ошибку — правило домена: решение повторяется на доменной заявке.
     * Заявка уже в статусе {@code target} — повтор того же решения: ошибки нет, сценарий завершается без записей.
     *
     * @param offerId заявка, по которой не удалось принять решение
     * @param actorId пользователь, который принимал решение
     * @param target  статус, в который переводили заявку ({@code ACCEPTED} или {@code REJECTED})
     * @param now     время попытки
     * @return пусто — заявка уже в статусе {@code target} (повтор решения); иначе ошибка, которую нужно бросить:
     *         {@link FriendshipOfferNotFoundException} — заявки нет,
     *         {@link FriendshipOfferActorMismatchException} — решает не получатель,
     *         {@link FriendshipOfferAlreadyAcceptedException} / {@link FriendshipOfferAlreadyRejectedException} —
     *         уже принято противоположное решение; {@link IllegalStateException}, если заявка всё ещё {@code PENDING}
     *         у этого получателя — после пустого условного {@code UPDATE} так быть не может
     */
    public Optional<RuntimeException> failure(UUID offerId, UUID actorId, FriendshipOfferStatus target, Instant now) {
        Optional<FindFriendshipOfferResponse> stored = friendshipOfferRepository.findById(offerId);
        if (stored.isEmpty()) {
            return Optional.of(new FriendshipOfferNotFoundException(offerId));
        }
        if (!stored.get().toUserId().equals(actorId)) {
            return Optional.of(new FriendshipOfferActorMismatchException(offerId, actorId));
        }
        if (stored.get().status() == target) {
            return Optional.empty();
        }
        FriendshipOffer offer = mapper.toDomain(stored.get());
        try {
            if (target == FriendshipOfferStatus.ACCEPTED) {
                offer.accept(now);
            } else {
                offer.reject(now);
            }
        } catch (FriendshipOfferAlreadyAcceptedException | FriendshipOfferAlreadyRejectedException e) {
            return Optional.of(e);
        }
        return Optional.of(new IllegalStateException("Offer %s is PENDING, but was not decided".formatted(offerId)));
    }
}
