-- V3: Conversations table
-- Tracks active chat sessions and their last activity time.
-- Used for session cleanup and multi-tenancy audit.

CREATE TABLE conversations (
    id          UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id  VARCHAR(200) NOT NULL UNIQUE,
    tenant_id   VARCHAR(100) NOT NULL,
    user_id     VARCHAR(200),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_active TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_conversations_tenant      ON conversations (tenant_id);
CREATE INDEX idx_conversations_user        ON conversations (user_id);
CREATE INDEX idx_conversations_last_active ON conversations (last_active DESC);

-- V3b: Conversation messages (optional persistence — LangChain4j stores in Redis by default)
CREATE TABLE conversation_messages (
    id              UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id UUID        NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    role            VARCHAR(20) NOT NULL CHECK (role IN ('USER', 'ASSISTANT', 'SYSTEM')),
    content         TEXT        NOT NULL,
    token_count     INTEGER,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_messages_conversation ON conversation_messages (conversation_id, created_at);
