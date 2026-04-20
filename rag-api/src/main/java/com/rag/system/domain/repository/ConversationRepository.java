package com.rag.system.domain.repository;

import com.rag.system.domain.model.ConversationSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ConversationRepository extends JpaRepository<ConversationSession, UUID> {

    Optional<ConversationSession> findBySessionId(String sessionId);

    List<ConversationSession> findByTenantIdOrderByLastActiveDesc(String tenantId);

    List<ConversationSession> findByLastActiveBefore(Instant cutoff);
}
