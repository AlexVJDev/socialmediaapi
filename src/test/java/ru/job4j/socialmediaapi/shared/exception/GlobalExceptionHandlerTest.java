package ru.job4j.socialmediaapi.shared.exception;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ProblemDetail;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Общий обработчик ошибок: непредвиденные ошибки")
class GlobalExceptionHandlerTest {

    /** Handler under test. */
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("DataIntegrityViolationException даёт 500 INTERNAL_ERROR без деталей БД")
    void whenDataIntegrityViolationThenInternalErrorWithoutDetails() {
        var exception = new DataIntegrityViolationException(
                "violates check constraint \"chk_friendship_offer_different_users\""
        );

        expectInternalError(handler.handleDataIntegrityViolation(exception));
    }

    @Test
    @DisplayName("Любое другое исключение даёт 500 INTERNAL_ERROR без текста исключения")
    void whenUnexpectedExceptionThenInternalErrorWithoutMessage() {
        expectInternalError(handler.handleUnexpected(new IllegalStateException("select * from secret_table")));
    }

    /**
     * Тело непредвиденной ошибки: только статус, общий текст и код, без деталей исключения.
     *
     * @param problem ответ обработчика
     */
    private static void expectInternalError(ProblemDetail problem) {
        assertThat(problem.getStatus()).isEqualTo(500);
        assertThat(problem.getDetail()).isEqualTo("Внутренняя ошибка сервера");
        assertThat(problem.getProperties()).containsOnlyKeys("code").containsEntry("code", "INTERNAL_ERROR");
    }
}
