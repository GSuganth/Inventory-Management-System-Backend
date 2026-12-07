package com.stockflow.user.dto;

import com.stockflow.organization.entity.MembershipStatus;
import com.stockflow.organization.entity.Role;

public record UpdateMemberRequest(
        Role role,
        MembershipStatus status
) {
}
