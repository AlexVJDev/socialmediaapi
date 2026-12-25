package uz.job4j.socialmediaapi.shared.exception;

import jakarta.validation.ConstraintViolationException;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingPathVariableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import uz.job4j.socialmediaapi.shared.security.UnauthenticatedException;
import uz.job4j.socialmediaapi.shared.web.ApiErrorCode;
import uz.job4j.socialmediaapi.shared.web.ApiErrorViolation;
import uz.job4j.socialmediaapi.shared.web.ApiProblems;

import java.util.Comparator;
import java.util.List;

/**
 * Ошибки, общие для всех модулей. Срабатывает после собственных обработчиков модулей
 * ({@code *ExceptionHandler} в {@code <module>.internal.infrastructure.web}), которые отвечают
 * только на прикладные отказы своего модуля.
 * <p>
 * Технические ошибки чтения запроса (тело не читается или не прошло проверку, параметр отсутствует,
 * неверного типа или вне допустимого диапазона) обрабатываются здесь, одинаково для всех контроллеров:
 * {@code 400} с кодом VALIDATION_ERROR из API-контракта. Нарушения Bean Validation перечисляются
 * в {@code violations}: имя поля и безопасное сообщение по типу ограничения.
 * <p>
 * Тело ошибки — Spring {@link ProblemDetail} ({@link ApiProblems}): {@code code} из {@link ApiErrorCode},
 * {@code instance} (путь запроса) заполняет Spring.
 * <p>
 * Остальные стандартные ошибки Spring MVC (неизвестный URL, неподдерживаемый метод, {@code Content-Type}
 * или {@code Accept}, …) отвечает {@link ResponseEntityExceptionHandler} своим статусом и телом Spring
 * {@code ProblemDetail}; иначе {@link #handleUnexpected(Exception)} превратил бы их в {@code 500}.
 */
