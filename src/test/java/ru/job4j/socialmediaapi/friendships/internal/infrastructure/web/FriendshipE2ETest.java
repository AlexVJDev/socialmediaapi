package ru.job4j.socialmediaapi.friendships.internal.infrastructure.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import ru.job4j.socialmediaapi.E2ETest;
import ru.job4j.socialmediaapi.friendships.internal.infrastructure.web.response.FriendPageWebResponse;
import ru.job4j.socialmediaapi.shared.web.ApiErrorCode;
import ru.job4j.socialmediaapi.shared.web.ApiErrorResponse;
import ru.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * E2E-тесты {@code GET /api/v1/friendships}: настоящие HTTP-запросы к запущенному приложению с PostgreSQL
 * в Testcontainers. Каждый тест использует новых случайных пользователей.
 */
@E2ETest
@DisplayName("E2E: список друзей GET /api/v1/friendships")
class FriendshipE2ETest extends PostgreSqlIntegrationTest {

    /** URL страницы друзей. */
    private static final String FRIENDS = "/api/v1/friendships";

    /** HTTP-клиент, привязанный к случайному порту запущенного приложения. */
    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    @DisplayName("Нет друзей (или неизвестный пользователь): 200, пустая страница и next = null")
    void whenNoFriendsThenEmptyPage() {
        assertThat(getPage(UUID.randomUUID())).isEqualTo(new FriendPageWebResponse(List.of(), null));
    }

    @Test
    @DisplayName("userId не UUID: 400 VALIDATION_ERROR")
    void whenUserIdNotUuidThenBadRequest() {
        var response = restTemplate.getForEntity(FRIENDS + "?userId=abc", ApiErrorResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(response.getBody()).usingRecursiveComparison().ignoringFields("title", "instance")
                .isEqualTo(new ApiErrorResponse(400, "Некорректное тело или параметры запроса",
                        ApiErrorCode.VALIDATION_ERROR));
    }

    private FriendPageWebResponse getPage(UUID userId) {
        var response = restTemplate.getForEntity(FRIENDS + "?userId={userId}", FriendPageWebResponse.class, userId);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assert response.getBody() != null;
        return response.getBody();
    }
}
