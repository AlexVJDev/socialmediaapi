package uz.job4j.socialmediaapi.friendships.internal.application.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendCursorResult;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendPageResult;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendResult;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.CreateFriendshipRequest;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.DeleteFriendshipRequest;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.FindFriendResponse;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.FriendCursor;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.FriendPageResponse;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendPair;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.Friendship;

import java.util.Optional;

import static org.mapstruct.MappingConstants.ComponentModel.SPRING;

/** Доменная дружба и пара → запросы порта {@code FriendshipsRepository}; страница друзей порта → результат. */
@Mapper(componentModel = SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface FriendshipApplicationMapper {

    CreateFriendshipRequest toRequest(Friendship friendship);

    DeleteFriendshipRequest toDeleteRequest(FriendPair pair);

    FriendResult toResult(FindFriendResponse response);

    FriendPageResult toResult(FriendPageResponse response);

    FriendCursorResult toCursorResult(FriendCursor cursor);

    /**
     * @param next курсор следующей страницы, пустой, если друзей больше нет
     * @return курсор или {@code null}, если друзей больше нет
     */
    default FriendCursorResult unwrapNext(Optional<FriendCursor> next) {
        return next.map(this::toCursorResult).orElse(null);
    }
}
