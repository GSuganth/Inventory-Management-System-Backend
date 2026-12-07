package com.stockflow.organization.service;

import com.stockflow.audit.service.AuditService;
import com.stockflow.common.exception.ResourceNotFoundException;
import com.stockflow.common.util.SlugUtils;
import com.stockflow.organization.dto.CreateOrganizationRequest;
import com.stockflow.organization.dto.OrganizationResponse;
import com.stockflow.organization.dto.UpdateOrganizationRequest;
import com.stockflow.organization.entity.Membership;
import com.stockflow.organization.entity.MembershipStatus;
import com.stockflow.organization.entity.Organization;
import com.stockflow.organization.entity.Role;
import com.stockflow.organization.repository.MembershipRepository;
import com.stockflow.organization.repository.OrganizationRepository;
import com.stockflow.security.TenantContext;
import com.stockflow.security.UserPrincipal;
import com.stockflow.user.entity.User;
import com.stockflow.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrganizationService {

    private final OrganizationRepository organizationRepository;
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public List<OrganizationResponse> listUserOrganizations(UserPrincipal principal) {
        return membershipRepository
                .findAllByUserIdAndStatusOrderByCreatedAtAsc(principal.getUserId(), MembershipStatus.ACTIVE)
                .stream()
                .filter(m -> m.getOrganization().isActive())
                .map(m -> OrganizationResponse.from(m.getOrganization(), m.getRole()))
                .toList();
    }

    @Transactional(readOnly = true)
    public OrganizationResponse getCurrentOrganization(UserPrincipal principal) {
        UUID orgId = TenantContext.requireOrganizationId();
        Organization org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        return OrganizationResponse.from(org, principal.getRole());
    }

    @Transactional
    public OrganizationResponse updateCurrentOrganization(UpdateOrganizationRequest request, UserPrincipal principal) {
        UUID orgId = TenantContext.requireOrganizationId();
        Organization org = organizationRepository.findById(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

        String previousName = org.getName();
        String previousCurrency = org.getBaseCurrency();
        String previousTimezone = org.getTimezone();

        org.setName(request.name().trim());
        org.setBaseCurrency(request.baseCurrency().trim().toUpperCase(Locale.ROOT));
        org.setTimezone(request.timezone().trim());
        org = organizationRepository.save(org);

        auditService.record(
                "ORG_UPDATE",
                "ORGANIZATION",
                org.getId(),
                "Updated organization settings for " + org.getName(),
                Map.of(
                        "previousName", previousName,
                        "newName", org.getName(),
                        "previousCurrency", previousCurrency,
                        "newCurrency", org.getBaseCurrency(),
                        "previousTimezone", previousTimezone,
                        "newTimezone", org.getTimezone()
                )
        );
        return OrganizationResponse.from(org, principal.getRole());
    }

    @Transactional
    public OrganizationResponse createOrganization(CreateOrganizationRequest request, UserPrincipal principal) {
        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        Organization org = new Organization();
        org.setName(request.name().trim());
        org.setSlug(SlugUtils.generateUniqueSlug(request.name(), organizationRepository::existsBySlug));
        org.setBaseCurrency(
                request.baseCurrency() != null && !request.baseCurrency().isBlank()
                        ? request.baseCurrency().trim().toUpperCase(Locale.ROOT)
                        : "USD");
        org.setTimezone(
                request.timezone() != null && !request.timezone().isBlank()
                        ? request.timezone().trim()
                        : "UTC");
        org.setActive(true);
        org = organizationRepository.save(org);

        Membership membership = new Membership();
        membership.setOrganization(org);
        membership.setUser(user);
        membership.setRole(Role.OWNER);
        membership.setStatus(MembershipStatus.ACTIVE);
        membershipRepository.save(membership);

        auditService.recordForOrg(
                org.getId(),
                user.getId(),
                user.getEmail(),
                "CREATE",
                "ORGANIZATION",
                org.getId(),
                "Created organization " + org.getName(),
                Map.of("slug", org.getSlug())
        );
        return OrganizationResponse.from(org, Role.OWNER);
    }
}
