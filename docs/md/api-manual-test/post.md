# Проверка API постов `/api/v1/posts`

Справка по эндпоинтам `PostController` и сценарий их ручной проверки на запущенном приложении.
Источник правды — контракт `docs/api/openapi.yaml` (пути `docs/api/paths/post-create.yaml`, `post-by-id.yaml`,
`posts-by-user.yaml`; схемы `post.yaml`, `post-request.yaml`, `post-page.yaml`); ответы на ошибки —
`PostExceptionHandler` и общий `GlobalExceptionHandler`. Лента (`FeedController`) — в `feed.md`.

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
добавляется `violations: [{"field", "message"}]`, упорядоченный по `field`, затем по `message`:

| `code` | Статус | `detail` |
| --- | --- | --- |
| `VALIDATION_ERROR` | `400` | Некорректное тело или параметры запроса |
| `UNAUTHORIZED` | `401` | Пользователь не определён |
| `POST_NOT_FOUND` | `404` | Пост не найден |

Сообщения `violations` зависят только от типа ограничения: «Поле обязательно» (нет поля или `null`),
«Недопустимая длина» (вне `minLength`..`maxLength`), «Недопустимый формат» (строка только из пробелов).
Нечитаемое тело (не JSON) у постов — `VALIDATION_ERROR` без `violations`: `MALFORMED_JSON` возвращают
только эндпоинты заявок в друзья.

Пример:

```json
{"detail":"Некорректное тело или параметры запроса","instance":"/api/v1/posts","status":400,
 "title":"Bad Request","code":"VALIDATION_ERROR",
 "violations":[{"field":"title","message":"Недопустимая длина"},{"field":"title","message":"Недопустимый формат"}]}
```

Тело запроса создания и изменения (`post-request.yaml`):

| Поле | Тип | Обязательное | Ограничения |
| --- | --- | --- | --- |
| `title` | `string` | Да | 1..255 символов, не только пробелы |
| `content` | `string` | Да | 1..10000 символов, не только пробелы |

