# Проверка API ленты `/api/v1/feed`

Справка по эндпоинту `FeedController` и сценарий его ручной проверки на запущенном приложении.
Источник правды — контракт `docs/api/openapi.yaml` (путь `docs/api/paths/feed-get.yaml`, схемы `post-page.yaml`,
`post.yaml`, `post-cursor.yaml`); ответы на ошибки — `PostExceptionHandler` и общий `GlobalExceptionHandler`;
устройство ленты — `docs/process/Feed.md`. Посты по одному и посты автора — в `post.md`.

Разделы эндпоинта: **Запрос**, **Ответ**, **Ошибки**, **Проверка** (команды `curl` и ожидаемый результат).
Команды выполняются сверху вниз в одном терминале (`zsh`/`bash`; нужны `curl`, `jq`, `uuidgen`).

Тело любой ошибки — Problem Details `{"title", "status", "detail", "instance", "code"}`,
`Content-Type: application/problem+json` (схема `docs/api/schemas/api-error-response.yaml`, коды —
`api-error-code.yaml`). `instance` — путь запроса. У ленты нет тела запроса, поэтому `violations` не бывает:

| `code` | Статус | `detail` |
| --- | --- | --- |
| `VALIDATION_ERROR` | `400` | Некорректное тело или параметры запроса |
| `UNAUTHORIZED` | `401` | Пользователь не определён |

Пример:

```json
{"detail":"Некорректное тело или параметры запроса","instance":"/api/v1/feed","status":400,
 "title":"Bad Request","code":"VALIDATION_ERROR"}
```

Ограничения запроса — из контракта (`docs/api/paths/feed-get.yaml`), в сгенерированном `FeedApi`:

| Параметр | Контракт | `FeedApi` |
| --- | --- | --- |
| `limit` | `integer`, `minimum: 1`, `maximum: 100`, `default: 20` | `@Min(1) @Max(100) @RequestParam(defaultValue = "20") Integer` |
| `afterCreatedAt` | `format: date-time` | `@DateTimeFormat(iso = DATE_TIME) Instant` |
| `afterId` | `format: uuid` | `UUID` |

Правило «`afterCreatedAt` и `afterId` вместе или ни одного» в OpenAPI не выражается: его проверяет сценарий
`GetFeed` (`IncompleteFeedCursorException`). Читатель — текущий пользователь из заголовка `X-User-Id`.

