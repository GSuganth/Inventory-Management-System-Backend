package com.stockflow.auth.dto;

import java.util.List;

public record AuthResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresInSeconds,
        UserSummary user,
        OrganizationMembershipSummary activeOrganization,
        List<OrganizationMembershipSummary> organizations
) {
}