| Эндпоинт | Назначение |
| --- | --- |
| [`POST /api/v1/posts`](#1-post-apiv1posts) | Опубликовать пост текущего пользователя |
| [`GET /api/v1/posts/{postId}`](#2-get-apiv1postspostid) | Опубликованный пост по id |
| [`PUT /api/v1/posts/{postId}`](#3-put-apiv1postspostid) | Изменить свой пост |
| [`DELETE /api/v1/posts/{postId}`](#4-delete-apiv1postspostid) | Удалить свой пост |
| [`GET /api/v1/users/{userId}/posts`](#5-get-apiv1usersuseridposts) | Страница постов автора |

## Подготовка

БД поднимается на `localhost:5435`, приложение — на `http://localhost:8080` (в отдельном терминале).

```shell
docker compose up -d postgres
./mvnw spring-boot:run
```

Пользователи каждый раз новые, поэтому сценарий можно повторять, не очищая БД.

```shell
BASE=http://localhost:8080/api/v1
API=$BASE/posts
JSON='Content-Type: application/json'
ALICE=$(uuidgen | tr 'A-Z' 'a-z')
BOB=$(uuidgen | tr 'A-Z' 'a-z')
echo "alice=$ALICE bob=$BOB"
```

---

## 1. `POST /api/v1/posts`

Публикует пост от имени текущего пользователя (`X-User-Id`).

### Запрос

| Параметр | Где | Тип | Обязательный | Описание |
| --- | --- | --- | --- | --- |
| `X-User-Id` | header | `string (uuid)` | Да | Автор поста |
| тело | body | `post-request` | Да | `title`, `content` |

### Ответ

`201 Created`, заголовок `Location: /api/v1/posts/{postId}`, тело — опубликованный пост.

```json
{
  "id": "7d1f3c2a-5b6e-4f80-9a1b-2c3d4e5f6a7b",
  "authorId": "<alice>",
  "title": "Первый пост",
  "content": "Содержимое публикации",
  "status": "PUBLISHED",
  "createdAt": "2026-12-15T10:00:00Z",
  "updatedAt": "2026-12-15T10:00:00Z"
}
```

### Ошибки

| Статус | `code` | Когда |
| --- | --- | --- |
| `400` | `VALIDATION_ERROR` | Нет `title`/`content`, длина вне допустимой, только пробелы (с `violations`); тело не JSON (без `violations`) |
| `401` | `UNAUTHORIZED` | Нет `X-User-Id` или не UUID (при корректном теле) |

### Проверка

**1.1. Публикация** → `201`, `Location` с id поста, `status` = `PUBLISHED`, `authorId` = Alice.

```shell
curl -i -X POST "$API" -H "$JSON" -H "X-User-Id: $ALICE" \
  -d '{"title":"Первый пост","content":"Текст поста"}' -w '\n'
POST=$(curl -s -X POST "$API" -H "$JSON" -H "X-User-Id: $ALICE" \
  -d '{"title":"Второй пост","content":"Ещё текст"}' | jq -r '.id')
echo "post=$POST"
```

**1.2. Нарушены ограничения полей** → `400 VALIDATION_ERROR` с `violations`. По порядку:
- пустой объект → `content` и `title`, оба «Поле обязательно»;
- `title` пустая строка → два нарушения `title`: «Недопустимая длина», «Недопустимый формат»;
- `title` из пробелов → `title`, «Недопустимый формат».

```shell
curl -s -X POST "$API" -H "$JSON" -H "X-User-Id: $ALICE" -d '{}' | jq
curl -s -X POST "$API" -H "$JSON" -H "X-User-Id: $ALICE" -d '{"title":"","content":"Текст"}' | jq
curl -s -X POST "$API" -H "$JSON" -H "X-User-Id: $ALICE" -d '{"title":"   ","content":"Текст"}' | jq
```

**1.3. Тело не JSON** → `400 VALIDATION_ERROR` без `violations`.

```shell
curl -i -X POST "$API" -H "$JSON" -H "X-User-Id: $ALICE" -d '{oops' -w '\n'
```

**1.4. Без `X-User-Id`** → `401 UNAUTHORIZED`, пост не создаётся.

```shell
curl -i -X POST "$API" -H "$JSON" -d '{"title":"Без автора","content":"Текст"}' -w '\n'
```

---

## 2. `GET /api/v1/posts/{postId}`

Опубликованный пост. Удалённый пост читается как отсутствующий — для автора тоже. Заголовок `X-User-Id` не нужен.

### Запрос

| Параметр | Где | Тип | Обязательный | Описание |
| --- | --- | --- | --- | --- |
| `postId` | path | `string (uuid)` | Да | Id поста |

### Ответ

`200 OK`, тело — пост (как в 1).

### Ошибки

| Статус | `code` | Когда |
| --- | --- | --- |
| `400` | `VALIDATION_ERROR` | `postId` не UUID или пуст (пробел) |
| `404` | `POST_NOT_FOUND` | Поста нет или он удалён |

### Проверка

**2.1. Опубликованный пост** → `200`, `title` = «Второй пост».

```shell
curl -s "$API/$POST" | jq
```

**2.2. Несуществующий пост** → `404 POST_NOT_FOUND`, `instance` — путь запроса.

```shell
curl -i "$API/$(uuidgen | tr 'A-Z' 'a-z')" -w '\n'
```

**2.3. Некорректный `postId`** → оба `400 VALIDATION_ERROR`: не UUID, пробел.

```shell
curl -i "$API/42" -w '\n'
curl -i "$API/%20" -w '\n'
```

---

## 3. `PUT /api/v1/posts/{postId}`

Меняет заголовок и текст своего поста. Чужой или удалённый пост — `404`: существование не раскрывается.

### Запрос

| Параметр | Где | Тип | Обязательный | Описание |
| --- | --- | --- | --- | --- |
| `X-User-Id` | header | `string (uuid)` | Да | Автор поста |
| `postId` | path | `string (uuid)` | Да | Id поста |
| тело | body | `post-request` | Да | `title`, `content` |

### Ответ

`200 OK`, тело — изменённый пост; `updatedAt` новее `createdAt`.

### Ошибки

| Статус | `code` | Когда |
| --- | --- | --- |
| `400` | `VALIDATION_ERROR` | `postId` не UUID; нарушены ограничения полей (с `violations`); тело не JSON |
| `401` | `UNAUTHORIZED` | Нет `X-User-Id` или не UUID |
| `404` | `POST_NOT_FOUND` | Поста нет, он удалён или принадлежит другому пользователю |

### Проверка

**3.1. Автор меняет пост** → `200`, новые `title` и `content`.

```shell
curl -s -X PUT "$API/$POST" -H "$JSON" -H "X-User-Id: $ALICE" \
  -d '{"title":"Второй пост (изм.)","content":"Новый текст"}' | jq
```

**3.2. Чужой пост** → `404 POST_NOT_FOUND`, пост не меняется.

```shell
curl -i -X PUT "$API/$POST" -H "$JSON" -H "X-User-Id: $BOB" \
  -d '{"title":"Взлом","content":"Текст"}' -w '\n'
```

**3.3. Нет `content`** → `400 VALIDATION_ERROR`, `violations`: `content`, «Поле обязательно».

```shell
curl -s -X PUT "$API/$POST" -H "$JSON" -H "X-User-Id: $ALICE" -d '{"title":"Только заголовок"}' | jq
```

---

## 4. `DELETE /api/v1/posts/{postId}`

Помечает свой пост удалённым (строка в БД остаётся со статусом `DELETED`). Повторное удаление — `404`.

### Запрос

| Параметр | Где | Тип | Обязательный | Описание |
| --- | --- | --- | --- | --- |
| `X-User-Id` | header | `string (uuid)` | Да | Автор поста |
| `postId` | path | `string (uuid)` | Да | Id поста |

### Ответ

`204 No Content`, тела нет.

### Ошибки

| Статус | `code` | Когда |
| --- | --- | --- |
| `400` | `VALIDATION_ERROR` | `postId` не UUID |
| `401` | `UNAUTHORIZED` | Нет `X-User-Id` или не UUID |
| `404` | `POST_NOT_FOUND` | Поста нет, он уже удалён или принадлежит другому пользователю |

### Проверка

**4.1. Чужой пост** → `404 POST_NOT_FOUND`, пост остаётся.

```shell
curl -i -X DELETE "$API/$POST" -H "X-User-Id: $BOB" -w '\n'
```

**4.2. Автор удаляет пост** → `204`; затем чтение и повторное удаление → `404 POST_NOT_FOUND`.

```shell
curl -i -X DELETE "$API/$POST" -H "X-User-Id: $ALICE" -w '\n'
curl -i "$API/$POST" -w '\n'
curl -i -X DELETE "$API/$POST" -H "X-User-Id: $ALICE" -w '\n'
```

---

## 5. `GET /api/v1/users/{userId}/posts`

Опубликованные посты автора от новых к старым (`createdAt DESC, id DESC`), удалённые не попадают.
Курсор: первая страница без `afterCreatedAt`/`afterId`, следующая — с `afterCreatedAt = next.createdAt`
и `afterId = next.id`. `next = null` — страниц больше нет. Неизвестный пользователь — пустая страница.

### Запрос

| Параметр | Где | Тип | Обязательный | Описание |
| --- | --- | --- | --- | --- |
| `userId` | path | `string (uuid)` | Да | Автор постов |
| `limit` | query | `integer` | Нет | Размер страницы, 1..100, по умолчанию 20 |
| `afterCreatedAt` | query | `string (date-time)` | Нет | `next.createdAt` предыдущей страницы; только вместе с `afterId` |
| `afterId` | query | `string (uuid)` | Нет | `next.id` предыдущей страницы; только вместе с `afterCreatedAt` |

### Ответ

`200 OK`.

```json
{
  "posts": [
    {"id": "…", "authorId": "<alice>", "title": "Первый пост", "content": "Текст поста", "status": "PUBLISHED",
     "createdAt": "2026-12-15T10:00:00Z", "updatedAt": "2026-12-15T10:00:00Z"}
  ],
  "next": null
}
```

### Ошибки

| Статус | `code` | Когда |
| --- | --- | --- |
| `400` | `VALIDATION_ERROR` | `userId` или `afterId` не UUID, `limit` вне 1..100 или не число, `afterCreatedAt` не дата-время, задана только одна часть курсора |

### Проверка

После раздела 4 у Alice один опубликованный пост («Первый пост»), удалённый не показывается.

**5.1. Посты Alice** → `200`, один пост, `next` = `null`.

```shell
curl -s "$BASE/users/$ALICE/posts" | jq
```

**5.2. Страницы по одному посту.** Alice публикует ещё пост; первая страница `limit=1` — новый пост и `next`,
вторая страница по курсору — «Первый пост» и `next` = `null`.

```shell
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$API" -H "$JSON" -H "X-User-Id: $ALICE" \
  -d '{"title":"Третий пост","content":"Текст"}'
PAGE=$(curl -s "$BASE/users/$ALICE/posts?limit=1")
echo "$PAGE" | jq '{titles: [.posts[].title], next}'
NEXT_AT=$(echo "$PAGE" | jq -r '.next.createdAt')
NEXT_ID=$(echo "$PAGE" | jq -r '.next.id')
curl -s -G "$BASE/users/$ALICE/posts" --data-urlencode "limit=1" \
  --data-urlencode "afterCreatedAt=$NEXT_AT" --data-urlencode "afterId=$NEXT_ID" | jq '{titles: [.posts[].title], next}'
```

**5.3. Неизвестный пользователь** → `200`, `{"posts":[],"next":null}`.

```shell
curl -s "$BASE/users/$(uuidgen | tr 'A-Z' 'a-z')/posts" | jq -c
```

**5.4. Некорректные параметры** → все `400 VALIDATION_ERROR`. По порядку: `userId` не UUID, `limit=0`,
`limit=101`, только `afterId`.

```shell
curl -i "$BASE/users/42/posts" -w '\n'
curl -i "$BASE/users/$ALICE/posts?limit=0" -w '\n'
curl -i "$BASE/users/$ALICE/posts?limit=101" -w '\n'
curl -i "$BASE/users/$ALICE/posts?afterId=$(uuidgen | tr 'A-Z' 'a-z')" -w '\n'
```

---

## 6. Проверка данных в БД

Значения `<alice>` — из `echo` в разделе «Подготовка».

```shell
docker compose exec postgres psql -U postgres -d social_media
```

```sql
-- все посты Alice: удаление логическое, DELETED остаётся в таблице, но не отдаётся API
SELECT id, title, status, created_at, updated_at
FROM posts
WHERE author_id = '<alice>'
ORDER BY created_at DESC, id DESC;
```
