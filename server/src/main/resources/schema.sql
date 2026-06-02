CREATE TABLE IF NOT EXISTS users (
    id TEXT PRIMARY KEY,
    google_subject TEXT NOT NULL UNIQUE,
    email TEXT NOT NULL,
    name TEXT,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS categories (
    id TEXT PRIMARY KEY,
    user_id TEXT NOT NULL,
    name TEXT NOT NULL,
    sort_order INTEGER NOT NULL,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    server_updated_at TEXT NOT NULL DEFAULT '1970-01-01T00:00:00.000000000Z',
    deleted_at TEXT,
    UNIQUE(user_id, name),
    FOREIGN KEY(user_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS todos (
    id TEXT PRIMARY KEY,
    user_id TEXT NOT NULL,
    title TEXT NOT NULL,
    description TEXT NOT NULL,
    category_id TEXT,
    start_date TEXT NOT NULL,
    end_date TEXT NOT NULL,
    is_completed INTEGER NOT NULL,
    recurring_template_id TEXT,
    recurring_occurrence_date TEXT,
    display_policy TEXT NOT NULL DEFAULT 'DATE_RANGE',
    status TEXT NOT NULL DEFAULT 'ACTIVE',
    priority TEXT NOT NULL DEFAULT 'NORMAL',
    original_text TEXT,
    recurrence_rule TEXT,
    reminder_rule TEXT,
    completion_mode TEXT NOT NULL DEFAULT 'CHECK',
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    server_updated_at TEXT NOT NULL DEFAULT '1970-01-01T00:00:00.000000000Z',
    deleted_at TEXT,
    FOREIGN KEY(user_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS recurring_templates (
    id TEXT PRIMARY KEY,
    user_id TEXT NOT NULL,
    title TEXT NOT NULL,
    description TEXT NOT NULL,
    category_id TEXT,
    repeat_start_date TEXT NOT NULL,
    repeat_end_date TEXT NOT NULL,
    repeat_type TEXT NOT NULL,
    weekly_days TEXT NOT NULL,
    monthly_day INTEGER NOT NULL,
    period_length_days INTEGER NOT NULL,
    last_generated_until TEXT,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    server_updated_at TEXT NOT NULL DEFAULT '1970-01-01T00:00:00.000000000Z',
    deleted_at TEXT,
    FOREIGN KEY(user_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS idempotency_keys (
    user_id TEXT NOT NULL,
    endpoint TEXT NOT NULL,
    idempotency_key TEXT NOT NULL,
    resource_type TEXT NOT NULL,
    resource_id TEXT NOT NULL,
    created_at TEXT NOT NULL,
    PRIMARY KEY(user_id, endpoint, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_categories_user_server_updated_at
    ON categories(user_id, server_updated_at);

CREATE INDEX IF NOT EXISTS idx_todos_user_server_updated_at
    ON todos(user_id, server_updated_at);

CREATE INDEX IF NOT EXISTS idx_todos_user_dates
    ON todos(user_id, start_date, end_date);

CREATE INDEX IF NOT EXISTS idx_todos_user_category
    ON todos(user_id, category_id);

CREATE UNIQUE INDEX IF NOT EXISTS idx_todos_active_recurring_occurrence
    ON todos(user_id, recurring_template_id, recurring_occurrence_date)
    WHERE recurring_template_id IS NOT NULL
        AND recurring_occurrence_date IS NOT NULL
        AND deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_recurring_templates_user_server_updated_at
    ON recurring_templates(user_id, server_updated_at);

CREATE INDEX IF NOT EXISTS idx_recurring_templates_user_category
    ON recurring_templates(user_id, category_id);
