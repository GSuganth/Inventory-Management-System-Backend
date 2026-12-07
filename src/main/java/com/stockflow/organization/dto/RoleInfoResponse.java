package com.stockflow.organization.dto;

import com.stockflow.organization.entity.Role;

import java.util.List;

public record RoleInfoResponse(
        Role role,
        String label,
        int hierarchyLevel,
        String description,
        List<String> permissions
) {
}
