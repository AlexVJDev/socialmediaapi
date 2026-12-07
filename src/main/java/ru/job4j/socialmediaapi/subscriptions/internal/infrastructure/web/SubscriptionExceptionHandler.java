package ru.job4j.socialmediaapi.subscriptions.internal.infrastructure.web;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import ru.job4j.socialmediaapi.subscriptions.internal.domain.exception.SubscriptionToSelfException;
import ru.job4j.socialmediaapi.shared.web.ApiErrorResponse;
import ru.job4j.socialmediaapi.shared.web.CommonErrorCode;

/**
 * Прикладные отказы эндпоинтов подписок → HTTP-ответы API-контракта.
 * Действует только для {@link SubscriptionController}; срабатывает раньше общего
 * {@code shared.exception.GlobalExceptionHandler}. Технические ошибки чтения запроса (нет {@code userId},
 * он не UUID, тело не читается или без {@code userId}) здесь не обрабатываются: на них отвечает
 * {@code GlobalExceptionHandler}.
 */
@RestControllerAdvice(assignableTypes = SubscriptionController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SubscriptionExceptionHandler {

    /**
     * Подписка на самого себя ({@code userId} = {@code X-User-Id}).
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @ExceptionHandler(SubscriptionToSelfException.class)
    public ResponseEntity<ApiErrorResponse> handleSubscriptionToSelf() {
        return CommonErrorCode.VALIDATION_ERROR.response();
    }
}
