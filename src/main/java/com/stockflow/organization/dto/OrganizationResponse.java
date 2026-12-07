package com.stockflow.organization.dto;

import com.stockflow.organization.entity.Organization;
import com.stockflow.organization.entity.Role;

import java.time.Instant;
import java.util.UUID;

public record OrganizationResponse(
        UUID id,
        String name,
        String slug,
        String baseCurrency,
        String timezone,
        boolean active,
        Role myRole,
        Instant createdAt,
        Instant updatedAt
) {
    public static OrganizationResponse from(Organization org, Role myRole) {
        return new OrganizationResponse(
                org.getId(),
                org.getName(),
                org.getSlug(),
                org.getBaseCurrency(),
                org.getTimezone(),
                org.isActive(),
                myRole,
                org.getCreatedAt(),
                org.getUpdatedAt()
        );
    }
}
