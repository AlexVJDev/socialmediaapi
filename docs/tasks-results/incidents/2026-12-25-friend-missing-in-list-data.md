# Данные инцидента: друг не появился в списке

Исходные данные для отчёта `2026-12-25-friend-missing-in-list.md`, собраны 25.12.2026 на ветке `incident/friends-first-side-only` (дефект — коммит `1d8d7ff`).

| Участник | Сторона пары | `user_id` |
|---|---|---|
| Алиса | `first_user_id` | `8469c632-0aee-4495-8928-4181a810a4df` |
| Борис | `second_user_id` | `91eeb713-8f20-43be-80ff-c3c22ef65471` |

## 1. Принятие заявки
Источник: Grafana, `request_id` = `d2c1e41b-07ae-4e9a-bcc5-1a478d9dff8a`.

### Итог HTTP-запроса
```json
{
  "timestamp": "2026-12-25 18:10:12.383",
  "timeEpochMs": 1798204212383,
  "timeEpochNs": "1798204212383507000",
  "timeLocal": "2026-12-25 18:10:12",
  "timeUtc": "2026-12-25 13:10:12",
  "timeFromNow": "8 minutes ago",
  "logLevel": "info",
  "displayLevel": "info",
  "line": {
    "timestamp": "2026-12-25T18:10:12.383507+05:00",
    "@version": "1",
    "message": "http_request_completed",
    "logger": "http",
    "thread_name": "http-nio-8080-exec-2",
    "level": "INFO",
    "level_value": 20000,
    "request_id": "d2c1e41b-07ae-4e9a-bcc5-1a478d9dff8a",
    "event": "http_request_completed",
    "method": "POST",
    "path": "/api/v1/friendship-offer/accept",
    "status": 204,
    "duration_ms": 74,
    "service": "social-media-api"
  },
  "labels": {
    "Indexed labels": {
      "environment": "local",
      "level": "INFO",
      "service": "social-media-api"
    }
  }
}
```

### Бизнес-событие
```json
{
  "timestamp": "2026-12-25 18:10:12.382",
  "timeEpochMs": 1798204212382,
  "timeEpochNs": "1798204212382410000",
  "timeLocal": "2026-12-25 18:10:12",
  "timeUtc": "2026-12-25 13:10:12",
  "timeFromNow": "8 minutes ago",
  "logLevel": "info",
  "displayLevel": "info",
  "line": {
    "timestamp": "2026-12-25T18:10:12.38241+05:00",
    "@version": "1",
    "message": "friendship_offer_accepted",
    "logger": "process",
    "thread_name": "http-nio-8080-exec-2",
    "level": "INFO",
    "level_value": 20000,
    "request_id": "d2c1e41b-07ae-4e9a-bcc5-1a478d9dff8a",
    "event": "friendship_offer_accepted",
    "operation": "accept_friendship_offer",
    "result": "success",
    "actor_id": "91eeb713-8f20-43be-80ff-c3c22ef65471",
    "friendship_offer_id": "8062e06d-f458-4fc8-8721-1e2493cb07b1",
    "service": "social-media-api"
  },
  "labels": {
    "Indexed labels": {
      "environment": "local",
      "level": "INFO",
      "service": "social-media-api"
    }
  }
}
```

## 2. Проверка в базе
```sql
SELECT id, first_user_id, second_user_id, friendship_offer_id, status, created_at
FROM friendships
WHERE friendship_offer_id = '8062e06d-f458-4fc8-8721-1e2493cb07b1';
```

| Поле | Значение |
|---|---|
| `id` | `4bfedb36-03db-4331-a0c2-25111180ec23` |
| `first_user_id` | `8469c632-0aee-4495-8928-4181a810a4df` |
| `second_user_id` | `91eeb713-8f20-43be-80ff-c3c22ef65471` |
| `friendship_offer_id` | `8062e06d-f458-4fc8-8721-1e2493cb07b1` |
| `status` | `ACTIVE` |
| `created_at` | `2026-12-25 18:10:12.321 +0500` |

