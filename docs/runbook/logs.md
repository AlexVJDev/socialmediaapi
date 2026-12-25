# Поиск по логам приложения

Приложение пишет JSON-логи в `logs/social-media-api.log`, Grafana Alloy отправляет их в Loki, искать удобно в Grafana.

## Запуск

1. Задать `GRAFANA_ADMIN_PASSWORD` в `.env`.
2. Запустить стенд:
   ```shell
   docker compose -f compose.yaml -f compose.logging.yaml up -d
   ```
3. Запустить приложение из корня проекта: путь к файлу логов относительный.
   ```shell
   ./mvnw spring-boot:run
   ```
4. Открыть http://localhost:3000 (пользователь `admin`) → **Explore** → источник **Loki** и выбрать период.

Остановить стенд: та же команда с `down`. С `down -v` удалятся все логи **и база данных**.
Логи хранятся 72 часа.

## Запросы

Значения в угловых скобках нужно подставить.

### Какие ошибки были в сервисе?
```logql
{service="social-media-api", level="ERROR"}
```

### Что происходило при обработке одного запроса?
`request_id` — это заголовок ответа `X-Request-Id`; в теле ошибки он же в поле `requestId`.
```logql
{service="social-media-api"} |= "<request_id>" | json | request_id="<request_id>"
```

### Дошёл ли запрос до приложения и чем закончился?
Метод, путь, статус ответа и длительность (`duration_ms`). Бизнес-результат смотреть в отдельном событии.
```logql
{service="social-media-api"} |= "<request_id>" | json | request_id="<request_id>" | event="http_request_completed"
```

### Что вернул список друзей пользователя?
`user_id` — чьи друзья прочитаны, `result_count` — сколько друзей на странице. Поле `after_id` есть только
у второй и следующих страниц.
```logql
{service="social-media-api"} |= "<user_id>" | json | event="friends_listed" | user_id="<user_id>"
```

### Как проходило принятие заявок в друзья?
Успешные принятия и отказы вместе.
```logql
{service="social-media-api"} | json | operation="accept_friendship_offer"
```

### Какие действия с заявками закончились конфликтом?
Например, заявка уже принята или отклонена; причина — в поле `code`.
```logql
{service="social-media-api", level="WARN"} | json | result="conflict"
```

### Что происходило с конкретной заявкой?
Только успешные события: в записях об отказе нет `friendship_offer_id`, их ищут по `request_id`.
```logql
{service="social-media-api"} |= "<friendship_offer_id>" | json | friendship_offer_id="<friendship_offer_id>"
```

### Что успешно сделал пользователь за период?
Отказы сюда тоже не попадают: в них нет `actor_id`.
```logql
{service="social-media-api"} | json | actor_id="<actor_id>"
```

### Сколько принятий заявок закончилось успехом и отказом за каждые 5 минут?
```logql
sum by (result) (count_over_time({service="social-media-api"} | json | operation="accept_friendship_offer" [5m]))
```

## Как писать запросы

- Метки Loki — только `service`, `environment` и `level`. Остальные поля — внутри JSON, они доступны после `| json`.
- По уровню фильтровать в селекторе: `{service="social-media-api", level="WARN"}`. После `| json` поле из записи
  называется `level_extracted`, потому что имя `level` уже занято меткой.
- Для поиска по id сначала ставить фильтр по подстроке `|= "<id>"`: он дешевле разбора JSON.
- SQL-запросы попадают в лог, только если приложение запущено с `SQL_LOG_LEVEL=debug`.
