package uz.job4j.socialmediaapi.friendships.internal.infrastructure.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.web.method.HandlerMethod;
import uz.job4j.socialmediaapi.friendships.internal.application.exception.FriendshipOfferAlreadyExistsException;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.request.CreateFriendshipOfferWebRequest;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("Обработчик ошибок заявок в друзья: повтор заявки, дубликат, заявка не найдена, заявка самому себе")
class FriendshipOfferExceptionHandlerTest {

    /** Handler under test. */
    private final FriendshipOfferExceptionHandler handler = new FriendshipOfferExceptionHandler();

    @Test
    @DisplayName("FriendshipOfferAlreadyPendingException даёт 200 с телом FRIENDSHIP_OFFER_ALREADY_PENDING")
    void whenOfferAlreadyPendingThenOkWithBody() throws NoSuchMethodException {
        expectProblem(handler.handleAlreadyPending(createMethod()),
                200, "Предложение дружбы уже отправлено", "FRIENDSHIP_OFFER_ALREADY_PENDING");
    }

    @Test
    @DisplayName("FriendshipOfferAlreadyExistsException (статус заявки не прочитан) "
            + "даёт 409 FRIENDSHIP_OFFER_ALREADY_EXISTS")
    void whenOfferAlreadyExistsThenConflict() throws NoSuchMethodException {
        var exception = new FriendshipOfferAlreadyExistsException(UUID.randomUUID(), UUID.randomUUID(), null);

        expectProblem(handler.handleAlreadyExists(exception, createMethod()),
                409, "Предложение дружбы для этой пары уже существует", "FRIENDSHIP_OFFER_ALREADY_EXISTS");
    }

    @Test
    @DisplayName("FriendshipOfferNotFoundException даёт 404 FRIENDSHIP_OFFER_NOT_FOUND")
    void whenOfferNotFoundThenNotFound() throws NoSuchMethodException {
        expectProblem(handler.handleNotFound(getMethod()),
                404, "Предложение дружбы не найдено", "FRIENDSHIP_OFFER_NOT_FOUND");
    }

    @Test
    @DisplayName("FriendshipOfferToSelfException даёт 409 FRIENDSHIP_OFFER_TO_SELF")
    void whenOfferToSelfThenConflict() throws NoSuchMethodException {
        expectProblem(handler.handleToSelf(createMethod()),
                409, "Нельзя предложить дружбу самому себе.", "FRIENDSHIP_OFFER_TO_SELF");
    }

    /**
     * @return метод контроллера, который создаёт заявку
     */
    private static HandlerMethod createMethod() throws NoSuchMethodException {
        return new HandlerMethod(mock(FriendshipOfferController.class),
                "createFriendshipOffer", CreateFriendshipOfferWebRequest.class);
    }

    /**
     * @return метод контроллера, который читает одну заявку
     */
    private static HandlerMethod getMethod() throws NoSuchMethodException {
        return new HandlerMethod(mock(FriendshipOfferController.class), "getFriendshipOffer", UUID.class);
    }

    private static void expectProblem(ProblemDetail problem, int status, String detail, String code) {
        assertThat(problem.getStatus()).isEqualTo(status);
        assertThat(problem.getDetail()).isEqualTo(detail);
        assertThat(problem.getProperties()).containsEntry("code", code);
    }
}
