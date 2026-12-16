package uz.job4j.socialmediaapi.friendships.internal.application.usecase;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uz.job4j.socialmediaapi.friendships.internal.application.mapper.FriendshipApplicationMapper;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendRemoveCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.port.FriendshipsRepository;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.DeleteFriendshipRequest;
import uz.job4j.socialmediaapi.subscriptions.api.Subscriptions;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Сценарий удаления из друзей: ветка «4. Удаление из друзей» friendship_transitions.puml")
class FriendRemoveTest {

    /** Меньший UUID пары в порядке PostgreSQL. */
    private static final UUID FIRST = UUID.fromString("00000000-0000-4000-8000-000000000001");

    /** Больший UUID пары в порядке PostgreSQL. */
    private static final UUID SECOND = UUID.fromString("00000000-0000-4000-8000-000000000002");

    /** Подменённое хранилище дружб. */
    @Mock
    private FriendshipsRepository friendshipsRepository;

    /** Подменённые подписки. */
    @Mock
    private Subscriptions subscriptions;

    /** Проверяемый сценарий. */
    private FriendRemove useCase;

    @BeforeEach
    void setUp() {
        useCase = new FriendRemove(friendshipsRepository, subscriptions,
                Mappers.getMapper(FriendshipApplicationMapper.class));
    }

    @Test
    @DisplayName("Дружба была: удаляется каноническая пара и подписка инициатора на друга")
    void whenFriendshipDeletedThenOwnSubscriptionDeleted() {
        when(friendshipsRepository.deleteFriendship(any())).thenReturn(true);

        useCase.remove(new FriendRemoveCommand(SECOND, FIRST));

        verify(friendshipsRepository).deleteFriendship(new DeleteFriendshipRequest(FIRST, SECOND));
        verify(subscriptions).unsubscribe(SECOND, FIRST);
    }

    @Test
    @DisplayName("Дружбы нет: успех, подписки не трогаются")
    void whenNoFriendshipThenSubscriptionsUntouched() {
        when(friendshipsRepository.deleteFriendship(any())).thenReturn(false);

        useCase.remove(new FriendRemoveCommand(FIRST, SECOND));

        verify(friendshipsRepository).deleteFriendship(new DeleteFriendshipRequest(FIRST, SECOND));
        verifyNoInteractions(subscriptions);
    }
}
