# Проверка API подписок `/api/v1/subscribes`

Справка по эндпоинтам `SubscriptionController` и сценарий их ручной проверки на запущенном приложении.
Источник правды — контракт `docs/api/openapi.yaml` (пути `docs/api/paths/subscribes.yaml`, `subscribe-delete.yaml`,
`followers-get.yaml`; схема `subscription.yaml`); ответы на ошибки — `SubscriptionExceptionHandler`
и общий `GlobalExceptionHandler`.

У каждого эндпоинта одинаковые разделы:

- **Запрос** — метод, путь, параметры, тело;
- **Ответ** — успешный статус и пример тела;
- **Ошибки** — статусы и коды ошибок;
- **Проверка** — команды `curl` и ожидаемый результат каждой.

Команды выполняются сверху вниз в одном терминале: переменные создаются в предыдущих разделах.
Они рассчитаны на `zsh`/`bash` (macOS, Linux, Git Bash), нужны `curl`, `jq` и `uuidgen`.

Тело любой ошибки — Problem Details `{"title", "status", "detail", "instance", "code"}`,
`Content-Type: application/problem+json` (схема `docs/api/schemas/api-error-response.yaml`, коды —
`api-error-code.yaml`). `instance` — путь запроса. Если тело нарушает ограничения полей, к `VALIDATION_ERROR`
добавляется `violations: [{"field", "message"}]`:

| `code` | Статус | `detail` |
| --- | --- | --- |
| `VALIDATION_ERROR` | `400` | Некорректное тело или параметры запроса |
| `UNAUTHORIZED` | `401` | Пользователь не определён |

Нечитаемое тело (не JSON) у подписок — `VALIDATION_ERROR` без `violations`: `MALFORMED_JSON` возвращают
только эндпоинты заявок в друзья. Неизвестный пользователь — не ошибка: таблицы пользователей нет, списки пустые.

Пример:

```json
{"detail":"Некорректное тело или параметры запроса","instance":"/api/v1/subscribes","status":400,
 "title":"Bad Request","code":"VALIDATION_ERROR","violations":[{"field":"userId","message":"Поле обязательно"}]}
```

