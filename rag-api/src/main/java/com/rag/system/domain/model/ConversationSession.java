package com.rag.system.domain.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA entity representing a chat conversation session.
 * The session ID is the key used by LangChain4j's ChatMemoryProvider
 * to isolate per-user conversation history.
 * Maps to the "conversations" table (created by Flyway V3 migration).
 */
@Entity
@Table(name = "conversations", indexes = {
    @Index(name = "idx_conversations_tenant", columnList = "tenant_id"),
    @Index(name = "idx_conversations_user",   columnList = "user_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ConversationSession {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Unique conversation identifier — passed as @MemoryId to RagAssistant */
    @Column(name = "session_id", nullable = false, unique = true, length = 200)
    private String sessionId;

    @Column(name = "tenant_id", nullable = false, length = 100)
    private String tenantId;

    @Column(name = "user_id", length = 200)
    private String userId;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @Column(name = "last_active", nullable = false)
    @Builder.Default
    private Instant lastActive = Instant.now();

    public void touch() {
        this.lastActive = Instant.now();
    }
}
