package uz.job4j.socialmediaapi.friendships.internal.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import uz.job4j.socialmediaapi.friendships.internal.application.exception.IncompleteFriendCursorException;
import uz.job4j.socialmediaapi.friendships.internal.application.mapper.FriendshipApplicationMapper;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendPageResult;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendsGetCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.port.FriendshipsRepository;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.FriendCursor;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.FriendPageResponse;
import uz.job4j.socialmediaapi.friendships.internal.application.service.ProcessLog;

/**
 * Чтение страницы друзей пользователя: активные дружбы, где пользователь — любая сторона,
 * сначала новые ({@code created_at DESC, id DESC} дружбы). Страницы читаются по курсору,
 * как лента: без {@code OFFSET}, каждая страница стоит одинаково на любой глубине.
 * Список публичный: читатель не проверяется. Каждая прочитанная страница пишется в журнал ({@link ProcessLog}).
 */
@Service
@RequiredArgsConstructor
public class FriendsGet {

    /** Максимальный размер страницы. */
    public static final int MAX_LIMIT = FriendshipsRepository.MAX_LIMIT;

    /** Хранилище дружб. */
    private final FriendshipsRepository friendshipsRepository;

    /** Преобразует страницу порта в результат. */
    private final FriendshipApplicationMapper mapper;

    /** Пишет событие о прочитанной странице. */
    private final ProcessLog processLog;

    /**
     * @param command пользователь, курсор предыдущей страницы (для первой — нет) и размер страницы
     * @return страница; её {@code next} — {@code null}, если друзей больше нет
     * @throws IncompleteFriendCursorException задана только одна из частей {@code afterCreatedAt}, {@code afterId}
     * @throws IllegalArgumentException        {@code limit} меньше 1 или больше {@link #MAX_LIMIT}
     */
    @Transactional(readOnly = true)
    public FriendPageResult get(FriendsGetCommand command) {
        if ((command.afterCreatedAt() == null) != (command.afterId() == null)) {
            throw new IncompleteFriendCursorException();
        }
        FriendPageResult page = mapper.toResult(findPage(command));
        processLog.friendsListed(command.userId(), command.limit(), command.afterId(), page.friends().size());
        return page;
    }

    private FriendPageResponse findPage(FriendsGetCommand command) {
        if (command.afterId() == null) {
            return friendshipsRepository.findFriendsPage(command.userId(), command.limit());
        }
        FriendCursor after = new FriendCursor(command.afterCreatedAt(), command.afterId());
        return friendshipsRepository.findFriendsPageAfter(command.userId(), after, command.limit());
    }
}
