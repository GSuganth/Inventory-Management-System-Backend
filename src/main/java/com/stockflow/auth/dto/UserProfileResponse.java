package com.stockflow.auth.dto;

import java.util.List;

public record UserProfileResponse(
        UserSummary user,
        OrganizationMembershipSummary activeOrganization,
        List<OrganizationMembershipSummary> organizations
) {
}
