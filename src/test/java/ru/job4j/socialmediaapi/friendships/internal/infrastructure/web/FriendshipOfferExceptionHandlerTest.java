package ru.job4j.socialmediaapi.friendships.internal.infrastructure.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import ru.job4j.socialmediaapi.friendships.internal.application.exception.FriendshipOfferAlreadyExistsException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Обработчик ошибок заявок в друзья: повтор заявки, дубликат, заявка не найдена, заявка самому себе")
class FriendshipOfferExceptionHandlerTest {

    /** Handler under test. */
    private final FriendshipOfferExceptionHandler handler = new FriendshipOfferExceptionHandler();

    @Test
    @DisplayName("FriendshipOfferAlreadyPendingException даёт 200 с телом FRIENDSHIP_OFFER_ALREADY_PENDING")
    void whenOfferAlreadyPendingThenOkWithBody() {
        expectProblem(handler.handleAlreadyPending(),
                200, "Предложение дружбы уже отправлено", "FRIENDSHIP_OFFER_ALREADY_PENDING");
    }

    @Test
    @DisplayName("FriendshipOfferAlreadyExistsException (статус заявки не прочитан) "
            + "даёт 409 FRIENDSHIP_OFFER_ALREADY_EXISTS")
    void whenOfferAlreadyExistsThenConflict() {
        var exception = new FriendshipOfferAlreadyExistsException(UUID.randomUUID(), UUID.randomUUID(), null);

        expectProblem(handler.handleAlreadyExists(exception),
                409, "Предложение дружбы для этой пары уже существует", "FRIENDSHIP_OFFER_ALREADY_EXISTS");
    }

    @Test
    @DisplayName("FriendshipRequestNotFoundException даёт 404 FRIENDSHIP_OFFER_NOT_FOUND")
    void whenOfferNotFoundThenNotFound() {
        expectProblem(handler.handleNotFound(), 404, "Предложение дружбы не найдено", "FRIENDSHIP_OFFER_NOT_FOUND");
    }

    @Test
    @DisplayName("FriendshipOfferToSelfException даёт 409 FRIENDSHIP_OFFER_TO_SELF")
    void whenOfferToSelfThenConflict() {
        expectProblem(handler.handleToSelf(), 409, "Нельзя предложить дружбу самому себе.", "FRIENDSHIP_OFFER_TO_SELF");
    }

    private static void expectProblem(ProblemDetail problem, int status, String detail, String code) {
        assertThat(problem.getStatus()).isEqualTo(status);
        assertThat(problem.getDetail()).isEqualTo(detail);
        assertThat(problem.getProperties()).containsEntry("code", code);
    }
}
