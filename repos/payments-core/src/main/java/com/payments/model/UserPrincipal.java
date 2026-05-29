package com.payments.model;

import java.util.List;

public class UserPrincipal {

    private final String userId;
    private final String email;
    private final List<String> roles;

    public UserPrincipal(String userId, String email, List<String> roles) {
        this.userId = userId;
        this.email = email;
        this.roles = roles;
    }

    public String getUserId() { return userId; }
    public String getEmail() { return email; }
    public List<String> getRoles() { return roles; }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    @Override
    public String toString() {
        return "UserPrincipal{userId='" + userId + "', email='" + email + "'}";
    }
}
