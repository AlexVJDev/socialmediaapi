package uz.job4j.socialmediaapi.shared.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Присваивает каждому HTTP-запросу свой id: клиент получает его в заголовке {@value #HEADER},
 * а все записи лога, сделанные при обработке запроса, — в поле {@value #MDC_KEY}.
 * <p>
 * Клиент может передать свой id в том же заголовке: он принимается, только если подходит под {@link #VALID},
 * иначе создаётся UUID. Это метка для поиска: личность клиента она не подтверждает и в авторизации не участвует.
 * <p>
 * Фильтр выполняется первым, чтобы id был и в записях остальных фильтров.
 */
@NullMarked
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    /** Заголовок запроса и ответа с id запроса. */
    public static final String HEADER = "X-Request-Id";

    /** Ключ MDC, он же имя поля в JSON-записи лога. */
    public static final String MDC_KEY = "request_id";

    /**
     * Атрибут запроса с тем же id. Нужен рядом с MDC: ответ об ошибке может формироваться
     * после выхода из фильтра, когда MDC уже очищен.
     */
    public static final String ATTRIBUTE = "request_id";

    /** Допустимый id клиента: без ограничений через заголовок в лог попали бы мусор или очень длинная строка. */
    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9._-]{8,64}");

    /**
     * Заголовок ставится до обработки запроса: после отправки тела добавить его уже нельзя.
     * MDC очищается в {@code finally}, потому что поток сервера переиспользуется для других запросов.
     */
    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = requestId(request.getHeader(HEADER));
        request.setAttribute(ATTRIBUTE, requestId);
        response.setHeader(HEADER, requestId);
        MDC.put(MDC_KEY, requestId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }

    /**
     * @param incoming заголовок {@value #HEADER} из запроса или {@code null}
     * @return id клиента, если его формат допустим, иначе новый UUID
     */
    private static String requestId(@Nullable String incoming) {
        if (incoming != null && VALID.matcher(incoming).matches()) {
            return incoming;
        }
        return UUID.randomUUID().toString();
    }
}
