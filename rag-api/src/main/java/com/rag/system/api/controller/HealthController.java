package com.rag.system.api.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.actuate.health.HealthComponent;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/**
 * Lightweight health endpoint for load balancer probes and monitoring.
 *
 * GET /api/v1/health  — returns {"status":"UP","timestamp":"..."}
 *
 * For detailed component health (Qdrant, PostgreSQL, Redis),
 * use the Spring Actuator endpoint: GET /actuator/health
 */
@RestController
@RequestMapping("/api/v1/health")
@RequiredArgsConstructor
public class HealthController {

    private final HealthEndpoint healthEndpoint;

    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        HealthComponent health = healthEndpoint.health();
        Map<String, Object> response = Map.of(
                "status",    health.getStatus().getCode(),
                "timestamp", Instant.now()
        );
        return ResponseEntity.ok(response);
    }
}
