package uz.job4j.socialmediaapi.friendships.internal.infrastructure.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.HandlerMethod;
import uz.job4j.socialmediaapi.shared.web.ApiErrorCode;
import uz.job4j.socialmediaapi.shared.web.ApiProblems;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferActorMismatchException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyAcceptedException;
import uz.job4j.socialmediaapi.friendships.internal.application.exception.FriendshipOfferAlreadyExistsException;
import uz.job4j.socialmediaapi.friendships.internal.application.exception.IncompleteFriendshipOfferCursorException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyPendingException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyRejectedException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferToSelfException;
import uz.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferNotFoundException;
import tools.jackson.databind.DatabindException;

import java.util.List;

/**
 * Прикладные отказы эндпоинтов заявок в друзья → HTTP-ответы API-контракта.
 * Действует только для {@link FriendshipOfferController}; срабатывает раньше общего
 * {@code shared.exception.GlobalExceptionHandler}. Технические ошибки чтения запроса (тело невалидно,
 * параметр отсутствует, неверного типа или вне диапазона) здесь не обрабатываются: на них отвечает
 * {@code GlobalExceptionHandler}. Исключение — нечитаемое тело, см. {@link #handleUnreadableBody}.
 * Тело ошибки — {@code ProblemDetail} с {@code code} из {@code ApiErrorCode} (см. {@link ApiProblems}).
 * <p>
 * Каждый прикладной отказ пишется в лог один раз, на уровне WARN, с тем же машинным кодом, что и в ответе
 * (см. {@link #logFailure(HandlerMethod, String, ApiErrorCode)}). Ошибки запроса ({@code 400}) не логируются.
 */
