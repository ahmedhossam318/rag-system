package com.rag.system.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * JWT configuration bound from application.yml.
 *
 * yml:
 *   jwt:
 *     secret: ${JWT_SECRET}
 *     expiry: 24h
 *     issuer: rag-system
 */
@Component
@ConfigurationProperties(prefix = "jwt")
public class JwtProperties {

    private String secret = "change-me-in-production-use-256-bit-key";
    private Duration expiry = Duration.ofHours(24);
    private String issuer = "rag-system";

    public String getSecret() { return secret; }
    public void setSecret(String secret) { this.secret = secret; }

    public Duration getExpiry() { return expiry; }
    public void setExpiry(Duration expiry) { this.expiry = expiry; }

    public String getIssuer() { return issuer; }
    public void setIssuer(String issuer) { this.issuer = issuer; }
}
