package ru.job4j.socialmediaapi.shared.exception;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingPathVariableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import ru.job4j.socialmediaapi.shared.security.UnauthenticatedException;
import ru.job4j.socialmediaapi.shared.web.ApiErrorResponse;
import ru.job4j.socialmediaapi.shared.web.CommonErrorCode;

/**
 * Ошибки, общие для всех модулей. Срабатывает после собственных обработчиков модулей
 * ({@code *ExceptionHandler} в {@code <module>.internal.infrastructure.web}), которые отвечают
 * только на прикладные отказы своего модуля.
 * <p>
 * Технические ошибки чтения запроса (тело не читается или не прошло проверку, параметр отсутствует,
 * неверного типа или вне допустимого диапазона) обрабатываются здесь, одинаково для всех контроллеров:
 * {@code 400} с кодом VALIDATION_ERROR из API-контракта.
 * <p>
 * Остальные стандартные ошибки Spring MVC (неизвестный URL, неподдерживаемый метод, {@code Content-Type}
 * или {@code Accept}, …) отвечает {@link ResponseEntityExceptionHandler} своим статусом и телом Spring
 * {@code ProblemDetail}; иначе {@link #handleUnexpected(Exception)} превратил бы их в {@code 500}.
 */
@RestControllerAdvice
@Order()
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    /** Logs unexpected errors that are hidden from the client. */
    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Тело запроса не прошло проверку контракта ({@code @Valid}): нет обязательного поля, длина вне допустимой и т. п.
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return validationError();
    }

    /**
     * Тело запроса не читается: некорректный JSON или значение не преобразуется (например, id не UUID).
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException exception, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return validationError();
    }

    /**
     * Нет обязательного query-параметра.
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(
            MissingServletRequestParameterException exception, HttpHeaders headers, HttpStatusCode status,
            WebRequest request) {
        return validationError();
    }

    /**
     * Path- или query-параметр неверного типа ({@code MethodArgumentTypeMismatchException}): id не UUID,
     * значение не из списка, {@code limit} или {@code afterCreatedAt} не преобразуются.
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @Override
    protected ResponseEntity<Object> handleTypeMismatch(
            TypeMismatchException exception, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return validationError();
    }

    /**
     * Path-параметр пуст после преобразования (например, {@code postId} из пробелов). Spring по умолчанию
     * отвечает {@code 500}, но это ошибка клиента.
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @Override
    protected ResponseEntity<Object> handleMissingPathVariable(
            MissingPathVariableException exception, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return validationError();
    }

    /**
     * Параметр вне диапазона контракта ({@code limit} вне 1..100). Проверку выполняет {@code @Validated}
     * на сгенерированных {@code *Api}-интерфейсах, поэтому приходит не {@code HandlerMethodValidationException},
     * а {@link ConstraintViolationException}.
     *
     * @param exception нарушение ограничения параметра метода контроллера
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleConstraintViolation(ConstraintViolationException exception) {
        return CommonErrorCode.VALIDATION_ERROR.response();
    }

    /**
     * Пользователь, выполняющий запрос, не определён. Это не ошибка приложения, в лог не пишется.
     *
     * @param exception брошено {@link ru.job4j.socialmediaapi.shared.security.CurrentUserProvider}
     * @return {@code 401} с телом ошибки UNAUTHORIZED
     */
    @ExceptionHandler(UnauthenticatedException.class)
    public ResponseEntity<ApiErrorResponse> handleUnauthenticated(UnauthenticatedException exception) {
        return CommonErrorCode.UNAUTHORIZED.response();
    }

    /**
     * A database constraint fired although the application checks the rules before:
     * this is a bug, not a business outcome. The PostgreSQL message (with the
     * constraint name) goes to the log, the client gets a generic body.
     *
     * @param exception violation reported by Spring JDBC
     * @return {@code 500} with the INTERNAL_ERROR error body
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException exception) {
        LOG.error("Unexpected database constraint violation: {}",
                exception.getMostSpecificCause().getMessage(), exception);
        return CommonErrorCode.INTERNAL_ERROR.response();
    }

    /**
     * Any other exception not handled by a module or by Spring MVC: a bug or a failure of the infrastructure.
     * The exception goes to the log; its message is not returned, as it may hold SQL or class names.
     *
     * @param exception unexpected exception
     * @return {@code 500} with the INTERNAL_ERROR error body
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(Exception exception) {
        LOG.error("Unexpected error: {}", exception.getMessage(), exception);
        return CommonErrorCode.INTERNAL_ERROR.response();
    }

    /**
     * Переопределяемые методы {@link ResponseEntityExceptionHandler} возвращают {@code ResponseEntity<Object>},
     * поэтому ответ VALIDATION_ERROR копируется с теми же статусом, заголовками и телом.
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR и типом {@code application/problem+json}
     */
    private static ResponseEntity<Object> validationError() {
        ResponseEntity<ApiErrorResponse> response = CommonErrorCode.VALIDATION_ERROR.response();
        return new ResponseEntity<>(response.getBody(), response.getHeaders(), response.getStatusCode());
    }
}