@RestControllerAdvice(assignableTypes = FriendshipOfferController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class FriendshipOfferExceptionHandler {

    /** Логирует прикладные отказы. */
    private static final Logger LOG = LoggerFactory.getLogger(FriendshipOfferExceptionHandler.class);

    /** Имя события отказа в логе. */
    private static final String FAILED_EVENT = "friendship_offer_failed";

    /** {@code result}: отказ из-за текущего состояния заявки. */
    private static final String CONFLICT = "conflict";

    /** {@code result}: действие запрещено этому пользователю. */
    private static final String DENIED = "denied";

    /** {@code result}: заявки нет. */
    private static final String MISSING = "not_found";

    /** {@code detail} ошибки FRIENDSHIP_OFFER_TO_SELF. */
    private static final String TO_SELF = "Нельзя предложить дружбу самому себе.";

    /** {@code detail} ответа FRIENDSHIP_OFFER_ALREADY_PENDING. */
    private static final String ALREADY_PENDING = "Предложение дружбы уже отправлено";

    /** {@code detail} ошибки ACCESS_DENIED. */
    private static final String ACCESS_DENIED = "Решение по заявке может принять только её получатель";

    /** {@code detail} ошибки FRIENDSHIP_OFFER_NOT_FOUND. */
    private static final String NOT_FOUND = "Предложение дружбы не найдено";

    /** {@code detail} ошибки FRIENDSHIP_OFFER_ALREADY_ACCEPTED. */
    private static final String ALREADY_ACCEPTED = "Предложение дружбы уже принято";

    /** {@code detail} ошибки FRIENDSHIP_OFFER_ALREADY_REJECTED. */
    private static final String ALREADY_REJECTED = "Предложение дружбы уже отклонено";

    /** {@code detail} ошибки FRIENDSHIP_OFFER_ALREADY_EXISTS. */
    private static final String ALREADY_EXISTS = "Предложение дружбы для этой пары уже существует";

    /**
     * Заявка самому себе ({@code toUserId} = {@code X-User-Id}): запрос прочитан и корректен,
     * но противоречит правилу заявок.
     *
     * @param handlerMethod вызванный метод контроллера
     * @return {@code 409} с телом ошибки FRIENDSHIP_OFFER_TO_SELF
     */
    @ExceptionHandler(FriendshipOfferToSelfException.class)
    public ProblemDetail handleToSelf(HandlerMethod handlerMethod) {
        logFailure(handlerMethod, DENIED, ApiErrorCode.FRIENDSHIP_OFFER_TO_SELF);
        return ApiProblems.problem(HttpStatus.CONFLICT, TO_SELF, ApiErrorCode.FRIENDSHIP_OFFER_TO_SELF);
    }

    /**
     * В запросе страницы заявок задана только одна часть курсора. Код тот же, что у технических ошибок
     * запроса, — VALIDATION_ERROR.
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @ExceptionHandler(IncompleteFriendshipOfferCursorException.class)
    public ProblemDetail handleIncompleteCursor() {
        return ApiProblems.validationProblem(List.of());
    }

    /**
     * Тело create не преобразовалось в DTO: Spring MVC уже выбрал метод контроллера.
     * Срабатывает раньше {@code GlobalExceptionHandler.handleHttpMessageNotReadable}.
     * <ul>
     *     <li>JSON синтаксически верен, но поле не того типа ({@code toUserId} не UUID):
     *     причина — {@link DatabindException}, ответ VALIDATION_ERROR;</li>
     *     <li>синтаксис JSON нарушен или тела нет: ответ MALFORMED_JSON.</li>
     * </ul>
     *
     * @param exception ошибка чтения тела запроса
     * @return {@code 400} с телом ошибки MALFORMED_JSON или VALIDATION_ERROR
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadableBody(HttpMessageNotReadableException exception) {
        if (exception.getCause() instanceof DatabindException) {
            return ApiProblems.validationProblem(List.of());
        }
        return ApiProblems.problem(HttpStatus.BAD_REQUEST, ApiProblems.MALFORMED_JSON, ApiErrorCode.MALFORMED_JSON);
    }

    /**
     * Повторная или встречная заявка, пока заявка пары ждёт решения:
     * ничего не изменилось.
     *
     * @param handlerMethod вызванный метод контроллера
     * @return {@code 200} с телом FRIENDSHIP_OFFER_ALREADY_PENDING
     */
    @ExceptionHandler(FriendshipOfferAlreadyPendingException.class)
    public ProblemDetail handleAlreadyPending(HandlerMethod handlerMethod) {
        logFailure(handlerMethod, CONFLICT, ApiErrorCode.FRIENDSHIP_OFFER_ALREADY_PENDING);
        return ApiProblems.problem(HttpStatus.OK, ALREADY_PENDING, ApiErrorCode.FRIENDSHIP_OFFER_ALREADY_PENDING);
    }

    /**
     * Решение по заявке (принять или отклонить) принимает не её получатель.
     *
     * @param handlerMethod вызванный метод контроллера
     * @return {@code 403} с телом ошибки ACCESS_DENIED
     */
    @ExceptionHandler(FriendshipOfferActorMismatchException.class)
    public ProblemDetail handleActorMismatch(HandlerMethod handlerMethod) {
        logFailure(handlerMethod, DENIED, ApiErrorCode.ACCESS_DENIED);
        return ApiProblems.problem(HttpStatus.FORBIDDEN, ACCESS_DENIED, ApiErrorCode.ACCESS_DENIED);
    }

    /**
     * Чтение несуществующей заявки или решение по ней.
     *
     * @param handlerMethod вызванный метод контроллера
     * @return {@code 404} с телом ошибки FRIENDSHIP_OFFER_NOT_FOUND
     */
    @ExceptionHandler(FriendshipOfferNotFoundException.class)
    public ProblemDetail handleNotFound(HandlerMethod handlerMethod) {
        logFailure(handlerMethod, MISSING, ApiErrorCode.FRIENDSHIP_OFFER_NOT_FOUND);
        return ApiProblems.problem(HttpStatus.NOT_FOUND, NOT_FOUND, ApiErrorCode.FRIENDSHIP_OFFER_NOT_FOUND);
    }

    /**
     * Заявка уже принята: повторная или встречная заявка, решение по принятой заявке.
     *
     * @param handlerMethod вызванный метод контроллера
     * @return {@code 409} с телом ошибки FRIENDSHIP_OFFER_ALREADY_ACCEPTED
     */
    @ExceptionHandler(FriendshipOfferAlreadyAcceptedException.class)
    public ProblemDetail handleAlreadyAccepted(HandlerMethod handlerMethod) {
        logFailure(handlerMethod, CONFLICT, ApiErrorCode.FRIENDSHIP_OFFER_ALREADY_ACCEPTED);
        return ApiProblems.problem(
                HttpStatus.CONFLICT, ALREADY_ACCEPTED, ApiErrorCode.FRIENDSHIP_OFFER_ALREADY_ACCEPTED);
    }

    /**
     * Заявка уже отклонена: повторная или встречная заявка, решение по отклонённой заявке.
     *
     * @param handlerMethod вызванный метод контроллера
     * @return {@code 409} с телом ошибки FRIENDSHIP_OFFER_ALREADY_REJECTED
     */
    @ExceptionHandler(FriendshipOfferAlreadyRejectedException.class)
    public ProblemDetail handleAlreadyRejected(HandlerMethod handlerMethod) {
        logFailure(handlerMethod, CONFLICT, ApiErrorCode.FRIENDSHIP_OFFER_ALREADY_REJECTED);
        return ApiProblems.problem(
                HttpStatus.CONFLICT, ALREADY_REJECTED, ApiErrorCode.FRIENDSHIP_OFFER_ALREADY_REJECTED);
    }

    /**
     * Сервис пробрасывает дубликат, только если существующую заявку не удалось прочитать
     * после нарушения уникального ключа (см. {@code FriendshipOfferCreate}): заявка есть,
     * но её статус неизвестен, поэтому клиент получает конфликт: заявка пары уже существует.
     * Такого быть не должно, поэтому в лог пишется и исключение.
     *
     * @param exception     дубликат, о котором сообщило хранилище
     * @param handlerMethod вызванный метод контроллера
     * @return {@code 409} с телом ошибки FRIENDSHIP_OFFER_ALREADY_EXISTS
     */
    @ExceptionHandler(FriendshipOfferAlreadyExistsException.class)
    public ProblemDetail handleAlreadyExists(
            FriendshipOfferAlreadyExistsException exception, HandlerMethod handlerMethod) {
        logFailure(handlerMethod, CONFLICT, ApiErrorCode.FRIENDSHIP_OFFER_ALREADY_EXISTS, exception);
        return ApiProblems.problem(HttpStatus.CONFLICT, ALREADY_EXISTS, ApiErrorCode.FRIENDSHIP_OFFER_ALREADY_EXISTS);
    }

    /**
     * Пишет отказ без исключения: это ожидаемый исход, stack trace не нужен.
     *
     * @param handlerMethod вызванный метод контроллера
     * @param result        чем закончилась операция
     * @param code          машинный код из ответа клиенту
     */
    private static void logFailure(HandlerMethod handlerMethod, String result, ApiErrorCode code) {
        logFailure(handlerMethod, result, code, null);
    }

    /**
     * Пишет отказ, при необходимости — с исключением.
     *
     * @param handlerMethod вызванный метод контроллера
     * @param result        чем закончилась операция
     * @param code          машинный код из ответа клиенту
     * @param cause         исключение для {@code stack_trace} или {@code null}
     */
    private static void logFailure(HandlerMethod handlerMethod, String result, ApiErrorCode code, Throwable cause) {
        LOG.atWarn()
                .addKeyValue("event", FAILED_EVENT)
                .addKeyValue("operation", operation(handlerMethod))
                .addKeyValue("result", result)
                .addKeyValue("code", code.getValue())
                .setCause(cause)
                .log(FAILED_EVENT);
    }

    /**
     * Одно исключение приходит из разных операций, поэтому операция определяется по методу контроллера.
     *
     * @param handlerMethod вызванный метод контроллера
     * @return имя операции в логе; у неизвестного метода — его имя
     */
    private static String operation(HandlerMethod handlerMethod) {
        String method = handlerMethod.getMethod().getName();
        return switch (method) {
            case "createFriendshipOffer" -> "create_friendship_offer";
            case "acceptFriendshipOffer" -> "accept_friendship_offer";
            case "rejectFriendshipOffer" -> "reject_friendship_offer";
            case "getFriendshipOffer" -> "get_friendship_offer";
            default -> method;
        };
    }
}