| Эндпоинт | Назначение |
| --- | --- |
| [`GET /api/v1/feed`](#1-get-apiv1feed) | Страница ленты текущего пользователя |

## Подготовка

БД поднимается на `localhost:5435`, приложение — на `http://localhost:8080` (в отдельном терминале).

```shell
docker compose up -d postgres
./mvnw spring-boot:run
```

Reader подписывается на Alice и Bob (`POST /api/v1/subscribes`). Посты публикуются через API по очереди, поэтому
порядок ленты известен заранее: `A1` (Alice), `B1` (Bob), `A2` (Alice), `ADEL` (Alice, затем удалён),
`S1` (Stranger — на него Reader не подписан), `R1` (сам Reader), `A3` (Alice).
Пользователи каждый раз новые, сценарий можно повторять.

```shell
BASE=http://localhost:8080/api/v1
API=$BASE/feed
JSON='Content-Type: application/json'
new() { uuidgen | tr 'A-Z' 'a-z'; }
READER=$(new); ALICE=$(new); BOB=$(new); STRANGER=$(new)
echo "reader=$READER alice=$ALICE bob=$BOB stranger=$STRANGER"

for AUTHOR in $ALICE $BOB; do
  curl -s -o /dev/null -w '%{http_code}\n' -X POST "$BASE/subscribes" -H "$JSON" \
    -H "X-User-Id: $READER" -d "{\"userId\":\"$AUTHOR\"}"
done

publish() {  # publish <author> <title> → id поста
  curl -s -X POST "$BASE/posts" -H "$JSON" -H "X-User-Id: $1" \
    -d "{\"title\":\"$2\",\"content\":\"Текст\"}" | jq -r '.id'
}
A1=$(publish $ALICE A1); B1=$(publish $BOB B1); A2=$(publish $ALICE A2)
ADEL=$(publish $ALICE ADEL); S1=$(publish $STRANGER S1); R1=$(publish $READER R1); A3=$(publish $ALICE A3)
curl -s -o /dev/null -w '%{http_code}\n' -X DELETE "$BASE/posts/$ADEL" -H "X-User-Id: $ALICE"
```

Ожидаемо: `201`, `201`, `204`. Лента Reader — `A3, A2, B1, A1`: без `ADEL` (удалён), `S1` (нет подписки)
и `R1` (собственные посты в ленту не попадают).

---

## 1. `GET /api/v1/feed`

Опубликованные посты авторов, на которых подписан текущий пользователь, от новых к старым
(`createdAt DESC, id DESC`). Страницы — по курсору: первая без `afterCreatedAt`/`afterId`, следующая — с
`afterCreatedAt = next.createdAt` и `afterId = next.id`; `next: null` — постов больше нет. `OFFSET` нет.

### Запрос

| Параметр | Где | Тип | Обязательный | Описание |
| --- | --- | --- | --- | --- |
| `X-User-Id` | header | `string (uuid)` | Да | Читатель |
| `limit` | query | `integer` 1..100 | Нет, `20` | Размер страницы |
| `afterCreatedAt` | query | `string (date-time)` | Нет | `next.createdAt` предыдущей страницы, вместе с `afterId` |
| `afterId` | query | `string (uuid)` | Нет | `next.id` предыдущей страницы, вместе с `afterCreatedAt` |

### Ответ

`200 OK`; пустая лента — `{"posts": [], "next": null}`.

```json
{
  "posts": [
    {
      "id": "7d1f3c2a-5b6e-4f80-9a1b-2c3d4e5f6a7b",
      "authorId": "<alice>",
      "title": "A3",
      "content": "Текст",
      "status": "PUBLISHED",
      "createdAt": "2026-12-15T10:06:00.123456Z",
      "updatedAt": "2026-12-15T10:06:00.123456Z"
    }
  ],
  "next": {"createdAt": "2026-12-15T10:06:00.123456Z", "id": "7d1f3c2a-5b6e-4f80-9a1b-2c3d4e5f6a7b"}
}
```

### Ошибки

| Статус | `code` | Когда |
| --- | --- | --- |
| `400` | `VALIDATION_ERROR` | `afterId` не UUID; `limit` вне 1..100 или не число; `afterCreatedAt` не дата-время; задана только одна часть курсора |
| `401` | `UNAUTHORIZED` | Нет `X-User-Id` или не UUID |

### Проверка

**1.1. Вся лента** → `200`, `A3, A2, B1, A1`, `next` = `null`.

```shell
curl -s "$API" -H "X-User-Id: $READER" | jq -r '.posts[].title, .next'
```

**1.2. Страницы по 2** → первая `A3, A2` и `next` на `A2` (`true`); вторая (по курсору из `next`) —
`B1, A1` и `next` = `null`: постов больше нет, третьей страницы не бывает.

```shell
PAGE=$(curl -s "$API?limit=2" -H "X-User-Id: $READER")
echo "$PAGE" | jq -r '.posts[].title, .next.id == "'$A2'"'
NEXT_AT=$(echo "$PAGE" | jq -r '.next.createdAt'); NEXT_ID=$(echo "$PAGE" | jq -r '.next.id')
curl -s -G "$API" -H "X-User-Id: $READER" --data-urlencode "limit=2" \
  --data-urlencode "afterCreatedAt=$NEXT_AT" --data-urlencode "afterId=$NEXT_ID" | jq -r '.posts[].title, .next'
```

**1.3. Читатель без подписок** → `200`, `{"posts":[],"next":null}` (Stranger ни на кого не подписан).

```shell
curl -s "$API" -H "X-User-Id: $STRANGER" -w '\n'
```

**1.4. Некорректные параметры** → каждый `400 VALIDATION_ERROR`, без `violations`.

```shell
H="X-User-Id: $READER"
curl -s "$API?limit=0" -H "$H" -w '\n'                                     # limit < 1
curl -s "$API?limit=101" -H "$H" -w '\n'                                   # limit > 100
curl -s "$API?limit=abc" -H "$H" -w '\n'                                   # limit не число
curl -s "$API?limit=1.5" -H "$H" -w '\n'                                   # limit не целое
curl -s "$API?afterId=$A1" -H "$H" -w '\n'                                 # только afterId
curl -s "$API?afterCreatedAt=2026-10-15T10:00:00Z" -H "$H" -w '\n'         # только afterCreatedAt
curl -s "$API?afterCreatedAt=yesterday&afterId=$A1" -H "$H" -w '\n'        # не дата-время
curl -s "$API?afterCreatedAt=2026-10-15T10:00:00&afterId=$A1" -H "$H" -w '\n'  # без часового пояса
curl -s "$API?afterCreatedAt=2026-10-15T10:00:00Z&afterId=42" -H "$H" -w '\n'  # afterId не UUID
```

**1.5. Без `X-User-Id` или он не UUID** → оба `401 UNAUTHORIZED`.

```shell
curl -s "$API" -w '\n'
curl -s "$API" -H "X-User-Id: 42" -w '\n'
```

**1.6. Пустой `limit`** → `200`: значение по умолчанию (20), вся лента `A3, A2, B1, A1`.

```shell
curl -s "$API?limit=" -H "X-User-Id: $READER" | jq -r '.posts[].title'
```

---

## 2. Проверка данных в БД

Значения `<reader>` и др. — из `echo` в разделе «Подготовка».

```shell
docker compose exec postgres psql -U postgres -d social_media
```

```sql
-- подписки Reader: Alice и Bob
SELECT follower_id, followed_id FROM subscriptions WHERE follower_id = '<reader>';

-- что попадёт в ленту: опубликованные посты авторов из подписок, новые первыми (как в ответе 1.1)
SELECT p.title, p.author_id, p.status, p.created_at
FROM posts p
JOIN subscriptions s ON s.followed_id = p.author_id
WHERE s.follower_id = '<reader>' AND p.status = 'PUBLISHED'
ORDER BY p.created_at DESC, p.id DESC;
```
