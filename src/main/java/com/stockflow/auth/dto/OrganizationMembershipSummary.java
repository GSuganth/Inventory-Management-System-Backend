package com.stockflow.auth.dto;

import com.stockflow.organization.entity.Role;

import java.util.UUID;

public record OrganizationMembershipSummary(
        UUID organizationId,
        String name,
        String slug,
        String baseCurrency,
        String timezone,
        Role role
) {
}
