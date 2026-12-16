package uz.job4j.socialmediaapi.friendships.internal.infrastructure.web;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendPageResult;
import uz.job4j.socialmediaapi.friendships.internal.application.usecase.FriendRemove;
import uz.job4j.socialmediaapi.friendships.internal.application.usecase.FriendsGet;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.mapper.FriendshipWebMapper;
import uz.job4j.socialmediaapi.shared.security.CurrentUserProvider;

import java.time.Instant;
import java.util.UUID;

/**
 * Эндпоинты {@code /api/v1/friendships}: публичная страница друзей пользователя ({@code GET})
 * и удаление из друзей ({@code DELETE /{friendId}}).
 * Пути, параметры и их валидация берутся из {@link FriendshipApi}, сгенерированного по OpenAPI-контракту
 * ({@code docs/api/paths/friends-get.yaml}, {@code friendship-delete.yaml});
 * аннотации здесь не повторяются. На прикладные отказы отвечает
 * {@link FriendshipExceptionHandler}, на технические ошибки запроса — {@code GlobalExceptionHandler}.
 */
@RestController
@RequiredArgsConstructor
public class FriendshipController implements FriendshipApi {

    /** Сценарий чтения страницы друзей. */
    private final FriendsGet getFriends;

    /** Сценарий удаления из друзей. */
    private final FriendRemove friendRemove;

    /**
     * Текущий пользователь (заголовок {@code X-User-Id}), который удаляет друга.
     * Нет заголовка или не UUID — {@code 401} ({@code GlobalExceptionHandler}).
     */
    private final CurrentUserProvider currentUser;

    /** Преобразует параметры запроса в команду сценария и результат обратно. */
    private final FriendshipWebMapper mapper;

    /**
     * {@code 200} со страницей друзей {@code userId}, сначала новые дружбы.
     * Следующая страница запрашивается с {@code afterCreatedAt} и {@code afterId} из {@code next};
     * {@code next == null} — друзей больше нет. Некорректные параметры — {@code 400} VALIDATION_ERROR:
     * задана только одна часть курсора — {@link FriendshipExceptionHandler}; нет {@code userId},
     * параметр неверного типа или {@code limit} вне 1..100 — {@code GlobalExceptionHandler}.
     *
     * @param userId         пользователь, чьи друзья читаются
     * @param limit          размер страницы, от 1 до 100 (20, если не задан)
     * @param afterCreatedAt {@code next.createdAt} предыдущей страницы
     * @param afterId        {@code next.id} предыдущей страницы
     * @return страница друзей
     */
    @Override
    public ResponseEntity<?> getFriends(UUID userId, Integer limit, Instant afterCreatedAt, UUID afterId) {
        FriendPageResult result = getFriends.get(mapper.toCommand(userId, limit, afterCreatedAt, afterId));
        return ResponseEntity.ok(mapper.toResponse(result));
    }

    /**
     * {@code 204}: друг удалён или дружбы уже не было. {@code friendId} не UUID — {@code 400} VALIDATION_ERROR
     * ({@code GlobalExceptionHandler}).
     *
     * @param friendId удаляемый друг
     * @return пустой ответ
     */
    @Override
    public ResponseEntity<?> removeFriend(UUID friendId) {
        friendRemove.remove(mapper.toRemoveCommand(currentUser.currentUserId(), friendId));
        return ResponseEntity.noContent().build();
    }
}
