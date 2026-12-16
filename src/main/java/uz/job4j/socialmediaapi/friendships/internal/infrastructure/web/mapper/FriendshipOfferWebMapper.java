package uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.ValueMapping;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferAcceptCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferCreateCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferCreateResult;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferPageResult;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferResult;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferGetCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOfferRejectCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.model.FriendshipOffersGetCommand;
import uz.job4j.socialmediaapi.friendships.internal.application.port.model.FriendshipOfferDirection;
import uz.job4j.socialmediaapi.friendships.internal.domain.model.FriendshipOfferStatus;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.request.CreateFriendshipOfferWebRequest;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.request.DecideFriendshipOfferWebRequest;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.request.FriendshipOfferDirectionWebRequest;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.request.FriendshipOfferStatusWebRequest;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.response.CreateFriendshipOfferWebResponse;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.response.FriendshipOfferPageWebResponse;
import uz.job4j.socialmediaapi.friendships.internal.infrastructure.web.response.FriendshipOfferWebResponse;

import java.time.Instant;
import java.util.UUID;

import static org.mapstruct.MappingConstants.ComponentModel.SPRING;

/**
 * Преобразования между web DTO {@code FriendshipOfferController} и сценариями.
 * <p>
 * Методы {@code to*Response} играют роль Presenter: знают форму внешнего ответа
 * и избавляют контроллер от деталей его сборки (маппинг enum, переименование полей,
 * заполнение DTO). Маппер не содержит бизнес-правил и не вызывает репозитории.
 * Методы {@code to*Command} работают в обратную сторону: web-запрос → команда сценария.
 * Отправитель заявки и читатель страницы приходят отдельным аргументом
 * из {@code CurrentUserProvider}, а не из тела запроса.
 * <p>
 * Web DTO генерируются по OpenAPI-контракту ({@code openapi-generator-maven-plugin}).
 * {@code status} маппится по имени: доменный {@code FriendshipOfferStatus} → {@code StatusEnum} ответа.
 * Ответ create допускает только статус {@code PENDING}; любой другой — ошибка в коде, и вместо
 * ответа, нарушающего контракт, выбрасывается {@link IllegalArgumentException}.
 * Query- и path-параметры GET-эндпоинтов приходят отдельными аргументами сгенерированного интерфейса.
 */
@Mapper(componentModel = SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface FriendshipOfferWebMapper {

    /**
     * @param fromUserId отправитель — текущий пользователь из {@code CurrentUserProvider}
     * @param request    тело запроса с получателем
     * @return команда сценария
     */
    @Mapping(target = "fromUserId", source = "fromUserId")
    @Mapping(target = "toUserId", source = "request.toUserId")
    FriendshipOfferCreateCommand toCommand(UUID fromUserId, CreateFriendshipOfferWebRequest request);

    CreateFriendshipOfferWebResponse toResponse(FriendshipOfferCreateResult result);

    @Mapping(target = "offerId", source = "offerId")
    FriendshipOfferGetCommand toGetCommand(UUID offerId);

    /**
     * @param actorId текущий пользователь из {@code CurrentUserProvider}: принимает заявку
     * @param request заявка
     * @return команда сценария принятия
     */
    @Mapping(target = "offerId", source = "request.offerId")
    @Mapping(target = "actorId", source = "actorId")
    FriendshipOfferAcceptCommand toAcceptCommand(UUID actorId, DecideFriendshipOfferWebRequest request);

    /**
     * @param actorId текущий пользователь из {@code CurrentUserProvider}: отклоняет заявку
     * @param request заявка
     * @return команда сценария отклонения
     */
    @Mapping(target = "offerId", source = "request.offerId")
    @Mapping(target = "actorId", source = "actorId")
    FriendshipOfferRejectCommand toRejectCommand(UUID actorId, DecideFriendshipOfferWebRequest request);

    /**
     * @param userId         текущий пользователь из {@code CurrentUserProvider}
     * @param direction      направление заявок; обязательно по контракту, поэтому не {@code null}
     * @param status         статус заявок; значение по умолчанию из контракта ({@code PENDING}) подставляет Spring
     * @param limit          размер страницы; значение по умолчанию (20) подставляет Spring, поэтому не {@code null}
     * @param afterCreatedAt {@code next.createdAt} предыдущей страницы, {@code null} для первой страницы
     * @param afterId        {@code next.id} предыдущей страницы, {@code null} для первой страницы
     * @return команда сценария
     */
    FriendshipOffersGetCommand toGetPageCommand(
            UUID userId,
            FriendshipOfferDirectionWebRequest direction,
            FriendshipOfferStatusWebRequest status,
            Integer limit,
            Instant afterCreatedAt,
            UUID afterId
    );

    /**
     * @param direction направление из query-параметра
     * @return то же направление порта, по имени
     */
    FriendshipOfferDirection toDirection(FriendshipOfferDirectionWebRequest direction);

    /**
     * @param status статус из query-параметра
     * @return тот же доменный статус, по имени
     */
    FriendshipOfferStatus toStatus(FriendshipOfferStatusWebRequest status);

    FriendshipOfferWebResponse toResponse(FriendshipOfferResult result);

    FriendshipOfferPageWebResponse toResponse(FriendshipOfferPageResult result);

    /**
     * @param status статус созданной заявки
     * @return {@code PENDING}; на любой другой статус — {@link IllegalArgumentException}
     */
    @ValueMapping(source = "PENDING", target = "PENDING")
    @ValueMapping(source = MappingConstants.ANY_REMAINING, target = MappingConstants.THROW_EXCEPTION)
    CreateFriendshipOfferWebResponse.StatusEnum toCreateStatus(FriendshipOfferStatus status);
}
