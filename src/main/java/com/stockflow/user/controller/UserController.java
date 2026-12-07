package com.stockflow.user.controller;

import com.stockflow.auth.dto.UserSummary;
import com.stockflow.common.dto.PageResponse;
import com.stockflow.organization.entity.MembershipStatus;
import com.stockflow.organization.entity.Role;
import com.stockflow.security.UserPrincipal;
import com.stockflow.user.dto.AddMemberRequest;
import com.stockflow.user.dto.ChangePasswordRequest;
import com.stockflow.user.dto.MemberResponse;
import com.stockflow.user.dto.UpdateMemberRequest;
import com.stockflow.user.dto.UpdateProfileRequest;
import com.stockflow.user.service.UserManagementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Tag(name = "Users & Memberships", description = "Organization team members, role assignments, and user profile")
public class UserController {

    private final UserManagementService userManagementService;

    @GetMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "List members in the active organization")
    public ResponseEntity<PageResponse<MemberResponse>> listMembers(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) MembershipStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(userManagementService.listMembers(search, role, status, pageable));
    }

    @GetMapping("/{membershipId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "Get a single organization member by membership ID")
    public ResponseEntity<MemberResponse> getMember(@PathVariable UUID membershipId) {
        return ResponseEntity.ok(userManagementService.getMember(membershipId));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    @Operation(summary = "Add an existing user or create a new user in the active organization")
    public ResponseEntity<MemberResponse> addMember(
            @Valid @RequestBody AddMemberRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(userManagementService.addMember(request, principal));
    }

    @PatchMapping("/{membershipId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    @Operation(summary = "Update a member's role or membership status")
    public ResponseEntity<MemberResponse> updateMember(
            @PathVariable UUID membershipId,
            @Valid @RequestBody UpdateMemberRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(userManagementService.updateMember(membershipId, request, principal));
    }

    @DeleteMapping("/{membershipId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    @Operation(summary = "Remove a member from the active organization")
    public ResponseEntity<Void> removeMember(
            @PathVariable UUID membershipId,
            @AuthenticationPrincipal UserPrincipal principal) {
        userManagementService.removeMember(membershipId, principal);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/me")
    @Operation(summary = "Update authenticated user's profile details")
    public ResponseEntity<UserSummary> updateMyProfile(
            @Valid @RequestBody UpdateProfileRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(userManagementService.updateMyProfile(request, principal));
    }

    @PutMapping("/me/password")
    @Operation(summary = "Change authenticated user's password")
    public ResponseEntity<Void> changeMyPassword(
            @Valid @RequestBody ChangePasswordRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        userManagementService.changeMyPassword(request, principal);
        return ResponseEntity.noContent().build();
    }
}
