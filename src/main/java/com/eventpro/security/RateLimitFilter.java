package com.eventpro.security;

import com.eventpro.config.RateLimitProperties;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;

@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {
    private static final String LOGIN_PATH = "/api/v1/auth/login";
    private static final String REFRESH_PATH = "/api/v1/auth/refresh";
    private static final String REGISTER_PATH = "/api/v1/auth/register";
    private static final String TOO_MANY_REQUESTS =
            "Too many requests, please retry later";

    private final RateLimitProperties properties;
    private final SecurityErrorResponseWriter errorResponseWriter;
    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .maximumSize(100_000)
            .expireAfterAccess(Duration.ofHours(1))
            .build();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Policy policy = policyFor(request);
        if (policy == null) {
            chain.doFilter(request, response);
            return;
        }

        String key = policy.name() + "|" + request.getRemoteAddr();
        Bucket bucket = this.buckets.get(key, ignored -> newBucket(policy));
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            chain.doFilter(request, response);
            return;
        }

        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds(probe)));
        this.errorResponseWriter.write(request, response, HttpStatus.TOO_MANY_REQUESTS, TOO_MANY_REQUESTS);
    }

    private Policy policyFor(HttpServletRequest request) {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            return null;
        }

        String path = request.getRequestURI().substring(request.getContextPath().length());
        RateLimitProperties.Policy policy = switch (path) {
            case LOGIN_PATH -> this.properties.login();
            case REFRESH_PATH -> this.properties.refresh();
            case REGISTER_PATH -> this.properties.register();
            default -> null;
        };
        if (policy == null) {
            return null;
        }

        String name = path.substring(path.lastIndexOf('/') + 1);
        return new Policy(name, policy);
    }

    private static Bucket newBucket(Policy policy) {
        RateLimitProperties.Policy limit = policy.limit();
        return Bucket.builder()
                .addLimit(bandwidth -> bandwidth
                        .capacity(limit.limit())
                        .refillGreedy(limit.limit(), limit.window()))
                .build();
    }

    private static long retryAfterSeconds(ConsumptionProbe probe) {
        long nanos = probe.getNanosToWaitForRefill();
        long seconds = nanos / 1_000_000_000L;
        if (nanos % 1_000_000_000L != 0) {
            seconds++;
        }
        return Math.max(1, seconds);
    }

    private record Policy(String name, RateLimitProperties.Policy limit) {
    }
}
