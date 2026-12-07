package com.stockflow.user.service;

import com.stockflow.audit.service.AuditService;
import com.stockflow.auth.dto.UserSummary;
import com.stockflow.common.dto.PageResponse;
import com.stockflow.common.exception.BusinessException;
import com.stockflow.common.exception.ConflictException;
import com.stockflow.common.exception.ForbiddenException;
import com.stockflow.common.exception.ResourceNotFoundException;
import com.stockflow.organization.entity.Membership;
import com.stockflow.organization.entity.MembershipStatus;
import com.stockflow.organization.entity.Organization;
import com.stockflow.organization.entity.Role;
import com.stockflow.organization.repository.MembershipRepository;
import com.stockflow.organization.repository.OrganizationRepository;
import com.stockflow.security.TenantContext;
import com.stockflow.security.UserPrincipal;
import com.stockflow.user.dto.AddMemberRequest;
import com.stockflow.user.dto.ChangePasswordRequest;
import com.stockflow.user.dto.MemberResponse;
import com.stockflow.user.dto.UpdateMemberRequest;
import com.stockflow.user.dto.UpdateProfileRequest;
import com.stockflow.user.entity.User;
import com.stockflow.user.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserManagementService {

    private final MembershipRepository membershipRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PageResponse<MemberResponse> listMembers(
            String search, Role role, MembershipStatus status, Pageable pageable) {
        UUID orgId = TenantContext.requireOrganizationId();

        Specification<Membership> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organization").get("id"), orgId));

            if (role != null) {
                predicates.add(cb.equal(root.get("role"), role));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("user").get("email")), pattern),
                        cb.like(cb.lower(root.get("user").get("fullName")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<MemberResponse> page = membershipRepository.findAll(spec, pageable).map(MemberResponse::from);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public MemberResponse getMember(UUID membershipId) {
        UUID orgId = TenantContext.requireOrganizationId();
        Membership membership = membershipRepository.findByIdAndOrganizationId(membershipId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization member not found"));
        return MemberResponse.from(membership);
    }

    @Transactional
    public MemberResponse addMember(AddMemberRequest request, UserPrincipal principal) {
        UUID orgId = TenantContext.requireOrganizationId();
        assertCanManageRole(principal.getRole(), request.role(), "Only an organization owner can assign the OWNER role");

        Organization organization = organizationRepository.findById(orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);

        boolean createdNewUser = false;
        if (user == null) {
            if (request.fullName() == null || request.fullName().isBlank()) {
                throw new BusinessException("Full name is required when creating a new user account");
            }
            if (request.password() == null || request.password().isBlank()) {
                throw new BusinessException("Temporary password is required when creating a new user account");
            }
            user = new User();
            user.setEmail(normalizedEmail);
            user.setFullName(request.fullName().trim());
            user.setPhone(normalizeOptional(request.phone()));
            user.setPasswordHash(passwordEncoder.encode(request.password()));
            user.setActive(true);
            user = userRepository.save(user);
            createdNewUser = true;
        } else if (membershipRepository.existsByOrganizationIdAndUserId(orgId, user.getId())) {
            throw new ConflictException("This user is already a member of the organization");
        }

        Membership membership = new Membership();
        membership.setOrganization(organization);
        membership.setUser(user);
        membership.setRole(request.role());
        membership.setStatus(MembershipStatus.ACTIVE);
        membership = membershipRepository.save(membership);

        auditService.record(
                "MEMBER_ADD",
                "MEMBERSHIP",
                membership.getId(),
                "Added " + user.getEmail() + " as " + membership.getRole(),
                Map.of(
                        "memberUserId", user.getId().toString(),
                        "memberEmail", user.getEmail(),
                        "role", membership.getRole().name(),
                        "createdNewUser", createdNewUser
                )
        );
        return MemberResponse.from(membership);
    }

    @Transactional
    public MemberResponse updateMember(UUID membershipId, UpdateMemberRequest request, UserPrincipal principal) {
        if (request.role() == null && request.status() == null) {
            throw new BusinessException("Specify a new role or membership status to update");
        }

        UUID orgId = TenantContext.requireOrganizationId();
        Membership membership = membershipRepository.findByIdAndOrganizationId(membershipId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization member not found"));

        if (membership.getUser().getId().equals(principal.getUserId())) {
            throw new ForbiddenException("You cannot modify your own role or membership status");
        }

        assertCanManageRole(principal.getRole(), membership.getRole(), "Only an organization owner can modify another owner");

        Role nextRole = request.role() != null ? request.role() : membership.getRole();
        MembershipStatus nextStatus = request.status() != null ? request.status() : membership.getStatus();

        assertCanManageRole(principal.getRole(), nextRole, "Only an organization owner can assign the OWNER role");
        ensureNotLastActiveOwner(orgId, membership, nextRole, nextStatus);

        Role previousRole = membership.getRole();
        MembershipStatus previousStatus = membership.getStatus();

        membership.setRole(nextRole);
        membership.setStatus(nextStatus);
        membership = membershipRepository.save(membership);

        auditService.record(
                "MEMBER_UPDATE",
                "MEMBERSHIP",
                membership.getId(),
                "Updated membership for " + membership.getUser().getEmail()
                        + " (role: " + previousRole + " -> " + nextRole
                        + ", status: " + previousStatus + " -> " + nextStatus + ")",
                Map.of(
                        "memberEmail", membership.getUser().getEmail(),
                        "previousRole", previousRole.name(),
                        "newRole", nextRole.name(),
                        "previousStatus", previousStatus.name(),
                        "newStatus", nextStatus.name()
                )
        );
        return MemberResponse.from(membership);
    }

    @Transactional
    public void removeMember(UUID membershipId, UserPrincipal principal) {
        UUID orgId = TenantContext.requireOrganizationId();
        Membership membership = membershipRepository.findByIdAndOrganizationId(membershipId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization member not found"));

        if (membership.getUser().getId().equals(principal.getUserId())) {
            throw new ForbiddenException("You cannot remove yourself from the organization");
        }

        assertCanManageRole(principal.getRole(), membership.getRole(), "Only an organization owner can remove another owner");
        ensureNotLastActiveOwner(orgId, membership, null, null);

        String removedEmail = membership.getUser().getEmail();
        String removedRole = membership.getRole().name();
        membershipRepository.delete(membership);

        auditService.record(
                "MEMBER_REMOVE",
                "MEMBERSHIP",
                membershipId,
                "Removed " + removedEmail + " (" + removedRole + ") from organization",
                Map.of(
                        "memberEmail", removedEmail,
                        "previousRole", removedRole
                )
        );
    }

    @Transactional
    public UserSummary updateMyProfile(UpdateProfileRequest request, UserPrincipal principal) {
        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        user.setFullName(request.fullName().trim());
        user.setPhone(normalizeOptional(request.phone()));
        user = userRepository.save(user);

        if (TenantContext.getOrganizationId() != null) {
            auditService.record(
                    "PROFILE_UPDATE",
                    "USER",
                    user.getId(),
                    "Updated profile details for " + user.getEmail(),
                    Map.of("fullName", user.getFullName())
            );
        }
        return new UserSummary(user.getId(), user.getEmail(), user.getFullName(), user.getPhone());
    }

    @Transactional
    public void changeMyPassword(ChangePasswordRequest request, UserPrincipal principal) {
        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BusinessException("Current password is incorrect");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BusinessException("New password must be different from your current password");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);

        if (TenantContext.getOrganizationId() != null) {
            auditService.record(
                    "PASSWORD_CHANGE",
                    "USER",
                    user.getId(),
                    "Changed account password for " + user.getEmail(),
                    Map.of()
            );
        }
    }

    private void assertCanManageRole(Role actorRole, Role targetRole, String errorMessage) {
        if (targetRole == Role.OWNER && actorRole != Role.OWNER) {
            throw new ForbiddenException(errorMessage);
        }
    }

    private void ensureNotLastActiveOwner(
            UUID orgId, Membership currentMembership, Role nextRole, MembershipStatus nextStatus) {
        boolean isCurrentlyActiveOwner =
                currentMembership.getRole() == Role.OWNER && currentMembership.getStatus() == MembershipStatus.ACTIVE;
        boolean remainsActiveOwner = nextRole == Role.OWNER && nextStatus == MembershipStatus.ACTIVE;

        if (isCurrentlyActiveOwner && !remainsActiveOwner) {
            long activeOwners = membershipRepository.countByOrganizationIdAndRoleAndStatus(
                    orgId, Role.OWNER, MembershipStatus.ACTIVE);
            if (activeOwners <= 1) {
                throw new BusinessException("Organization must retain at least one active owner");
            }
        }
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
