package uz.job4j.socialmediaapi.posts.internal.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import uz.job4j.socialmediaapi.posts.internal.application.mapper.PostApplicationMapper;
import uz.job4j.socialmediaapi.posts.internal.application.model.PostCreateCommand;
import uz.job4j.socialmediaapi.posts.internal.application.model.PostResult;
import uz.job4j.socialmediaapi.posts.internal.application.port.PostRepository;
import uz.job4j.socialmediaapi.posts.internal.application.port.model.CreatePostRequest;
import uz.job4j.socialmediaapi.posts.internal.domain.model.PostStatus;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Публикация поста от имени текущего пользователя: id и время задаёт сценарий, статус — {@code PUBLISHED}.
 */
@Service
@RequiredArgsConstructor
public class PostCreate {

    /** Хранит посты. */
    private final PostRepository postRepository;

    /** Переводит ответ порта в результат. */
    private final PostApplicationMapper mapper;

    /** Источник текущего времени. */
    private final Clock clock;

    /**
     * @param command автор, заголовок и текст
     * @return опубликованный пост, как он сохранён
     */
    @Transactional
    public PostResult create(PostCreateCommand command) {
        Instant now = clock.instant();
        CreatePostRequest request = new CreatePostRequest(
                UUID.randomUUID(),
                command.actorId(),
                command.title(),
                command.content(),
                PostStatus.PUBLISHED,
                now,
                now
        );
        return mapper.toResult(postRepository.createPost(request));
    }
}
