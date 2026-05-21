# 👗 Clothes Advisor Bot

Telegram‑бот для персональных рекомендаций по выбору одежды на основе погоды, профиля пользователя и личного гардероба с помощью LLM (GigaChat).

Документы с подробным описанием требований и архитектуры находятся в каталоге [`docs/`](docs/).

---

## 🔗 Ссылки

- **Docker Hub образ**: [docker.io/clothes-advisor-bot](https://hub.docker.com/r/clothesadvisortbot/clothes-advisor-bot)
- **Telegram бот**: [@clothes_advisor_bot](https://web.telegram.org/k/#@clothes_advisor_bot)

---

## 📋 Технологический стек

- **Язык**: Java 25
- **Фреймворк**: Spring 7 (Spring Modulith, Spring Rest, Spring JPA)
- **База данных**: PostgreSQL 16
- **ORM**: Spring Data JPA + Hibernate 7
- **Connection pool**: HikariCP
- **LLM провайдер**: GigaChat API (OAuth2)
- **Погода**: OpenWeatherMap API
- **Telegram API**: TelegramBots 6.8.0
- **Контейнеризация**: Docker, Docker Compose
- **Сборка**: Gradle + Shadow JAR (fat‑JAR)

---

## 💡 Основные функции

1. **Профиль пользователя**
   - `/profile` — настройка пола и типичных активностей (офис, спорт, прогулка, мероприятие) через inline-кнопки.
   - `/deleteprofile` — удалить профиль и все связанные данные внутри бота.

2. **Интеграция с погодой**
   - `/sendlocation` — указать город текстом или отправить геолокацию через Telegram.
   - `/getweather` — текущая погода по сохранённому местоположению.
   - `/getweather <город>` — разовый запрос погоды в любом городе.

3. **Управление гардеробом**
   - `/addclothingelement` — добавить вещь (категория, цвет, сезон). Лимит: 100 вещей на пользователя.
   - `/getwardrobe` — список всех вещей.
   - `/deleteclothingelement` — удалить вещь из гардероба.

4. **Рекомендации одежды (LLM)**
   - `/recommend today` / `tomorrow` / `date ДД.ММ` — образ на основе погоды, пола и активности (без гардероба).
   - `/recommendwardrobe` — образ исключительно из вещей личного гардероба.
   - `/recommendshopping` — что купить, чтобы улучшить гардероб.
   - `/ask <вопрос>` — свободный вопрос стилисту.
   - `/history` — история прошлых рекомендаций.

---

## ⚙️ Требования к окружению

- **Docker** 20.10+ и **Docker Compose** 2.20+
- **Java 25** и **Gradle Wrapper** (`gradlew` / `gradlew.bat`) — для пересборки JAR
- Токен Telegram-бота от [@BotFather](https://t.me/BotFather)
- API-ключ [OpenWeatherMap](https://openweathermap.org/api)
- Credentials [GigaChat API](https://developers.sber.ru/portal/products/gigachat-api): `ClientId:ClientSecret` → Base64

---

## 🔧 Настройка переменных окружения

Создайте в корне проекта файл **`.env`**:

```env
# Telegram Bot
TELEGRAM_BOT_TOKEN=ваш_токен_от_BotFather
TELEGRAM_BOT_USERNAME=clothes_advisor_bot

# PostgreSQL
DB_PASSWORD=ваш_пароль

# GigaChat
GIGACHAT_CLIENT_CREDENTIALS=ваш_base64_ключ
GIGACHAT_SCOPE=GIGACHAT_API_B2B

# OpenWeatherMap
OPENWEATHERMAP_API_KEY=ваш_api_ключ

# Администрирование
ADMIN_API_KEY=ваш_секретный_ключ

# Порт HTTP-сервера
SERVER_PORT=8080
```

> **Как получить GigaChat credentials:**
> Зайдите в [личный кабинет Sber](https://developers.sber.ru/portal/products/gigachat-api), создайте проект, скопируйте `ClientId` и `ClientSecret`.
> Закодируйте: `echo -n 'ClientId:ClientSecret' | base64`

> **Как получить SHA-256 хэш для Admin API Key:**
> `echo -n 'ваш_ключ' | sha256sum`
> Вставьте результат в `docker/init.sql` вместо значения по умолчанию.

---

## 🚀 Запуск через Docker Compose

Убедитесь, что файл `.env` создан и Docker Desktop запущен.

#### 1. Сборка fat‑JAR (Gradle)

Для Linux / macOS:
```bash
./gradlew shadowJar --no-daemon
```

Для Windows:
```powershell
.\gradlew.bat shadowJar --no-daemon
```

Артефакт окажется в `build/libs/clothes-advisor-bot-1.0.0.jar`.

#### 2. Сборка образа и запуск всех сервисов (app + PostgreSQL)

```bash
docker compose up --build -d
```

Если код не менялся и образ уже собран:
```bash
docker compose up -d
```

После запуска доступно:
- **Бот**: найдите в Telegram по `@clothes_advisor_bot`
- **Healthcheck**: http://localhost:8080/healthcheck
- **Users (admin)**: http://localhost:8080/users

#### 3. Проверка логов

```bash
docker compose logs -f app
docker compose logs -f postgres
```

#### 4. Остановка

```bash
docker compose down            # остановить контейнеры (данные БД сохранятся)
docker compose down -v         # остановить + удалить volume (чистая БД)
```

---

## 🖥 Локальный запуск

#### 1. Поднять только PostgreSQL

```bash
docker run -d \
  --name clothes-advisor-db \
  -e POSTGRES_DB=clothesadvisor \
  -e POSTGRES_USER=clothesadvisor \
  -e POSTGRES_PASSWORD=clothesadvisor \
  -p 5432:5432 \
  -v $(pwd)/docker/init.sql:/docker-entrypoint-initdb.d/init.sql \
  postgres:16-alpine
```

#### 2. Установить переменные окружения

Linux / macOS:
```bash
export TELEGRAM_BOT_TOKEN="ваш_токен"
export TELEGRAM_BOT_USERNAME="clothes_advisor_bot"
export DB_HOST=localhost
export DB_PORT=5432
export DB_NAME=clothesadvisor
export DB_USERNAME=clothesadvisor
export DB_PASSWORD=clothesadvisor
export GIGACHAT_CLIENT_CREDENTIALS="ваш_base64_ключ"
export OPENWEATHERMAP_API_KEY="ваш_api_ключ"
export ADMIN_API_KEY="changeme123"
export SERVER_PORT=8080
```

Windows (PowerShell):
```powershell
$env:TELEGRAM_BOT_TOKEN = "ваш_токен"
$env:TELEGRAM_BOT_USERNAME = "ClothesAdvisorBot"
$env:DB_HOST = "localhost"
$env:GIGACHAT_CLIENT_CREDENTIALS = "ваш_base64_ключ"
$env:OPENWEATHERMAP_API_KEY = "ваш_api_ключ"
$env:ADMIN_API_KEY = "changeme123"
```

#### 3. Запустите приложение

```bash
java -jar build/libs/clothes-advisor-bot-1.0.0.jar
```

---

## 🖼 Пример взаимодействия с ботом

- Команда `/start`

> Бот приветствует нового пользователя и предлагает перейти к `/profile`.

- Команда `/profile` — выбор пола и активностей через inline-кнопки

> Пошаговый диалог: сначала выбор пола, затем multi-select активностей.

- Команда `/sendlocation` — ввод города

> Бот запрашивает название города или геолокацию. После сохранения автоматически показывает погоду.

- Команда `/getweather`

> Отображает текущую температуру, описание погоды и ощущаемую температуру по сохранённому городу.

- Команда `/addclothingelement`

> Пошаговый диалог: категория → цвет → сезон → сохранение. При попытке добавить вещь сверх 100 бот сообщит об ограничении.

- Команда `/recommend today`

> LLM получает: погоду, пол, активность → генерирует текстовую рекомендацию и сохраняет в историю.

- Команда `/recommendwardrobe`

- Команда `/history`

> Список прошлых рекомендаций с датами.

- Команда `/ask Что надеть в дождливую погоду?`

> Свободный вопрос уходит напрямую в GigaChat без привязки к гардеробу.

---

## 🔌 HTTP эндпоинты

- `GET http://localhost:8080/healthcheck`

Авторизация не требуется. Возвращает статус сервера и список авторов.

```json
{
  "status": "UP",
  "timestamp": "2026-05-21T10:00:00",
  "service": "Clothes Advisor Bot",
  "authors": ["Egorov S.", "Ivanova V.", "Laishevkina A.", "Tsybukova S."]
}
```

- `GET http://localhost:8080/users`

Авторизация: **Bearer Token** (`Authorization: Bearer <ADMIN_API_KEY>`). Возвращает список всех зарегистрированных пользователей.

```bash
curl -H "Authorization: Bearer autor_name" http://localhost:8080/users
```

```json
{
  "total": 2,
  "users": [
    {"chat_id": 123456789, "telegram_username": "petya", "created_at": "2026-05-21T09:00:00"},
    {"chat_id": 987654321, "telegram_username": "masha", "created_at": "2026-05-21T10:00:00"}
  ]
}
```

- `DELETE http://localhost:8080/users/{chatId}`

Авторизация: **Bearer Token**. Удаляет профиль, гардероб и историю рекомендаций пользователя внутри бота. Telegram-аккаунт и чат не затрагиваются.

```bash
curl -X DELETE -H "Authorization: Bearer autor_name" http://localhost:8080/users/123456789
```

```json
{
  "status": "deleted",
  "chat_id": 123456789,
  "deleted_recommendations": 5,
  "deleted_wardrobe_items": 12
}
```

> Admin API‑ключ хранится в БД в виде **SHA-256 хэша**. Запросы без корректного токена получают `401 Unauthorized`.

---

## 📁 Структура проекта

```
clothes-advisor-bot/
├── src/main/java/ru/spbstu/clothesadvisor/
│   ├── ClothesAdvisorApplication.java      # точка входа (bootstrap без Boot)
│   ├── config/
│   │   ├── AppConfig.java                  # Spring Context, JPA, HikariCP
│   │   ├── TomcatServer.java               # Embedded Tomcat + дочерний WebContext
│   │   └── WebMvcConfig.java               # Spring MVC без автоконфигурации
│   ├── common/
│   │   ├── entity/                         # JPA-сущности (User, WardrobeItem, …)
│   │   └── repository/                     # Spring Data репозитории
│   ├── handler/
│   │   ├── ClothesAdvisorBot.java          # Telegram бот, маршрутизация команд
│   │   ├── BotRunner.java                  # регистрация Long Polling
│   │   ├── UserState.java                  # enum состояний FSM
│   │   └── UserStateManager.java           # in-memory FSM диалогов
│   ├── profile/ProfileModule.java
│   ├── weather/WeatherModule.java
│   ├── wardrobe/WardrobeModule.java
│   ├── recommendation/OutfitRecommendationModule.java
│   ├── llm/LLMSolverModule.java            # GigaChat OAuth2 + chat/completions
│   ├── user/UserDeletionService.java
│   ├── healthcheck/HealthCheckController.java
│   └── admin/AdminController.java
├── src/main/resources/
│   ├── application.properties
│   └── logback.xml
├── docker/
│   └── init.sql                            # схема БД, справочники, триггер лимита
├── build.gradle.kts
├── Dockerfile                              
└── docker-compose.yml
```

---

## 📁 Основные модули системы

- **handler** — обработка входящих Telegram-команд и callback-запросов, маршрутизация, FSM диалогов.
- **profile** — создание и редактирование профиля пользователя (пол, активности).
- **weather** — сохранение локации, интеграция с OpenWeatherMap (текущая погода и прогноз).
- **wardrobe** — управление виртуальным гардеробом, soft delete, лимит 100 вещей.
- **recommendation** — формирование запросов к LLM, три сценария рекомендаций, история.
- **llm** — интеграция с GigaChat: OAuth2 Client Credentials, кэш токена, формирование промптов.
- **user** — каскадное удаление всех данных пользователя в транзакции.
- **healthcheck** — endpoint `GET /healthcheck` без авторизации.
- **admin** — endpoint `GET /users` и `DELETE /users/{id}` с Bearer Token + SHA-256.

---

## 🔐 Безопасность

- Все API-ключи и токены передаются исключительно через **переменные окружения** — в коде и репозитории нет ни одного секрета.
- Admin API-ключи хранятся в БД только в виде **SHA-256 хэшей** — даже при компрометации БД сами ключи не раскрываются.
- GigaChat OAuth2-токен обновляется автоматически за **30 секунд до истечения** через `synchronized`-метод — защита от гонки при параллельных запросах.
- Бизнес-ограничение «100 вещей на пользователя» защищено на двух уровнях: проверка в Java-коде и **PostgreSQL-триггер** `wardrobe_limit_trigger`.

---

## 🐳 Запуск из Docker Hub

```bash
# Скачать образ
docker pull <dockerhub-username>/clothes-advisor-bot:latest

# Создать .env файл (см. раздел «Настройка переменных окружения»)

# В docker-compose.yml заменить build: . на:
# image: <dockerhub-username>/clothes-advisor-bot:latest

docker compose up -d
```

---

## Команда

гр. 5130201/20426

- Егоров С.
- Иванова В.
- Лаишевкина А.
- Цыбукова С.
