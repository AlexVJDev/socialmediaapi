package ru.job4j.socialmediaapi.shared.web;

import org.springframework.http.HttpStatus;

/** Error codes common to all modules */
public enum CommonErrorCode implements ErrorCode {

    /**
     * Некорректный запрос: тело не проходит валидацию или поле не того типа, параметры отсутствуют и т.п.
     * Нечитаемое тело — тоже сюда, кроме friendships: там {@link #MALFORMED_JSON}.
     */
    VALIDATION_ERROR(
            HttpStatus.BAD_REQUEST,
            "Некорректное тело или параметры запроса"
    ),
    /** Тело запроса не удалось прочитать как JSON: нарушен синтаксис или тела нет */
    MALFORMED_JSON(
            HttpStatus.BAD_REQUEST,
            "Не удалось прочитать JSON запроса."
    ),
    /** Пользователь, выполняющий запрос, не определён (нет или некорректен {@code X-User-Id}). */
    UNAUTHORIZED(
            HttpStatus.UNAUTHORIZED,
            "Пользователь не определён"
    ),
    /** Unexpected server error: the details are logged and are not disclosed to the client. */
    INTERNAL_ERROR(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "Внутренняя ошибка сервера"
    );

    /** HTTP status of the error response. */
    private final HttpStatus status;

    /** Human-readable {@code detail} of the error response body. */
    private final String detail;

    CommonErrorCode(HttpStatus status, String detail) {
        this.status = status;
        this.detail = detail;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String detail() {
        return detail;
    }
}
