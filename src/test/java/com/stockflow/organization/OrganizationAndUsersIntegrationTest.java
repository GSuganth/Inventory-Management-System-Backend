package com.stockflow.organization;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockflow.auth.dto.LoginRequest;
import com.stockflow.auth.dto.RegisterRequest;
import com.stockflow.organization.dto.CreateOrganizationRequest;
import com.stockflow.organization.dto.UpdateOrganizationRequest;
import com.stockflow.organization.entity.MembershipStatus;
import com.stockflow.organization.entity.Role;
import com.stockflow.support.TestDatabaseCleaner;
import com.stockflow.user.dto.AddMemberRequest;
import com.stockflow.user.dto.ChangePasswordRequest;
import com.stockflow.user.dto.UpdateMemberRequest;
import com.stockflow.user.dto.UpdateProfileRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrganizationAndUsersIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TestDatabaseCleaner databaseCleaner;

    @BeforeEach
    void cleanDatabase() {
        databaseCleaner.cleanAll();
    }

    @Test
    void organizationLifecycle_and_rbac_workWithTenantIsolation() throws Exception {
        String ownerToken = registerAndGetToken("Owner One", "owner1@stockflow.io", "Acme Corp");
        String otherOrgOwnerToken = registerAndGetToken("Owner Two", "owner2@stockflow.io", "Beta Logistics");

        // Owner can get and update current organization
        mockMvc.perform(get("/api/v1/organizations/current")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Acme Corp"))
                .andExpect(jsonPath("$.myRole").value("OWNER"));

        mockMvc.perform(put("/api/v1/organizations/current")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateOrganizationRequest("Acme Global", "INR", "Asia/Kolkata"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Acme Global"))
                .andExpect(jsonPath("$.baseCurrency").value("INR"));

        // Owner can create a second organization and list organizations
        mockMvc.perform(post("/api/v1/organizations")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateOrganizationRequest("Acme Europe", "EUR", "Europe/Berlin"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Acme Europe"))
                .andExpect(jsonPath("$.myRole").value("OWNER"));

        mockMvc.perform(get("/api/v1/organizations")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // Roles endpoint returns all 5 roles
        mockMvc.perform(get("/api/v1/roles")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));

        // Owner adds an ADMIN and a STAFF user
        MvcResult adminAddResult = mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddMemberRequest(
                                "admin@stockflow.io", "Admin User", "+15550100", "AdminPass123!", Role.ADMIN))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();

        UUID adminMembershipId = UUID.fromString(
                objectMapper.readTree(adminAddResult.getResponse().getContentAsString()).get("membershipId").asText());

        MvcResult staffAddResult = mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddMemberRequest(
                                "staff@stockflow.io", "Staff User", null, "StaffPass123!", Role.STAFF))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("STAFF"))
                .andReturn();

        UUID staffMembershipId = UUID.fromString(
                objectMapper.readTree(staffAddResult.getResponse().getContentAsString()).get("membershipId").asText());

        // Duplicate user in same org fails with 409
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddMemberRequest(
                                "staff@stockflow.io", null, null, null, Role.VIEWER))))
                .andExpect(status().isConflict());

        // Login as ADMIN
        String adminToken = loginAndGetToken("admin@stockflow.io", "AdminPass123!");
        String staffToken = loginAndGetToken("staff@stockflow.io", "StaffPass123!");

        // STAFF cannot list members or update organization settings
        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/organizations/current")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateOrganizationRequest("Hacked Name", "USD", "UTC"))))
                .andExpect(status().isForbidden());

        // ADMIN cannot invite an OWNER
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddMemberRequest(
                                "newowner@stockflow.io", "Sneaky Owner", null, "Pass12345!", Role.OWNER))))
                .andExpect(status().isForbidden());

        // ADMIN cannot modify themselves
        mockMvc.perform(patch("/api/v1/users/" + adminMembershipId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateMemberRequest(Role.VIEWER, null))))
                .andExpect(status().isForbidden());

        // Cross-tenant isolation: owner of Beta Logistics cannot view or modify Acme member
        mockMvc.perform(get("/api/v1/users/" + staffMembershipId)
                        .header("Authorization", "Bearer " + otherOrgOwnerToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/users/" + staffMembershipId)
                        .header("Authorization", "Bearer " + otherOrgOwnerToken))
                .andExpect(status().isNotFound());

        // ADMIN promotes STAFF to MANAGER and then suspends them
        mockMvc.perform(patch("/api/v1/users/" + staffMembershipId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateMemberRequest(Role.MANAGER, MembershipStatus.SUSPENDED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        // Suspended member's existing JWT is rejected immediately
        mockMvc.perform(get("/api/v1/organizations/current")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isUnauthorized());

        // Owner cannot demote the last active OWNER
        UUID ownerMembershipId = findMembershipIdForEmail(ownerToken, "owner1@stockflow.io");
        mockMvc.perform(delete("/api/v1/users/" + ownerMembershipId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isForbidden());

        // Profile and password update
        mockMvc.perform(put("/api/v1/users/me")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateProfileRequest("Admin Updated", "+19998887777"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Admin Updated"));

        mockMvc.perform(put("/api/v1/users/me/password")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChangePasswordRequest("AdminPass123!", "NewAdminPass123!"))))
                .andExpect(status().isNoContent());

        // Audit logs contain recorded events for OWNER
        mockMvc.perform(get("/api/v1/audit-logs")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").isNumber());
    }

    private UUID findMembershipIdForEmail(String token, String email) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/users")
                        .param("search", email)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(json.get("content").get(0).get("membershipId").asText());
    }

    private String registerAndGetToken(String fullName, String email, String orgName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(
                                fullName, email, "StrongPass123!", orgName, "USD", "UTC"))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String loginAndGetToken(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(email, password, null))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }
}
