package com.stockflow.organization.controller;

import com.stockflow.organization.dto.CreateOrganizationRequest;
import com.stockflow.organization.dto.OrganizationResponse;
import com.stockflow.organization.dto.UpdateOrganizationRequest;
import com.stockflow.organization.service.OrganizationService;
import com.stockflow.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/organizations")
@RequiredArgsConstructor
@Tag(name = "Organizations", description = "Multi-tenant organization management and settings")
public class OrganizationController {

    private final OrganizationService organizationService;

    @GetMapping
    @Operation(summary = "List active organizations for the authenticated user")
    public ResponseEntity<List<OrganizationResponse>> listMyOrganizations(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(organizationService.listUserOrganizations(principal));
    }

    @PostMapping
    @Operation(summary = "Create a new organization with the current user as owner")
    public ResponseEntity<OrganizationResponse> createOrganization(
            @Valid @RequestBody CreateOrganizationRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(organizationService.createOrganization(request, principal));
    }

    @GetMapping("/current")
    @Operation(summary = "Get active organization details")
    public ResponseEntity<OrganizationResponse> getCurrentOrganization(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(organizationService.getCurrentOrganization(principal));
    }

    @PutMapping("/current")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    @Operation(summary = "Update active organization settings")
    public ResponseEntity<OrganizationResponse> updateCurrentOrganization(
            @Valid @RequestBody UpdateOrganizationRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(organizationService.updateCurrentOrganization(request, principal));
    }
}
