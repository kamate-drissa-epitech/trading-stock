package com.trading.apigateway.filter;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.crypto.SecretKey;


@Slf4j
@Component
public class JwtAuthFilter extends AbstractGatewayFilterFactory<JwtAuthFilter.Config> {

    @Value("${jwt.secret}")
    private String secretKey;

    public JwtAuthFilter() {
        super(Config.class);
    }

    @Override
    public GatewayFilter apply(Config config) {
        return (exchange, chain) -> {
            ServerHttpRequest request = exchange.getRequest();
            String path = request.getPath().toString();

            // Skip JWT for public endpoint

            if (isPublicEndpoint(path)){
                log.debug("Public endpoint - skipping JWT: {}", path);
                return chain.filter(exchange);
            }

            if (request.getHeaders().getFirst("Authorization") == null) {
                log.warn("Authorization header not present");
                return unauthorizeResponse(exchange, "Authorization header missing");
            }

            String authHeader = request.getHeaders().getFirst("Authorization");
            if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                log.warn("Authorization header not present");
                return unauthorizeResponse(exchange, "Authorization header missing");
            }

            String token = authHeader.substring(7);

            try {
                Claims claims = extractClaims(token);
                String userId = claims.get("userId", String.class);
                String email = claims.getSubject();
                log.debug("UserId {} email {}", userId, email);

                ServerHttpRequest modifiedRequest = request.
                        mutate()
                        .header("X-User-Id", userId)
                        .build();

                return chain.filter(exchange.mutate()
                        .request(modifiedRequest)
                        .build()
                );
            }catch (Exception e){
                log.warn("Invalid JWT Token: {}", e.getMessage());
                return unauthorizeResponse(exchange, "Invalid or expire token");
            }

        };

    }

    public static class Config {

    }

    private Claims extractClaims(String token) {
        return Jwts.parser()
                .verifyWith((SecretKey) getSigninKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private SecretKey getSigninKey() {
        byte[] keyBytes = Decoders.BASE64.decode(secretKey);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    private Mono<Void> unauthorizeResponse(ServerWebExchange exchange, String message) {
        log.warn("Unauthorized JWT Token: {}", message);
        exchange.getResponse()
                .setStatusCode(HttpStatus.UNAUTHORIZED);
        return exchange.getResponse().setComplete();

    }

    private boolean isPublicEndpoint(String path) {
        return path.contains("/register") ||
                path.contains("/login") ||
                path.contains("/health") ||
                path.contains("/ws");
    }

}
