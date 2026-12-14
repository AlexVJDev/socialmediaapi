package ru.job4j.socialmediaapi.friendships.internal.infrastructure.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import ru.job4j.socialmediaapi.shared.web.ApiErrorResponse;
import ru.job4j.socialmediaapi.shared.web.CommonErrorCode;
import ru.job4j.socialmediaapi.friendships.internal.infrastructure.web.error.FriendshipOfferErrorCode;
import ru.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyAcceptedException;
import ru.job4j.socialmediaapi.friendships.internal.application.exception.FriendshipOfferAlreadyExistsException;
import ru.job4j.socialmediaapi.friendships.internal.application.exception.IncompleteFriendshipOfferCursorException;
import ru.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyPendingException;
import ru.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferAlreadyRejectedException;
import ru.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipOfferToSelfException;
import ru.job4j.socialmediaapi.friendships.internal.domain.exception.FriendshipRequestNotFoundException;
import tools.jackson.databind.DatabindException;

/**
 * Прикладные отказы эндпоинтов заявок в друзья → HTTP-ответы API-контракта.
 * Действует только для {@link FriendshipOfferController}; срабатывает раньше общего
 * {@code shared.exception.GlobalExceptionHandler}. Технические ошибки чтения запроса (тело невалидно,
 * параметр отсутствует, неверного типа или вне диапазона) здесь не обрабатываются: на них отвечает
 * {@code GlobalExceptionHandler}. Исключение — нечитаемое тело, см. {@link #handleUnreadableBody}.
 */
@RestControllerAdvice(assignableTypes = FriendshipOfferController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class FriendshipOfferExceptionHandler {

    /** Логирует дубликат, статус которого не удалось прочитать. */
    private static final Logger LOG = LoggerFactory.getLogger(FriendshipOfferExceptionHandler.class);

    /**
     * Прикладные правила входных данных заявок: заявка самому себе ({@code toUserId} = {@code X-User-Id})
     * или в запросе страницы заявок задана только одна часть курсора. Код тот же, что у технических ошибок
     * запроса, — VALIDATION_ERROR.
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @ExceptionHandler({
            FriendshipOfferToSelfException.class,
            IncompleteFriendshipOfferCursorException.class
    })
    public ResponseEntity<ApiErrorResponse> handleInvalidRequest() {
        return CommonErrorCode.VALIDATION_ERROR.response();
    }

    /**
     * Тело create, accept, reject не преобразовалось в DTO: Spring MVC уже выбрал метод контроллера.
     * Срабатывает раньше {@code GlobalExceptionHandler.handleHttpMessageNotReadable}.
     * <ul>
     *     <li>JSON синтаксически верен, но поле не того типа ({@code toUserId} или {@code offerId} не UUID):
     *     причина — {@link DatabindException}, ответ VALIDATION_ERROR;</li>
     *     <li>синтаксис JSON нарушен или тела нет: ответ MALFORMED_JSON.</li>
     * </ul>
     *
     * @param exception ошибка чтения тела запроса
     * @return {@code 400} с телом ошибки MALFORMED_JSON или VALIDATION_ERROR
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadableBody(HttpMessageNotReadableException exception) {
        if (exception.getCause() instanceof DatabindException) {
            return CommonErrorCode.VALIDATION_ERROR.response();
        }
        return CommonErrorCode.MALFORMED_JSON.response();
    }

    /**
     * Повторная или встречная заявка, пока заявка пары ждёт решения:
     * ничего не изменилось.
     *
     * @return {@code 200} с телом FRIENDSHIP_OFFER_ALREADY_PENDING
     */
    @ExceptionHandler(FriendshipOfferAlreadyPendingException.class)
    public ResponseEntity<ApiErrorResponse> handleAlreadyPending() {
        return FriendshipOfferErrorCode.FRIENDSHIP_OFFER_ALREADY_PENDING.response();
    }

    /**
     * Принятие/отклонение заявки, которой нет или получатель которой не тот, кто действует
     * (чужая заявка не раскрывается); чтение несуществующей заявки.
     *
     * @return {@code 404} с телом ошибки FRIENDSHIP_OFFER_NOT_FOUND
     */
    @ExceptionHandler(FriendshipRequestNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound() {
        return FriendshipOfferErrorCode.FRIENDSHIP_OFFER_NOT_FOUND.response();
    }

    @ExceptionHandler(FriendshipOfferAlreadyAcceptedException.class)
    public ResponseEntity<ApiErrorResponse> handleAlreadyAccepted() {
        return FriendshipOfferErrorCode.FRIENDSHIP_OFFER_ALREADY_ACCEPTED.response();
    }

    @ExceptionHandler(FriendshipOfferAlreadyRejectedException.class)
    public ResponseEntity<ApiErrorResponse> handleAlreadyRejected() {
        return FriendshipOfferErrorCode.FRIENDSHIP_OFFER_ALREADY_REJECTED.response();
    }

    /**
     * Сервис пробрасывает дубликат, только если существующую заявку не удалось прочитать
     * после нарушения уникального ключа (см. {@code CreateFriendshipOffer}): заявка есть,
     * но её статус неизвестен, поэтому клиент получает конфликт: заявка пары уже существует.
     * Случай логируется, потому что его не должно быть.
     *
     * @param exception дубликат, о котором сообщило хранилище
     * @return {@code 409} с телом ошибки FRIENDSHIP_OFFER_ALREADY_EXISTS
     */
    @ExceptionHandler(FriendshipOfferAlreadyExistsException.class)
    public ResponseEntity<ApiErrorResponse> handleAlreadyExists(FriendshipOfferAlreadyExistsException exception) {
        LOG.warn("Friendship offer already exists but its status could not be read: {}",
                exception.getMessage(), exception);
        return FriendshipOfferErrorCode.FRIENDSHIP_OFFER_ALREADY_EXISTS.response();
    }
}
