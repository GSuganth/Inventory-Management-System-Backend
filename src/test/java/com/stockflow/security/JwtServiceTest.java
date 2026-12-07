package com.stockflow.security;

import com.stockflow.organization.entity.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties();
        properties.setSecret("test-jwt-secret-key-at-least-32-characters-long");
        properties.setAccessExpirationMs(60_000L);
        properties.setRefreshExpirationDays(7L);
        jwtService = new JwtService(properties);
        jwtService.init();
    }

    @Test
    void generateAndParseAccessToken_preservesClaims() {
        UUID userId = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();
        UserPrincipal principal = new UserPrincipal(
                userId,
                "alice@stockflow.io",
                "Alice Admin",
                "hashed",
                true,
                orgId,
                Role.OWNER
        );

        String token = jwtService.generateAccessToken(principal);
        Claims claims = jwtService.parseClaims(token);

        assertThat(jwtService.extractUserId(claims)).isEqualTo(userId);
        assertThat(jwtService.extractOrganizationId(claims)).isEqualTo(orgId);
        assertThat(jwtService.extractRole(claims)).isEqualTo(Role.OWNER);
        assertThat(claims.get("email", String.class)).isEqualTo("alice@stockflow.io");
    }

    @Test
    void parseClaims_rejectsTamperedToken() {
        UserPrincipal principal = new UserPrincipal(
                UUID.randomUUID(),
                "alice@stockflow.io",
                "Alice Admin",
                "hashed",
                true,
                UUID.randomUUID(),
                Role.ADMIN
        );
        String token = jwtService.generateAccessToken(principal);
        String tampered = token.substring(0, token.length() - 4) + "abcd";

        assertThatThrownBy(() -> jwtService.parseClaims(tampered))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void init_rejectsShortSecret() {
        JwtProperties properties = new JwtProperties();
        properties.setSecret("too-short");
        JwtService invalidService = new JwtService(properties);

        assertThatThrownBy(invalidService::init)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }
}