@NullMarked
@RestControllerAdvice
@Order()
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    /** Logs unexpected errors that are hidden from the client. */
    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Сообщение записи о любом непредвиденном сбое: одно и то же, чтобы искать такие записи по имени.
     * Текст исключения остаётся в {@code stack_trace}.
     */
    private static final String UNEXPECTED_ERROR = "unexpected_error";

    /**
     * Порядок {@code violations}: Bean Validation отдаёт нарушения из {@code Set} в произвольном порядке,
     * ответ должен быть стабильным для клиента и тестов.
     */
    private static final Comparator<ApiErrorViolation> VIOLATION_ORDER = Comparator
            .comparing(ApiErrorViolation::getField)
            .thenComparing(ApiErrorViolation::getMessage);

    /**
     * Тело запроса не прошло проверку контракта ({@code @Valid}): нет обязательного поля, длина вне допустимой и т. п.
     * Каждое нарушение поля — элемент {@code violations}. Отклонённое значение и сообщение Bean Validation
     * в ответ не попадают: сообщение выбирается по типу ограничения, см. {@link #violationMessage(String)}.
     * Нарушения упорядочены по имени поля, затем по сообщению; несколько нарушений одного поля сохраняются.
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR и {@code violations}
     */
    @Override
    protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<ApiErrorViolation> violations = exception.getBindingResult().getFieldErrors().stream()
                .map(GlobalExceptionHandler::violation)
                .sorted(VIOLATION_ORDER)
                .toList();
        return handleExceptionInternal(exception, ApiProblems.validationProblem(violations), headers, status, request);
    }

    /**
     * Тело запроса не читается: некорректный JSON или значение не преобразуется (например, id не UUID).
     * У заявок в друзья на это отвечает свой обработчик ({@code MALFORMED_JSON}).
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @Override
    protected @Nullable ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException exception, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return validationError(exception, headers, status, request);
    }

    /**
     * Нет обязательного query-параметра.
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @Override
    protected @Nullable ResponseEntity<Object> handleMissingServletRequestParameter(
            MissingServletRequestParameterException exception, HttpHeaders headers, HttpStatusCode status,
            WebRequest request) {
        return validationError(exception, headers, status, request);
    }

    /**
     * Path- или query-параметр неверного типа ({@code MethodArgumentTypeMismatchException}): id не UUID,
     * значение не из списка, {@code limit} или {@code afterCreatedAt} не преобразуются.
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @Override
    protected @Nullable ResponseEntity<Object> handleTypeMismatch(
            TypeMismatchException exception, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return validationError(exception, headers, status, request);
    }

    /**
     * Path-параметр пуст после преобразования (например, {@code postId} из пробелов). Spring по умолчанию
     * отвечает {@code 500}, но это ошибка клиента.
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @Override
    protected @Nullable ResponseEntity<Object> handleMissingPathVariable(
            MissingPathVariableException exception, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return validationError(exception, headers, HttpStatus.BAD_REQUEST, request);
    }

    /**
     * Параметр вне диапазона контракта ({@code limit} вне 1..100). Проверку выполняет {@code @Validated}
     * на сгенерированных {@code *Api}-интерфейсах, поэтому приходит не {@code HandlerMethodValidationException},
     * а {@link ConstraintViolationException}.
     *
     * @return {@code 400} с телом ошибки VALIDATION_ERROR
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation() {
        return ApiProblems.validationProblem(List.of());
    }

    /**
     * Пользователь, выполняющий запрос, не определён
     * (исключение бросает {@link uz.job4j.socialmediaapi.shared.security.CurrentUserProvider}).
     * Это не ошибка приложения, в лог не пишется.
     *
     * @return {@code 401} с телом ошибки UNAUTHORIZED
     */
    @ExceptionHandler(UnauthenticatedException.class)
    public ProblemDetail handleUnauthenticated() {
        return ApiProblems.problem(HttpStatus.UNAUTHORIZED, ApiProblems.UNAUTHORIZED, ApiErrorCode.UNAUTHORIZED);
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
    public ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException exception) {
        LOG.error(UNEXPECTED_ERROR, exception);
        return internalError();
    }

    /**
     * Any other exception not handled by a module or by Spring MVC: a bug or a failure of the infrastructure.
     * The exception goes to the log; its message is not returned, as it may hold SQL or class names.
     *
     * @param exception unexpected exception
     * @return {@code 500} with the INTERNAL_ERROR error body
     */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception exception) {
        LOG.error(UNEXPECTED_ERROR, exception);
        return internalError();
    }

    /**
     * Ошибка ввода без перечня полей. Переопределяемые методы {@link ResponseEntityExceptionHandler} возвращают
     * {@code ResponseEntity<Object>}; {@code handleExceptionInternal} сохраняет заголовки и отдаёт тело
     * как {@code application/problem+json}.
     *
     * @param exception ошибка чтения запроса
     * @param headers   заголовки ответа, подготовленные Spring
     * @param status    статус ответа ({@code 400})
     * @param request   текущий запрос
     * @return {@code 400} с телом ошибки VALIDATION_ERROR без {@code violations}
     */
    private @Nullable ResponseEntity<Object> validationError(
            Exception exception, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return handleExceptionInternal(exception, ApiProblems.validationProblem(List.of()), headers, status, request);
    }

    /**
     * @return {@code 500} с телом ошибки INTERNAL_ERROR; подробности только в журнале
     */
    private static ProblemDetail internalError() {
        return ApiProblems.problem(
                HttpStatus.INTERNAL_SERVER_ERROR, ApiProblems.INTERNAL_ERROR, ApiErrorCode.INTERNAL_ERROR);
    }

    /**
     * @param error нарушение ограничения поля тела запроса
     * @return элемент {@code violations}: имя поля и безопасное сообщение
     */
    private static ApiErrorViolation violation(FieldError error) {
        return new ApiErrorViolation(error.getField(), violationMessage(error.getCode()));
    }

    /**
     * Сообщение по типу ограничения Bean Validation: текст не зависит от локали и не содержит значения поля.
     *
     * @param constraint имя аннотации ограничения ({@code FieldError.getCode()}), может быть {@code null}
     * @return безопасное сообщение для клиента
     */
    private static String violationMessage(@Nullable String constraint) {
        if (constraint == null) {
            return "Недопустимое значение";
        }
        return switch (constraint) {
            case "NotNull" -> "Поле обязательно";
            case "Size" -> "Недопустимая длина";
            case "Pattern" -> "Недопустимый формат";
            default -> "Недопустимое значение";
        };
    }
}
