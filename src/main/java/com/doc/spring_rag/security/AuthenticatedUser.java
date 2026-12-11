package com.doc.spring_rag.security;

import com.doc.spring_rag.user.UserRole;

import java.util.UUID;

public record AuthenticatedUser(
    UUID userId,
    String email,
    UserRole role
) {
}