package ru.job4j.socialmediaapi;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import ru.job4j.socialmediaapi.posts.internal.application.port.FeedRepository;
import ru.job4j.socialmediaapi.posts.internal.application.port.PostRepository;
import ru.job4j.socialmediaapi.posts.internal.application.port.model.CreatePostRequest;
import ru.job4j.socialmediaapi.posts.internal.application.port.model.FeedPostResponse;
import ru.job4j.socialmediaapi.posts.internal.domain.model.PostStatus;
import ru.job4j.socialmediaapi.support.PostgreSqlIntegrationTest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end process of two modules: an accepted friendship ({@code friendships}) creates the back
 * subscription, so the recipient sees the posts of the sender in the feed ({@code posts}).
 * Lives in the root package because it uses both modules; posts are created and feeds are read
 * through the {@code posts} ports, so the test checks the friendship → subscriptions → feed chain only.
 * The same chain over REST (subscribe → post → feed) is {@code PostFeedScenarioTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Дружба и лента: после принятия заявки получатель видит посты отправителя")
class FriendshipFeedTest extends PostgreSqlIntegrationTest {

    /** Base URL of the friendship offer endpoints. */
    private static final String OFFERS = "/api/v1/friendship-offer";

    /** Fixed creation time of the posts. */
    private static final Instant POSTED_AT = Instant.parse("2026-10-16T10:15:00Z");

    /** MockMvc to call the API without a running server. */
    @Autowired
    private MockMvc mockMvc;

    /** Creates posts of the friends. */
    @Autowired
    private PostRepository postRepository;

    /** Reads the feeds of the friends. */
    @Autowired
    private FeedRepository feedRepository;

    @Test
    @DisplayName("До принятия ленты пусты; после accept Борис видит пост Алисы, у Алисы лента пуста")
    void whenOfferAcceptedThenRecipientSeesSenderPosts() throws Exception {
        var aliceId = UUID.randomUUID();
        var borisId = UUID.randomUUID();
        var alicePost = publish(aliceId, 0);
        publish(borisId, 1);
        var offerId = createOffer(aliceId, borisId);

        assertThat(feedIds(aliceId)).isEmpty();
        assertThat(feedIds(borisId)).isEmpty();

        mockMvc.perform(post(OFFERS + "/accept")
                        .header("X-User-Id", borisId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"offerId\":\"%s\"}".formatted(offerId)))
                .andExpect(status().isOk());

        assertThat(feedIds(aliceId)).isEmpty();
        assertThat(feedIds(borisId)).containsExactly(alicePost);
    }

    @Test
    @DisplayName("После reject ленты пусты: подписок между пользователями нет")
    void whenOfferRejectedThenFeedsEmpty() throws Exception {
        var aliceId = UUID.randomUUID();
        var borisId = UUID.randomUUID();
        publish(aliceId, 0);
        publish(borisId, 1);
        var offerId = createOffer(aliceId, borisId);

        mockMvc.perform(post(OFFERS + "/reject")
                        .header("X-User-Id", borisId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"offerId\":\"%s\"}".formatted(offerId)))
                .andExpect(status().isOk());

        assertThat(feedIds(aliceId)).isEmpty();
        assertThat(feedIds(borisId)).isEmpty();
    }

    private UUID createOffer(UUID fromUserId, UUID toUserId) throws Exception {
        var json = mockMvc.perform(post(OFFERS + "/create")
                        .header("X-User-Id", fromUserId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"toUserId\":\"%s\"}".formatted(toUserId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(json, "$.id"));
    }

    private UUID publish(UUID authorId, int minutes) {
        var createdAt = POSTED_AT.plusSeconds(60L * minutes);
        return postRepository.createPost(new CreatePostRequest(
                UUID.randomUUID(), authorId, "title", "content", PostStatus.PUBLISHED, createdAt, createdAt
        )).id();
    }

    private List<UUID> feedIds(UUID readerId) {
        return feedRepository.findFeed(readerId, FeedRepository.MAX_LIMIT).posts()
                .stream().map(FeedPostResponse::id).toList();
    }
}
