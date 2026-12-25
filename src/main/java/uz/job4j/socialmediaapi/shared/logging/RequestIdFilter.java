package uz.job4j.socialmediaapi.shared.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NullMarked;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Присваивает каждому HTTP-запросу свой id: клиент получает его в заголовке {@value #HEADER},
 * а все записи лога, сделанные при обработке запроса, — в поле {@value #MDC_KEY}.
 * <p>
 * Id всегда создаёт сервер, заголовок {@value #HEADER} из запроса не читается.
 * Фильтр выполняется первым, чтобы id был и в записях остальных фильтров.
 */
@NullMarked
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    /** Заголовок ответа с id запроса. */
    public static final String HEADER = "X-Request-Id";

    /** Ключ MDC, он же имя поля в JSON-записи лога. */
    public static final String MDC_KEY = "request_id";

    /**
     * Заголовок ставится до обработки запроса: после отправки тела добавить его уже нельзя.
     * MDC очищается в {@code finally}, потому что поток сервера переиспользуется для других запросов.
     */
    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = UUID.randomUUID().toString();
        response.setHeader(HEADER, requestId);
        MDC.put(MDC_KEY, requestId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }
}
