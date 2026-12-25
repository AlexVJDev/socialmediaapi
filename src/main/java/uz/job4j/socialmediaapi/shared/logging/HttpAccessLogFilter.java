package uz.job4j.socialmediaapi.shared.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NullMarked;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Пишет в журнал итог каждого HTTP-запроса: метод, путь, статус ответа и длительность.
 * Запись подтверждает, что запрос дошёл до приложения; бизнес-результат подтверждает отдельное событие процесса.
 * <p>
 * Выполняется сразу после {@link RequestIdFilter}: {@code request_id} уже есть в MDC и ещё не удалён.
 * Уровень всегда INFO: причину ошибки пишет её обработчик.
 */
@NullMarked
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class HttpAccessLogFilter extends OncePerRequestFilter {

    /** Имя события: по нему отбираются итоги HTTP-запросов. */
    public static final String EVENT = "http_request_completed";

    /** Имя логгера не зависит от класса. */
    private static final Logger LOG = LoggerFactory.getLogger("http");

    /** Наносекунд в миллисекунде. */
    private static final long NANOS_IN_MILLI = 1_000_000L;

    /**
     * Строка запроса в журнал не попадает: в параметрах могут быть лишние данные.
     * Если исключение вышло за пределы Spring MVC, статус ответа ещё не выставлен, поэтому пишется {@code 500}.
     */
    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.nanoTime();
        int status = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        try {
            chain.doFilter(request, response);
            status = response.getStatus();
        } finally {
            LOG.atInfo()
                    .addKeyValue("event", EVENT)
                    .addKeyValue("method", request.getMethod())
                    .addKeyValue("path", request.getRequestURI())
                    .addKeyValue("status", status)
                    .addKeyValue("duration_ms", (System.nanoTime() - start) / NANOS_IN_MILLI)
                    .log(EVENT);
        }
    }
}