| Эндпоинт | Назначение |
| --- | --- |
| [`POST /api/v1/subscribes`](#1-post-apiv1subscribes) | Подписать текущего пользователя |
| [`GET /api/v1/subscribes`](#2-get-apiv1subscribes) | На кого подписан пользователь |
| [`GET /api/v1/subscribes/followers`](#3-get-apiv1subscribesfollowers) | Кто подписан на пользователя |
| [`DELETE /api/v1/subscribes/{userId}`](#4-delete-apiv1subscribesuserid) | Отписать текущего пользователя |

## Подготовка

БД поднимается на `localhost:5435`, приложение — на `http://localhost:8080` (в отдельном терминале).

```shell
docker compose up -d postgres
./mvnw spring-boot:run
```

Пользователи каждый раз новые, поэтому сценарий можно повторять, не очищая БД.

```shell
API=http://localhost:8080/api/v1/subscribes
JSON='Content-Type: application/json'
ALICE=$(uuidgen | tr 'A-Z' 'a-z')
BOB=$(uuidgen | tr 'A-Z' 'a-z')
CAROL=$(uuidgen | tr 'A-Z' 'a-z')
echo "alice=$ALICE bob=$BOB carol=$CAROL"
```

---

## 1. `POST /api/v1/subscribes`

Подписывает текущего пользователя (`X-User-Id`) на `userId` из тела. Повторная подписка не ошибка.

### Запрос

| Параметр | Где | Тип | Обязательный | Описание |
| --- | --- | --- | --- | --- |
| `X-User-Id` | header | `string (uuid)` | Да | Подписчик |
| `userId` | body | `string (uuid)` | Да | На кого подписаться |

### Ответ

`201 Created` — подписка создана; `200 OK` — уже подписан, возвращается существующая подписка.
`id` — идентификатор подписки, `userId` — на кого подписан.

```json
{"id": "dae828c4-dd86-45c8-8d81-beb28127a891", "userId": "<bob>"}
```

### Ошибки

| Статус | `code` | Когда |
| --- | --- | --- |
| `400` | `VALIDATION_ERROR` | Нет `userId` или он `null` (с `violations`); `userId` не UUID, тело не JSON, подписка на самого себя (без `violations`) |
| `401` | `UNAUTHORIZED` | Нет `X-User-Id` или не UUID (при корректном теле) |

### Проверка

**1.1. Alice подписывается на Bob, затем на Carol** → оба `201`. Повтор подписки на Bob → `200`, тот же `id`.

```shell
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$API" -H "$JSON" -H "X-User-Id: $ALICE" -d "{\"userId\":\"$BOB\"}"
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$API" -H "$JSON" -H "X-User-Id: $ALICE" -d "{\"userId\":\"$CAROL\"}"
curl -i -X POST "$API" -H "$JSON" -H "X-User-Id: $ALICE" -d "{\"userId\":\"$BOB\"}" -w '\n'
```

**1.2. Нет `userId`** → `400 VALIDATION_ERROR`, `violations`: `userId`, «Поле обязательно».

```shell
curl -s -X POST "$API" -H "$JSON" -H "X-User-Id: $ALICE" -d '{}' | jq
```

**1.3. Некорректные тела** → все `400 VALIDATION_ERROR` без `violations`. По порядку: `userId` не UUID,
подписка на самого себя, тело не JSON.

```shell
curl -i -X POST "$API" -H "$JSON" -H "X-User-Id: $ALICE" -d '{"userId":"1"}' -w '\n'
curl -i -X POST "$API" -H "$JSON" -H "X-User-Id: $ALICE" -d "{\"userId\":\"$ALICE\"}" -w '\n'
curl -i -X POST "$API" -H "$JSON" -H "X-User-Id: $ALICE" -d '{oops' -w '\n'
```

**1.4. Без `X-User-Id`** → `401 UNAUTHORIZED`.

```shell
curl -i -X POST "$API" -H "$JSON" -d "{\"userId\":\"$BOB\"}" -w '\n'
```

---

## 2. `GET /api/v1/subscribes`

Пользователи, на которых подписан `userId`; новые подписки первыми (`created_at DESC, id DESC`).
Полное описание — `docs/api/subscribes-list.md`.

### Запрос

| Параметр | Где | Тип | Обязательный | Описание |
| --- | --- | --- | --- | --- |
| `userId` | query | `string (uuid)` | Да | Чьи подписки читать |

### Ответ

`200 OK`, массив; пустой массив, если подписок нет. `id` — идентификатор подписки, `userId` — на кого подписан.

```json
[
  {"id": "dae828c4-dd86-45c8-8d81-beb28127a891", "userId": "<carol>"},
  {"id": "fb0cf96c-a455-43b9-8eff-7d6bb448c2e9", "userId": "<bob>"}
]
```

### Ошибки

| Статус | `code` | Когда |
| --- | --- | --- |
| `400` | `VALIDATION_ERROR` | `userId` отсутствует или не UUID |

### Проверка

**2.1. Подписки Alice** → `200`, два элемента: сначала Carol (подписка новее), потом Bob.

```shell
curl -s "$API?userId=$ALICE" | jq -r '.[].userId'   # $CAROL, затем $BOB
```

**2.2. Подписки Bob** → `200`, `[]`.

```shell
curl -i "$API?userId=$BOB" -w '\n'
```

**2.3. Некорректный `userId`** → все `400 VALIDATION_ERROR`. По порядку: не UUID, без `userId`, пустое
значение, имя в другом регистре (`userid` — это другой параметр, `userId` отсутствует).

```shell
curl -i "$API?userId=1" -w '\n'
curl -i "$API" -w '\n'
curl -i "$API?userId=" -w '\n'
curl -i "$API?userid=$ALICE" -w '\n'
```

---

## 3. `GET /api/v1/subscribes/followers`

Пользователи, подписанные на `userId`; новые подписки первыми (`created_at DESC, id DESC`).
Полное описание — `docs/api/followers-list.md`.

### Запрос

| Параметр | Где | Тип | Обязательный | Описание |
| --- | --- | --- | --- | --- |
| `userId` | query | `string (uuid)` | Да | Чьих подписчиков читать |

### Ответ

`200 OK`, массив; пустой массив, если подписчиков нет. `id` — идентификатор подписки, `userId` — подписчик.

```json
[
  {"id": "fb0cf96c-a455-43b9-8eff-7d6bb448c2e9", "userId": "<alice>"}
]
```

### Ошибки

| Статус | `code` | Когда |
| --- | --- | --- |
| `400` | `VALIDATION_ERROR` | `userId` отсутствует или не UUID |

### Проверка

**3.1. Подписчики Bob** → `200`, один элемент: Alice; `id` совпадает с `id` подписки на Bob из 1.1.

```shell
curl -s "$API/followers?userId=$BOB" | jq
```

**3.2. Подписчики Alice** → `200`, `[]`.

```shell
curl -i "$API/followers?userId=$ALICE" -w '\n'
```

**3.3. Некорректный `userId`** → оба `400 VALIDATION_ERROR`: не UUID, без `userId`.

```shell
curl -i "$API/followers?userId=1" -w '\n'
curl -i "$API/followers" -w '\n'
```

---

## 4. `DELETE /api/v1/subscribes/{userId}`

Отписывает текущего пользователя (`X-User-Id`) от `userId`. Идемпотентно: если подписки нет, ответ тот же.

### Запрос

| Параметр | Где | Тип | Обязательный | Описание |
| --- | --- | --- | --- | --- |
| `X-User-Id` | header | `string (uuid)` | Да | Подписчик |
| `userId` | path | `string (uuid)` | Да | От кого отписаться |

### Ответ

`204 No Content`, тела нет.

### Ошибки

| Статус | `code` | Когда |
| --- | --- | --- |
| `400` | `VALIDATION_ERROR` | `userId` не UUID |
| `401` | `UNAUTHORIZED` | Нет `X-User-Id` или не UUID |

### Проверка

**4.1. Alice отписывается от Bob** → `204`; повтор → тоже `204`. После этого у Alice одна подписка — Carol,
у Bob подписчиков нет.

```shell
curl -i -X DELETE "$API/$BOB" -H "X-User-Id: $ALICE" -w '\n'
curl -i -X DELETE "$API/$BOB" -H "X-User-Id: $ALICE" -w '\n'
curl -s "$API?userId=$ALICE" | jq -r '.[].userId'   # только $CAROL
curl -s "$API/followers?userId=$BOB" | jq -c        # []
```

**4.2. Ошибки** → `400 VALIDATION_ERROR` (`userId` не UUID), `401 UNAUTHORIZED` (без `X-User-Id`).

```shell
curl -i -X DELETE "$API/1" -H "X-User-Id: $ALICE" -w '\n'
curl -i -X DELETE "$API/$CAROL" -w '\n'
```

---

## 5. Проверка данных в БД

Значения `<alice>` и др. — из `echo` в разделе «Подготовка».

```shell
docker compose exec postgres psql -U postgres -d social_media
```

```sql
-- подписки Alice: после раздела 4 только на Carol (отписка удаляет строку)
SELECT id, follower_id, followed_id, created_at
FROM subscriptions
WHERE follower_id = '<alice>'
ORDER BY created_at DESC, id DESC;
```
