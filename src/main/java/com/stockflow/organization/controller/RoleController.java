package com.stockflow.organization.controller;

import com.stockflow.organization.dto.RoleInfoResponse;
import com.stockflow.organization.entity.Role;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/roles")
@Tag(name = "Roles", description = "Organization role definitions and RBAC capability matrix")
public class RoleController {

    private static final List<RoleInfoResponse> ROLES = List.of(
            new RoleInfoResponse(
                    Role.OWNER,
                    "Owner",
                    5,
                    "Full workspace authority including billing/organization settings, owner assignment, and audit access.",
                    List.of(
                            "Manage organization settings and create workspaces",
                            "Invite, promote, demote, suspend, and remove any member including Owners",
                            "View organization audit logs",
                            "Full catalog, warehouse, inventory, purchasing, and sales access"
                    )
            ),
            new RoleInfoResponse(
                    Role.ADMIN,
                    "Administrator",
                    4,
                    "Manages organization settings, team members (except Owners), and all operational modules.",
                    List.of(
                            "Update organization settings",
                            "Invite, manage, and remove Admin, Manager, Staff, and Viewer members",
                            "View organization audit logs",
                            "Full catalog, warehouse, inventory, purchasing, and sales access"
                    )
            ),
            new RoleInfoResponse(
                    Role.MANAGER,
                    "Manager",
                    3,
                    "Oversees day-to-day inventory, warehouses, suppliers, customers, and order approvals.",
                    List.of(
                            "View team directory",
                            "Manage products, categories, suppliers, customers, and warehouses",
                            "Approve and fulfill purchase and sales orders",
                            "Perform stock adjustments and transfers"
                    )
            ),
            new RoleInfoResponse(
                    Role.STAFF,
                    "Staff",
                    2,
                    "Executes warehouse operations, stock receipts, shipments, and order processing.",
                    List.of(
                            "View organization settings and personal profile",
                            "Receive purchase orders and fulfill sales orders",
                            "Record stock movements and cycle counts"
                    )
            ),
            new RoleInfoResponse(
                    Role.VIEWER,
                    "Viewer",
                    1,
                    "Read-only access to dashboards, inventory levels, products, and reports.",
                    List.of(
                            "View organization overview and personal profile",
                            "Read-only access to catalog, stock levels, and order history"
                    )
            )
    );

    @GetMapping
    @Operation(summary = "List available organization roles and their capabilities")
    public ResponseEntity<List<RoleInfoResponse>> listRoles() {
        return ResponseEntity.ok(ROLES);
    }
}
