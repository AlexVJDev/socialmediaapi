package ru.job4j.socialmediaapi.friendships.internal.infrastructure.web;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import ru.job4j.socialmediaapi.friendships.internal.application.exception.IncompleteFriendCursorException;
import ru.job4j.socialmediaapi.shared.web.ApiErrorResponse;
import ru.job4j.socialmediaapi.shared.web.CommonErrorCode;

/**
 * Прикладные отказы эндпоинта друзей → HTTP-ответы API-контракта.
 * Действует только для {@link FriendshipController}; срабатывает раньше общего
 * {@code shared.exception.GlobalExceptionHandler}. Технические ошибки чтения запроса (нет {@code userId},
 * параметр неверного типа, {@code limit} вне 1..100) здесь не обрабатываются: на них отвечает
 * {@code GlobalExceptionHandler}.
 */
@RestControllerAdvice(assignableTypes = FriendshipController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class FriendshipExceptionHandler {

    /**
     * В запросе страницы друзей задана только одна часть курсора ({@code afterCreatedAt} или {@code afterId}).
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @ExceptionHandler(IncompleteFriendCursorException.class)
    public ResponseEntity<ApiErrorResponse> handleIncompleteCursor() {
        return CommonErrorCode.VALIDATION_ERROR.response();
    }
}
