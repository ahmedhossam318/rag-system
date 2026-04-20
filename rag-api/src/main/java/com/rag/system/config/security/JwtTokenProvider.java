package com.rag.system.config.security;

import com.rag.system.config.JwtProperties;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;

/**
 * JWT token creation and validation using jjwt 0.12.x HMAC-SHA256.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtTokenProvider {

    private final JwtProperties jwtProperties;

    /**
     * Generate a signed JWT for the given subject.
     *
     * @param subject the principal (typically userId or email)
     * @param claims  additional claims to embed (role, tenantId, etc.)
     * @return compact JWT string
     */
    public String generateToken(String subject, Map<String, Object> claims) {
        Date now    = new Date();
        Date expiry = new Date(now.getTime() + jwtProperties.getExpiry().toMillis());

        return Jwts.builder()
                .issuer(jwtProperties.getIssuer())
                .subject(subject)
                .claims(claims)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(signingKey(), Jwts.SIG.HS256)
                .compact();
    }

    /**
     * Parse and validate a JWT, returning its claims.
     *
     * @param token compact JWT string
     * @return parsed Claims
     * @throws JwtException if the token is invalid or expired
     */
    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(signingKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * Check whether a token is well-formed, correctly signed, and not expired.
     *
     * @param token compact JWT string
     * @return true if valid
     */
    public boolean isValid(String token) {
        try {
            parseToken(token);
            return true;
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Invalid JWT: {}", ex.getMessage());
            return false;
        }
    }

    /** Extract the subject (userId) from a token without throwing on expiry. */
    public String getSubject(String token) {
        return parseToken(token).getSubject();
    }

    private SecretKey signingKey() {
        byte[] keyBytes = jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8);
        // jjwt requires at least 256 bits (32 bytes) for HS256
        if (keyBytes.length < 32) {
            throw new IllegalStateException(
                    "jwt.secret must be at least 32 characters for HMAC-SHA256");
        }
        return Keys.hmacShaKeyFor(keyBytes);
    }
}
