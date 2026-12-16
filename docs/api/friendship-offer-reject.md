# Отклонение предложения дружбы

Метод отклоняет предложение дружбы в состоянии `PENDING`: статус `REJECTED`. Дружба не создаётся,
подписка отправителя на получателя сохраняется.

## HTTP-запрос

```http
POST /api/v1/friendship-offer/reject
X-User-Id: 0b6f3c9e-6a1d-4c2e-9f5a-2d7b8e1c4a01
Content-Type: application/json
```

## Заголовки

| Заголовок | Обязательный | Описание |
| --- | --- | --- |
| `X-User-Id` | Да | Идентификатор текущего пользователя (UUID): получатель предложения, который его отклоняет. |

## Тело запроса

```json
{
  "offerId": "0f000000-0000-4000-8000-000000000001"
}
```

| Поле | Тип | Обязательное | Описание |
| --- | --- | --- | --- |
| `offerId` | `string (uuid)` | Да | Идентификатор предложения дружбы (`id` из ответа на создание). |

## Успешный ответ

`204 No Content`, тела нет.

## Правила обработки

- Отклонить можно только существующее предложение в состоянии `PENDING`.
- Решение может принять только получатель (`X-User-Id` = `toUserId`), иначе `403 ACCESS_DENIED`.
- Статус меняется одним условным `UPDATE` (заявка в `PENDING` и действует получатель). Из одновременных решений
  по одной заявке (`accept` и `reject`, два `accept`) успешно ровно одно, второе получает `409`.
- Принятое предложение отклонить нельзя (`409 FRIENDSHIP_OFFER_ALREADY_ACCEPTED`).

## Повторный запрос

Пока повтор не идемпотентен: повтор того же решения возвращает `409` с кодом текущего статуса заявки и данные не меняет.

## Возможные ошибки

Тело ошибки — Problem Details (`application/problem+json`): `title`, `status`, `detail`, `instance`, `code`;
для `VALIDATION_ERROR` по полям тела — `violations`.

| HTTP-статус | `code` | Ситуация |
| --- | --- | --- |
| `400 Bad Request` | `VALIDATION_ERROR` | Отсутствует `offerId` или он не является UUID. |
| `400 Bad Request` | `MALFORMED_JSON` | Тело запроса не JSON или отсутствует. |
| `401 Unauthorized` | `UNAUTHORIZED` | Заголовок `X-User-Id` отсутствует или не UUID. |
| `403 Forbidden` | `ACCESS_DENIED` | `X-User-Id` не является получателем предложения. |
| `404 Not Found` | `FRIENDSHIP_OFFER_NOT_FOUND` | Предложения с таким `offerId` нет. |
| `409 Conflict` | `FRIENDSHIP_OFFER_ALREADY_ACCEPTED` | Предложение уже принято. |
| `409 Conflict` | `FRIENDSHIP_OFFER_ALREADY_REJECTED` | Предложение уже отклонено. |
| `500 Internal Server Error` | `INTERNAL_ERROR` | Непредвиденная ошибка сервера. |
