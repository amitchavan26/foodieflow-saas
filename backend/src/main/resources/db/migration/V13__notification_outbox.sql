CREATE TABLE IF NOT EXISTS notification_outbox (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id VARCHAR(120) NOT NULL,
    recipient_user_id UUID NOT NULL REFERENCES users(id),
    channel VARCHAR(20) NOT NULL,
    type VARCHAR(60) NOT NULL,
    title VARCHAR(200) NOT NULL,
    body VARCHAR(1000) NOT NULL,
    status VARCHAR(20) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_error VARCHAR(500),
    read_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    sent_at TIMESTAMPTZ,
    CONSTRAINT uq_notification_outbox_idempotency UNIQUE (event_id, channel, recipient_user_id)
);

CREATE INDEX IF NOT EXISTS idx_notification_outbox_recipient_read_created
    ON notification_outbox (recipient_user_id, read_at, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_notification_outbox_status_next_attempt
    ON notification_outbox (status, next_attempt_at);
