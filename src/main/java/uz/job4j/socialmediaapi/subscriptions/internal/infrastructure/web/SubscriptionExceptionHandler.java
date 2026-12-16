package uz.job4j.socialmediaapi.subscriptions.internal.infrastructure.web;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import uz.job4j.socialmediaapi.shared.web.ApiErrorCode;
import uz.job4j.socialmediaapi.shared.web.ApiProblems;
import uz.job4j.socialmediaapi.subscriptions.internal.domain.exception.SubscriptionToSelfException;

/**
 * Прикладные отказы {@link SubscriptionController} в Problem Details; технические ошибки запроса
 * обрабатывает {@code GlobalExceptionHandler}.
 */
@RestControllerAdvice(assignableTypes = SubscriptionController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SubscriptionExceptionHandler {

    /** Текст ошибки подписки на себя. */
    private static final String SELF_SUBSCRIPTION = "Нельзя подписаться на самого себя";

    /**
     * Подписка на самого себя ({@code followedUserId} = {@code X-User-Id}): запрос корректен,
     * но противоречит правилу подписок.     *
     * @return {@code 409} с телом ошибки SELF_SUBSCRIPTION
     */
    @ExceptionHandler(SubscriptionToSelfException.class)
    public ProblemDetail handleSelfSubscription() {
        return ApiProblems.problem(HttpStatus.CONFLICT, SELF_SUBSCRIPTION, ApiErrorCode.SELF_SUBSCRIPTION);
    }
}
