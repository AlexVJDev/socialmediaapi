package uz.job4j.socialmediaapi.shared.web;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import uz.job4j.socialmediaapi.shared.logging.RequestIdFilter;

/**
 * Добавляет id запроса во все тела {@link ProblemDetail}: клиент называет поддержке {@code requestId},
 * и по нему находятся записи лога. Поэтому обработчики исключений модулей сами id не передают.
 * <p>
 * Id берётся из атрибута запроса ({@link RequestIdFilter#ATTRIBUTE}), то есть совпадает с заголовком ответа
 * {@link RequestIdFilter#HEADER}. Остальные ответы не меняются.
 */
@NullMarked
@ControllerAdvice
public class RequestIdProblemAdvice implements ResponseBodyAdvice<Object> {

    /** Имя свойства с id запроса ({@code docs/api/schemas/api-error-response.yaml}). */
    private static final String REQUEST_ID = "requestId";

    /**
     * Объявленный тип метода не всегда говорит о теле ({@code ResponseEntity<Object>}),
     * поэтому тело проверяется в {@link #beforeBodyWrite}.
     */
    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public @Nullable Object beforeBodyWrite(
            @Nullable Object body, MethodParameter returnType, MediaType selectedContentType,
            Class<? extends HttpMessageConverter<?>> selectedConverterType,
            ServerHttpRequest request, ServerHttpResponse response) {
        if (body instanceof ProblemDetail problem && request instanceof ServletServerHttpRequest servletRequest) {
            Object requestId = servletRequest.getServletRequest().getAttribute(RequestIdFilter.ATTRIBUTE);
            if (requestId != null) {
                problem.setProperty(REQUEST_ID, requestId);
            }
        }
        return body;
    }
}
