-- ============================================================
-- Clothes Advisor Bot — PostgreSQL schema init
-- ============================================================

-- Users (identified by Telegram chat_id)
CREATE TABLE IF NOT EXISTS users (
    chat_id         BIGINT PRIMARY KEY,
    telegram_username VARCHAR(255),
    created_at      TIMESTAMP NOT NULL DEFAULT NOW()
);

-- User profiles
CREATE TABLE IF NOT EXISTS user_profiles (
    user_id     BIGINT PRIMARY KEY REFERENCES users(chat_id) ON DELETE CASCADE,
    gender      VARCHAR(50),
    city        VARCHAR(255),
    latitude    DOUBLE PRECISION,
    longitude   DOUBLE PRECISION,
    created_at  TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP NOT NULL DEFAULT NOW()
);

-- Activities reference
CREATE TABLE IF NOT EXISTS activities (
    id            BIGSERIAL PRIMARY KEY,
    activity_name VARCHAR(100) NOT NULL UNIQUE
);

INSERT INTO activities (activity_name) VALUES
    ('Офис'), ('Спорт'), ('Прогулка'), ('Мероприятие')
ON CONFLICT DO NOTHING;

-- User ↔ activity M:M
CREATE TABLE IF NOT EXISTS user_activities (
    chat_id     BIGINT REFERENCES users(chat_id) ON DELETE CASCADE,
    activity_id BIGINT REFERENCES activities(id) ON DELETE CASCADE,
    PRIMARY KEY (chat_id, activity_id)
);

-- Reference: clothing categories
CREATE TABLE IF NOT EXISTS clothing_categories (
    id            BIGSERIAL PRIMARY KEY,
    category_name VARCHAR(100) NOT NULL UNIQUE
);

INSERT INTO clothing_categories (category_name) VALUES
    ('Верхняя одежда'), ('Промежуточный слой'), ('Базовый слой'),
    ('Низ'), ('Обувь'), ('Аксессуары'), ('Головные уборы')
ON CONFLICT DO NOTHING;

-- Reference: colors
CREATE TABLE IF NOT EXISTS colors (
    id         BIGSERIAL PRIMARY KEY,
    color_name VARCHAR(100) NOT NULL UNIQUE
);

INSERT INTO colors (color_name) VALUES
    ('Чёрный'), ('Белый'), ('Серый'), ('Синий'), ('Красный'),
    ('Зелёный'), ('Бежевый'), ('Коричневый'), ('Розовый'), ('Жёлтый'), ('Другой')
ON CONFLICT DO NOTHING;

-- Reference: seasons
CREATE TABLE IF NOT EXISTS seasons (
    id          BIGSERIAL PRIMARY KEY,
    season_name VARCHAR(50) NOT NULL UNIQUE
);

INSERT INTO seasons (season_name) VALUES
    ('Демисезон'), ('Лето'), ('Зима'), ('Все сезоны')
ON CONFLICT DO NOTHING;

-- Wardrobe items (soft delete via is_deleted)
CREATE TABLE IF NOT EXISTS wardrobe_items (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT NOT NULL REFERENCES users(chat_id) ON DELETE CASCADE,
    category_id BIGINT REFERENCES clothing_categories(id),
    color_id    BIGINT REFERENCES colors(id),
    season_id   BIGINT REFERENCES seasons(id),
    is_deleted  BOOLEAN NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP NOT NULL DEFAULT NOW()
);

-- DB-level constraint: max 100 active items per user
CREATE OR REPLACE FUNCTION check_wardrobe_limit()
RETURNS TRIGGER AS $$
BEGIN
    IF (SELECT COUNT(*) FROM wardrobe_items
        WHERE user_id = NEW.user_id AND is_deleted = FALSE) >= 100 THEN
        RAISE EXCEPTION 'Wardrobe limit of 100 items reached for user %', NEW.user_id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS wardrobe_limit_trigger ON wardrobe_items;
CREATE TRIGGER wardrobe_limit_trigger
    BEFORE INSERT ON wardrobe_items
    FOR EACH ROW EXECUTE FUNCTION check_wardrobe_limit();

-- Weather states reference
CREATE TABLE IF NOT EXISTS weather_states (
    id             BIGSERIAL PRIMARY KEY,
    name_of_status VARCHAR(100) NOT NULL UNIQUE
);

INSERT INTO weather_states (name_of_status) VALUES
    ('Clear'), ('Clouds'), ('Rain'), ('Snow'), ('Drizzle'), ('Thunderstorm'), ('Mist'), ('Other')
ON CONFLICT DO NOTHING;

-- Prompt states reference
CREATE TABLE IF NOT EXISTS prompt_states (
    id             BIGSERIAL PRIMARY KEY,
    name_of_status VARCHAR(100) NOT NULL UNIQUE
);

INSERT INTO prompt_states (name_of_status) VALUES
    ('PENDING'), ('SUCCESS'), ('FAILED')
ON CONFLICT DO NOTHING;

-- Outfit recommendations
CREATE TABLE IF NOT EXISTS outfit_recommendations (
    id                   BIGSERIAL PRIMARY KEY,
    user_id              BIGINT NOT NULL REFERENCES users(chat_id) ON DELETE CASCADE,
    activity_id          BIGINT REFERENCES activities(id),
    weather_temp         DOUBLE PRECISION,
    weather_description_id BIGINT REFERENCES weather_states(id),
    user_prompt          TEXT,
    llm_response         TEXT,
    prompt_status_id     BIGINT REFERENCES prompt_states(id),
    recommendation_date  DATE,
    created_at           TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at           TIMESTAMP NOT NULL DEFAULT NOW()
);

-- Recommendation ↔ wardrobe item M:M
CREATE TABLE IF NOT EXISTS recommendation_items (
    recommendation_id BIGINT REFERENCES outfit_recommendations(id) ON DELETE CASCADE,
    wardrobe_item_id  BIGINT REFERENCES wardrobe_items(id) ON DELETE CASCADE,
    PRIMARY KEY (recommendation_id, wardrobe_item_id)
);

-- Admin API keys (stored as SHA-256 hashes)
CREATE TABLE IF NOT EXISTS admin_api_keys (
    id          BIGSERIAL PRIMARY KEY,
    key_hash    VARCHAR(64) NOT NULL UNIQUE,
    description VARCHAR(255),
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP NOT NULL DEFAULT NOW()
);

-- Insert a default admin key (SHA-256 of 'changeme123' — CHANGE IN PRODUCTION!)
-- To get hash: echo -n 'yourkey' | sha256sum
INSERT INTO admin_api_keys (key_hash, description, is_active)
VALUES ('494a715f7e9b4071aca61bac42ca858a309524e5864f0920030862a4ae7589be', 'default-admin-key', TRUE)
ON CONFLICT DO NOTHING;

-- Indexes
CREATE INDEX IF NOT EXISTS idx_wardrobe_user_active ON wardrobe_items(user_id) WHERE is_deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_recommendations_user ON outfit_recommendations(user_id);
CREATE INDEX IF NOT EXISTS idx_user_activities_user ON user_activities(chat_id);
