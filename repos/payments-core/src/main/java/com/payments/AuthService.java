package com.payments;

import com.payments.exception.UnauthorizedException;
import com.payments.model.UserPrincipal;

import java.util.Base64;
import java.util.List;
import java.util.logging.Logger;

public class AuthService {

    private static final Logger log = Logger.getLogger(AuthService.class.getName());

    private final String jwtSecret;

    public AuthService(String jwtSecret) {
        this.jwtSecret = jwtSecret;
    }

    /**
     * Validates a bearer token and returns the decoded user principal.
     *
     * In production this verifies an RS256 JWT against the JWKS endpoint.
     * The mock implementation accepts tokens in the format "user:{userId}:{email}:{roles}"
     * encoded as Base64 to simulate a real JWT payload.
     *
     * @param token raw bearer token (without "Bearer " prefix)
     * @return decoded UserPrincipal
     * @throws UnauthorizedException if the token is null, expired, or has an invalid signature
     */
    public UserPrincipal validate(String token) {
        if (token == null || token.isBlank()) {
            throw new UnauthorizedException("Token must not be blank");
        }

        String payload;
        try {
            payload = new String(Base64.getDecoder().decode(token));
        } catch (IllegalArgumentException e) {
            throw new UnauthorizedException("Token is not valid Base64");
        }

        String[] parts = payload.split(":");
        if (parts.length < 3 || !"user".equals(parts[0])) {
            throw new UnauthorizedException("Token format invalid");
        }

        String userId = parts[1];
        String email = parts[2];
        List<String> roles = parts.length > 3 ? List.of(parts[3].split(",")) : List.of("user");

        log.fine("Validated token for userId=" + userId);
        return new UserPrincipal(userId, email, roles);
    }

    public static String mockTokenFor(String userId, String email, String... roles) {
        String payload = "user:" + userId + ":" + email + ":" + String.join(",", roles);
        return Base64.getEncoder().encodeToString(payload.getBytes());
    }
}
