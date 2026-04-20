package com.rag.system.config;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.codec.ByteArrayCodec;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.function.Supplier;

/**
 * Rate limiting with Bucket4j + Redis (Lettuce CAS-based distributed buckets).
 *
 * Default: 60 requests/minute per authenticated subject (or IP for anonymous).
 * Exceeding the limit returns HTTP 429 Too Many Requests.
 *
 * Each user gets their own bucket stored in Redis under "rate:{subject}".
 * Uses Compare-And-Swap (CAS) for thread-safe distributed rate limiting.
 */
@Slf4j
@Configuration
public class RateLimitingConfig {

    @Value("${rate-limiting.requests-per-minute:60}")
    private int requestsPerMinute;

    @Value("${spring.data.redis.host:localhost}")
    private String redisHost;

    @Value("${spring.data.redis.port:6379}")
    private int redisPort;

    @Value("${spring.data.redis.password:}")
    private String redisPassword;

    @Bean
    public ProxyManager<byte[]> bucketProxyManager() {
        String redisUri = redisPassword != null && !redisPassword.isBlank()
                ? "redis://:" + redisPassword + "@" + redisHost + ":" + redisPort
                : "redis://" + redisHost + ":" + redisPort;

        RedisClient redisClient = RedisClient.create(redisUri);
        StatefulRedisConnection<byte[], byte[]> connection =
                redisClient.connect(ByteArrayCodec.INSTANCE);

        return LettuceBasedProxyManager.builderFor(connection)
                .build();
    }

    @Bean
    public Supplier<BucketConfiguration> bucketConfiguration() {
        return () -> BucketConfiguration.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(requestsPerMinute)
                        .refillGreedy(requestsPerMinute, Duration.ofMinutes(1))
                        .build())
                .build();
    }

    /**
     * Servlet filter that enforces per-user rate limits.
     * Applies only to /api/v1/** endpoints.
     */
    @Slf4j
    @Component
    public static class RateLimitingFilter extends OncePerRequestFilter {

        private final ProxyManager<byte[]> proxyManager;
        private final Supplier<BucketConfiguration> bucketConfig;

        public RateLimitingFilter(ProxyManager<byte[]> proxyManager,
                                  Supplier<BucketConfiguration> bucketConfig) {
            this.proxyManager = proxyManager;
            this.bucketConfig = bucketConfig;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request,
                                        HttpServletResponse response,
                                        FilterChain filterChain)
                throws ServletException, IOException {

            if (!request.getRequestURI().startsWith("/api/v1/")) {
                filterChain.doFilter(request, response);
                return;
            }

            String bucketKey = resolveBucketKey(request);
            byte[] keyBytes  = bucketKey.getBytes();

            var bucket = proxyManager.builder()
                    .build(keyBytes, bucketConfig);

            if (bucket.tryConsume(1)) {
                filterChain.doFilter(request, response);
            } else {
                log.warn("Rate limit exceeded — key={}", bucketKey);
                response.setStatus(HttpServletResponse.SC_TOO_MANY_REQUESTS);  // 429
                response.setContentType("application/json");
                response.getWriter().write(
                        "{\"error\":\"Too Many Requests\",\"message\":\"Rate limit exceeded. Retry after 1 minute.\"}");
            }
        }

        private String resolveBucketKey(HttpServletRequest request) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.isAuthenticated()
                    && !"anonymousUser".equals(auth.getPrincipal())) {
                return "rate:" + auth.getPrincipal();
            }
            // Fall back to IP address for unauthenticated requests
            String ip = request.getHeader("X-Forwarded-For");
            if (ip == null || ip.isBlank()) ip = request.getRemoteAddr();
            return "rate:ip:" + ip;
        }

        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
            // Skip rate limiting for health checks and swagger
            String uri = request.getRequestURI();
            return uri.startsWith("/actuator")
                    || uri.startsWith("/swagger-ui")
                    || uri.startsWith("/v3/api-docs");
        }
    }
}
