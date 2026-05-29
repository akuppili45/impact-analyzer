package com.payments;

import com.payments.exception.UnauthorizedException;
import com.payments.model.UserPrincipal;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuthServiceTest {

    private final AuthService auth = new AuthService("test-secret");

    @Test
    void validate_decodes_valid_token() {
        String token = AuthService.mockTokenFor("u-1", "alice@example.com", "admin", "user");
        UserPrincipal principal = auth.validate(token);
        assertEquals("u-1", principal.getUserId());
        assertEquals("alice@example.com", principal.getEmail());
        assertTrue(principal.hasRole("admin"));
    }

    @Test
    void validate_rejects_blank_token() {
        assertThrows(UnauthorizedException.class, () -> auth.validate(""));
    }

    @Test
    void validate_rejects_malformed_token() {
        assertThrows(UnauthorizedException.class, () -> auth.validate("not-base64!!!"));
    }
}
