package uz.job4j.socialmediaapi.shared.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

import java.util.List;

/**
 * Построитель тел ошибок API-контракта ({@code docs/api/schemas/api-error-response.yaml}).
 * <p>
 * Ответ — Spring {@link ProblemDetail} ({@code application/problem+json}). Код ошибки {@code code}
 * берётся из сгенерированного enum {@link ApiErrorCode} и пишется дополнительным свойством верхнего уровня.
 * {@code instance} (путь запроса) Spring заполняет сам, когда обработчик возвращает {@code ProblemDetail};
 * {@code title} — название HTTP-статуса, {@code type} не передаётся.
 * <p>
 * Здесь же тексты {@code detail} общих ошибок; тексты прикладных отказов — в advice своего модуля.
 */
public final class ApiProblems {

    /** {@code detail} ошибки VALIDATION_ERROR. */
    public static final String VALIDATION_ERROR = "Некорректное тело или параметры запроса";

    /** {@code detail} ошибки MALFORMED_JSON. */
    public static final String MALFORMED_JSON = "Не удалось прочитать JSON запроса.";

    /** {@code detail} ошибки UNAUTHORIZED. */
    public static final String UNAUTHORIZED = "Пользователь не определён";

    /** {@code detail} ошибки INTERNAL_ERROR: подробности не раскрываются клиенту. */
    public static final String INTERNAL_ERROR = "Внутренняя ошибка сервера";

    /** Имя свойства с кодом ошибки. */
    private static final String CODE = "code";

    /** Имя свойства с нарушениями ограничений полей. */
    private static final String VIOLATIONS = "violations";

    private ApiProblems() {
    }

    /**
     * Тело ошибки с HTTP-статусом, пояснением и кодом из контракта.
     *
     * @param status HTTP-статус ответа
     * @param detail понятное человеку пояснение
     * @param code   машинный код ошибки
     * @return {@code ProblemDetail} со свойством {@code code}
     */
    public static ProblemDetail problem(HttpStatus status, String detail, ApiErrorCode code) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty(CODE, code.getValue());
        return problem;
    }

    /**
     * Ошибка VALIDATION_ERROR ({@code 400}). Свойство {@code violations} добавляется, только если список не пуст:
     * его заполняют нарушения Bean Validation, у остальных ошибок ввода (тип, параметр) полей нет.
     *
     * @param violations нарушения ограничений полей тела запроса, может быть пустым
     * @return {@code ProblemDetail} с кодом VALIDATION_ERROR
     */
    public static ProblemDetail validationProblem(List<ApiErrorViolation> violations) {
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, VALIDATION_ERROR, ApiErrorCode.VALIDATION_ERROR);
        if (!violations.isEmpty()) {
            problem.setProperty(VIOLATIONS, violations);
        }
        return problem;
    }
}
