-- Fitness Agent schema (M0 建全量表结构，后续里程碑直接使用)
-- 由 docker-entrypoint-initdb.d 在 fitness 库中自动执行

CREATE TABLE IF NOT EXISTS `user` (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  username      VARCHAR(50)  NOT NULL UNIQUE,
  password_hash VARCHAR(100) NOT NULL,
  nickname      VARCHAR(50),
  avatar_url    VARCHAR(255),
  created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS user_profile (
  user_id          BIGINT PRIMARY KEY,
  goal             VARCHAR(20),
  gender           VARCHAR(10),
  birth_year       INT,
  height_cm        DECIMAL(5,1),
  weight_kg        DECIMAL(5,1),
  experience_level VARCHAR(20),
  weekly_frequency TINYINT,
  equipment        VARCHAR(500),
  injuries         VARCHAR(500),
  preferences      VARCHAR(500),
  daily_calories   INT NULL,
  protein_g        INT NULL,
  carbs_g          INT NULL,
  fat_g            INT NULL,
  updated_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS exercise (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  name              VARCHAR(100) NOT NULL,
  name_en           VARCHAR(100),
  primary_muscle    VARCHAR(50)  NOT NULL,
  secondary_muscles VARCHAR(255),
  body_part         VARCHAR(30),
  sub_muscle        VARCHAR(30),
  equipment         VARCHAR(50),
  category          VARCHAR(30),
  difficulty        TINYINT,
  instructions      TEXT,
  tips              TEXT,
  image_url         VARCHAR(255),
  video_url         VARCHAR(255),
  is_custom         TINYINT NOT NULL DEFAULT 0,
  created_by        BIGINT NULL,
  created_at        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_muscle (primary_muscle),
  INDEX idx_body_part (body_part, sub_muscle),
  INDEX idx_equipment (equipment)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS workout_session (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id      BIGINT NOT NULL,
  name         VARCHAR(100),
  plan_day_id  BIGINT NULL,
  started_at   DATETIME NOT NULL,
  finished_at  DATETIME NULL,
  duration_min INT NULL,
  notes        VARCHAR(500),
  total_volume DECIMAL(12,2) NULL,
  status       VARCHAR(20) NOT NULL DEFAULT 'IN_PROGRESS',
  created_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_user_time (user_id, started_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS workout_set (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  session_id  BIGINT NOT NULL,
  exercise_id BIGINT NOT NULL,
  set_index   TINYINT NOT NULL,
  weight_kg   DECIMAL(6,2) NOT NULL DEFAULT 0,
  reps        TINYINT NOT NULL,
  rpe         DECIMAL(3,1) NULL,
  is_warmup   TINYINT NOT NULL DEFAULT 0,
  rest_sec    INT NULL,
  completed   TINYINT NOT NULL DEFAULT 1,
  created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_session (session_id),
  INDEX idx_exercise (exercise_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS training_plan (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id          BIGINT NOT NULL,
  name             VARCHAR(100) NOT NULL,
  goal             VARCHAR(20),
  start_date       DATE,
  end_date         DATE NULL,
  weeks            TINYINT,
  status           VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
  created_by_agent TINYINT NOT NULL DEFAULT 0,
  description      VARCHAR(500),
  created_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS plan_day (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  plan_id     BIGINT NOT NULL,
  day_index   TINYINT NOT NULL,
  day_of_week TINYINT NULL,
  title       VARCHAR(100),
  is_rest     TINYINT NOT NULL DEFAULT 0,
  notes       VARCHAR(255),
  INDEX idx_plan (plan_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS plan_exercise (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  plan_day_id   BIGINT NOT NULL,
  exercise_id   BIGINT NOT NULL,
  sort_order    TINYINT NOT NULL,
  target_sets   TINYINT NOT NULL,
  target_reps   VARCHAR(20),
  target_weight DECIMAL(6,2) NULL,
  rest_sec      INT,
  notes         VARCHAR(255),
  INDEX idx_day (plan_day_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS food (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  name           VARCHAR(100) NOT NULL,
  brand          VARCHAR(100) NULL,
  serving_unit   VARCHAR(50),
  serving_size_g DECIMAL(6,1),
  calories       DECIMAL(6,1) NOT NULL,
  protein_g      DECIMAL(5,1) NOT NULL DEFAULT 0,
  carbs_g        DECIMAL(5,1) NOT NULL DEFAULT 0,
  fat_g          DECIMAL(5,1) NOT NULL DEFAULT 0,
  created_by     BIGINT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS diet_record (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT NOT NULL,
  record_date DATE NOT NULL,
  meal_type   VARCHAR(20) NOT NULL,
  food_id     BIGINT NULL,
  food_name   VARCHAR(100) NOT NULL,
  amount      DECIMAL(6,1) NOT NULL,
  calories    DECIMAL(6,1) NOT NULL,
  protein_g   DECIMAL(5,1) NOT NULL DEFAULT 0,
  carbs_g     DECIMAL(5,1) NOT NULL DEFAULT 0,
  fat_g       DECIMAL(5,1) NOT NULL DEFAULT 0,
  created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_user_date (user_id, record_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS body_metric (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id      BIGINT NOT NULL,
  record_date  DATE NOT NULL,
  weight_kg    DECIMAL(5,1),
  body_fat_pct DECIMAL(4,1) NULL,
  created_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_user_date (user_id, record_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS post (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id    BIGINT NOT NULL,
  content    TEXT,
  images     JSON NULL,
  like_count INT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS post_like (
  post_id    BIGINT NOT NULL,
  user_id    BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (post_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ===== Agent 自有表（Python 直连）=====

CREATE TABLE IF NOT EXISTS agent_conversation (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id    BIGINT NOT NULL,
  title      VARCHAR(100),
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  INDEX idx_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS agent_message (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  conversation_id BIGINT NOT NULL,
  role            VARCHAR(20) NOT NULL,
  content         TEXT,
  agent_name      VARCHAR(50) NULL,
  tool_calls      JSON NULL,
  tokens_in       INT NULL,
  tokens_out      INT NULL,
  created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_conv (conversation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS agent_memory (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id           BIGINT NOT NULL,
  memory_type       VARCHAR(30) NOT NULL,
  content           VARCHAR(500) NOT NULL,
  importance        TINYINT NOT NULL DEFAULT 3,
  source_message_id BIGINT NULL,
  created_at        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS llm_call_log (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id           BIGINT NULL,
  conversation_id   BIGINT NULL,
  agent_name        VARCHAR(50),
  model             VARCHAR(50),
  prompt_tokens     INT,
  completion_tokens INT,
  latency_ms        INT,
  tool_calls        JSON NULL,
  success           TINYINT NOT NULL DEFAULT 1,
  error_msg         VARCHAR(500) NULL,
  created_at        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
