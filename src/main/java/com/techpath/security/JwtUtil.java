package com.techpath.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import javax.crypto.SecretKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class JwtUtil {

    private final SecretKey key;

    public JwtUtil(@Value("${techpath.jwt-secret}") String secret) {
        key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
    }

    public String generateToken(long userId) {
        Instant now = Instant.now();
        return Jwts.builder()
            .subject(Long.toString(userId))
            .issuedAt(Date.from(now))
            .expiration(Date.from(now.plus(Duration.ofHours(24))))
            .signWith(key, Jwts.SIG.HS256)
            .compact();
    }

    public long validateToken(String token) {
        long id = Long.parseLong(Jwts.parser().verifyWith(key).build()
            .parseSignedClaims(token).getPayload().getSubject());
        if (id < 1) {
            throw new IllegalArgumentException("Invalid subject");
        }
        return id;
    }
}
