package com.stockflow.user.dto;

import com.stockflow.organization.entity.Membership;
import com.stockflow.organization.entity.MembershipStatus;
import com.stockflow.organization.entity.Role;
import com.stockflow.user.entity.User;

import java.time.Instant;
import java.util.UUID;

public record MemberResponse(
        UUID membershipId,
        UUID userId,
        String email,
        String fullName,
        String phone,
        Role role,
        MembershipStatus status,
        boolean userActive,
        Instant lastLoginAt,
        Instant joinedAt,
        Instant updatedAt
) {
    public static MemberResponse from(Membership membership) {
        User user = membership.getUser();
        return new MemberResponse(
                membership.getId(),
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getPhone(),
                membership.getRole(),
                membership.getStatus(),
                user.isActive(),
                user.getLastLoginAt(),
                membership.getCreatedAt(),
                membership.getUpdatedAt()
        );
    }
}
