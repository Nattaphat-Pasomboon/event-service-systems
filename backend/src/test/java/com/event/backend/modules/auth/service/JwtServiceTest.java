package com.event.backend.modules.auth.service;

import com.event.backend.modules.user.entity.UserAccount;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "test-secret-key-that-is-at-least-32-bytes";

    private final JwtService jwtService = new JwtService(SECRET, 60_000);

    @Test
    void issuedTokenCarriesUserId() {
        UserAccount account = account();

        assertThat(jwtService.readUserId(jwtService.issue(account))).isEqualTo(account.getId());
    }

    @Test
    void rejectsExpiredToken() {
        String token = new JwtService(SECRET, -1_000).issue(account());

        assertThatThrownBy(() -> jwtService.readUserId(token))
                .isInstanceOf(ExpiredJwtException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() {
        String token = new JwtService("another-secret-key-that-is-at-least-32-bytes", 60_000).issue(account());

        assertThatThrownBy(() -> jwtService.readUserId(token))
                .isInstanceOf(SignatureException.class)
                .hasMessageContaining("signature");
    }

    private static UserAccount account() {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setRole(UserAccount.Role.VENDOR);
        return account;
    }
}
