package ru.job4j.socialmediaapi.posts.internal.infrastructure.web;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import ru.job4j.socialmediaapi.posts.internal.application.exception.IncompleteFeedCursorException;
import ru.job4j.socialmediaapi.posts.internal.domain.exception.PostNotFoundException;
import ru.job4j.socialmediaapi.shared.web.ApiErrorCode;
import ru.job4j.socialmediaapi.shared.web.ApiProblems;

import java.util.List;

/**
 * Прикладные отказы эндпоинтов постов и ленты → HTTP-ответы API-контракта.
 * Действует только для {@link PostController} и {@link FeedController}; срабатывает раньше общего
 * {@code shared.exception.GlobalExceptionHandler}. Технические ошибки чтения запроса (тело не читается
 * или невалидно, параметр отсутствует, пуст, неверного типа или вне диапазона) здесь не обрабатываются:
 * на них отвечает {@code GlobalExceptionHandler}.
 */
@RestControllerAdvice(assignableTypes = {PostController.class, FeedController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PostExceptionHandler {

    /** {@code detail} ошибки POST_NOT_FOUND. */
    private static final String POST_NOT_FOUND = "Пост не найден";

    /**
     * В запросе страницы постов или ленты задана только одна часть курсора
     * ({@code afterCreatedAt} или {@code afterId}).
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @ExceptionHandler(IncompleteFeedCursorException.class)
    public ProblemDetail handleIncompleteCursor() {
        return ApiProblems.validationProblem(List.of());
    }

    /**
     * Поста нет или он удалён.
     *
     * @return {@code 404} с телом ошибки POST_NOT_FOUND
     */
    @ExceptionHandler(PostNotFoundException.class)
    public ProblemDetail handleNotFound() {
        return ApiProblems.problem(HttpStatus.NOT_FOUND, POST_NOT_FOUND, ApiErrorCode.POST_NOT_FOUND);
    }
}