## 3. Чтение списка друзей Бориса: `result_count` = 0
Источник: Grafana, `request_id` = `5e5aa4b3-fcfb-4441-86df-37c45909d3a1`.
```logql
{service="social-media-api"} |= "91eeb713-8f20-43be-80ff-c3c22ef65471" | json | event="friends_listed" | user_id="91eeb713-8f20-43be-80ff-c3c22ef65471"
```
```json
{
  "timestamp": "2026-12-25 18:10:18.233",
  "timeEpochMs": 1798204218233,
  "timeEpochNs": "1798204218233864000",
  "timeLocal": "2026-12-25 18:10:18",
  "timeUtc": "2026-12-25 13:10:18",
  "timeFromNow": "28 minutes ago",
  "logLevel": "info",
  "displayLevel": "info",
  "line": {
    "timestamp": "2026-12-25T18:10:18.233864+05:00",
    "@version": "1",
    "message": "friends_listed",
    "logger": "process",
    "thread_name": "http-nio-8080-exec-3",
    "level": "INFO",
    "level_value": 20000,
    "request_id": "5e5aa4b3-fcfb-4441-86df-37c45909d3a1",
    "event": "friends_listed",
    "operation": "list_friends",
    "result": "success",
    "user_id": "91eeb713-8f20-43be-80ff-c3c22ef65471",
    "limit": 20,
    "result_count": 0,
    "service": "social-media-api"
  },
  "labels": {
    "Parsed fields": {
      "_version": "1",
      "event": "friends_listed",
      "level_extracted": "INFO",
      "level_value": "20000",
      "limit": "20",
      "logger": "process",
      "message": "friends_listed",
      "operation": "list_friends",
      "request_id": "5e5aa4b3-fcfb-4441-86df-37c45909d3a1",
      "result": "success",
      "result_count": "0",
      "service_extracted": "social-media-api",
      "thread_name": "http-nio-8080-exec-3",
      "timestamp": "2026-12-25T18:10:18.233864+05:00",
      "user_id": "91eeb713-8f20-43be-80ff-c3c22ef65471"
    },
    "Indexed labels": {
      "environment": "local",
      "level": "INFO",
      "service": "social-media-api"
    }
  }
}
```

Итог HTTP-запроса (из `../../../logs/social-media-api.log`):
```json
{
  "timestamp": "2026-12-25T18:10:18.236922+05:00",
  "@version": "1",
  "message": "http_request_completed",
  "logger": "http",
  "thread_name": "http-nio-8080-exec-3",
  "level": "INFO",
  "level_value": 20000,
  "request_id": "5e5aa4b3-fcfb-4441-86df-37c45909d3a1",
  "event": "http_request_completed",
  "method": "GET",
  "path": "/api/v1/friendships",
  "status": 200,
  "duration_ms": 49,
  "service": "social-media-api"
}
```

## 4. Чтение списка друзей Алисы: `result_count` = 1
Источник: `../../../logs/social-media-api.log`, `request_id` = `1bf8934d-be4b-4398-990a-a26d6d9841f1`.
```json
{
  "timestamp": "2026-12-25T18:10:24.464844+05:00",
  "@version": "1",
  "message": "friends_listed",
  "logger": "process",
  "thread_name": "http-nio-8080-exec-4",
  "level": "INFO",
  "level_value": 20000,
  "request_id": "1bf8934d-be4b-4398-990a-a26d6d9841f1",
  "event": "friends_listed",
  "operation": "list_friends",
  "result": "success",
  "user_id": "8469c632-0aee-4495-8928-4181a810a4df",
  "limit": 20,
  "result_count": 1,
  "service": "social-media-api"
}
```
```json
{
  "timestamp": "2026-12-25T18:10:24.474102+05:00",
  "@version": "1",
  "message": "http_request_completed",
  "logger": "http",
  "thread_name": "http-nio-8080-exec-4",
  "level": "INFO",
  "level_value": 20000,
  "request_id": "1bf8934d-be4b-4398-990a-a26d6d9841f1",
  "event": "http_request_completed",
  "method": "GET",
  "path": "/api/v1/friendships",
  "status": 200,
  "duration_ms": 29,
  "service": "social-media-api"
}
```

## 5. Regression test на ветке с дефектом
`./mvnw test -Dtest=FriendshipE2ETest`: `whenAcceptedThenBothSidesSeeFriend` падает, как и ожидалось.
```text
[ERROR] Tests run: 4, Failures: 1, Errors: 0, Skipped: 0
[INFO] BUILD FAILURE
[INFO] Finished at: 2026-12-25T18:43:07+05:00
```

Сообщение проверки (`../../../target/surefire-reports`):
```text
[друзья second_user_id] 
Expecting actual:
  []
to contain exactly (and in same order):
  [88be054d-4838-4283-9086-cbb0c82cfbb1]
but could not find the following elements:
  [88be054d-4838-4283-9086-cbb0c82cfbb1]
```


## 6. Regression test на ветке после исправления
[INFO] --- checkstyle:3.6.0:check (checkstyle) @ social-media-api ---
[INFO] You have 0 Checkstyle violations.
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] ------------------------------------------------------------------------
[INFO] Total time:  35.378 s
[INFO] Finished at: 2026-12-25T19:01:14+05:00
[INFO] ------------------------------------------------------------------------