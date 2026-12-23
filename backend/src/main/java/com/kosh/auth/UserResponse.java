package com.kosh.auth;

import com.kosh.user.Role;
import com.kosh.user.User;

/** What the API returns about a user. No passwordHash field exists, so it can't leak by accident. */
public record UserResponse(Long id, String fullName, String email, Role role) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getFullName(), user.getEmail(), user.getRole());
    }
}
