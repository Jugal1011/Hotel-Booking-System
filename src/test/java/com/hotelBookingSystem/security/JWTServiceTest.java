package com.hotelBookingSystem.security;

import com.hotelBookingSystem.entity.User;
import com.hotelBookingSystem.enums.Role;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JWTServiceTest {

    private JWTService jwtService;
    private User user;

    @BeforeEach
    void setUp() {
        jwtService = new JWTService();
        ReflectionTestUtils.setField(jwtService, "jwtSecretKey", "test-secret-key-at-least-256-bits-long-for-hmac-sha-256-signing");
        ReflectionTestUtils.setField(jwtService, "accessTokenExpiration", 60000L);

        user = new User();
        user.setId(42L);
        user.setEmail("guest@example.com");
        user.setRoles(Set.of(Role.GUEST));
    }

    @Test
    void generateAndParseAccessToken_returnsUserId() {
        String token = jwtService.generateAccessToken(user);

        assertThat(token).isNotBlank();
        assertThat(jwtService.getUserIdFromToken(token)).isEqualTo(42L);
    }

    @Test
    void generateAndParseRefreshToken_returnsUserId() {
        String token = jwtService.generateRefreshToken(user);

        assertThat(token).isNotBlank();
        assertThat(jwtService.getUserIdFromToken(token)).isEqualTo(42L);
    }

    @Test
    void getUserIdFromToken_expiredToken_throwsJwtException() {
        ReflectionTestUtils.setField(jwtService, "accessTokenExpiration", -1000L);
        String expiredToken = jwtService.generateAccessToken(user);

        assertThatThrownBy(() -> jwtService.getUserIdFromToken(expiredToken))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void getUserIdFromToken_tamperedToken_throwsJwtException() {
        String token = jwtService.generateAccessToken(user) + "tampered";

        assertThatThrownBy(() -> jwtService.getUserIdFromToken(token))
                .isInstanceOf(JwtException.class);
    }
}
