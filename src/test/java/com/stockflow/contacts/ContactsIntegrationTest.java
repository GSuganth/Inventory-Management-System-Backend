package com.stockflow.contacts;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockflow.auth.dto.LoginRequest;
import com.stockflow.auth.dto.RegisterRequest;
import com.stockflow.customer.dto.CreateCustomerRequest;
import com.stockflow.customer.dto.UpdateCustomerRequest;
import com.stockflow.organization.entity.Role;
import com.stockflow.supplier.dto.CreateSupplierRequest;
import com.stockflow.supplier.dto.UpdateSupplierRequest;
import com.stockflow.support.TestDatabaseCleaner;
import com.stockflow.user.dto.AddMemberRequest;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ContactsIntegrationTest {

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
    void suppliersAndCustomers_crudSearchRbacEmailUniquenessAndTenantIsolation() throws Exception {
        String orgAOwnerToken = registerAndGetToken("Owner A", "owner1@stockflow.io", "Alpha Co");
        String orgBOwnerToken = registerAndGetToken("Owner B", "owner2@stockflow.io", "Beta Co");

        addMember(orgAOwnerToken, "manager@stockflow.io", "Manager A", "ManagerPass123!", Role.MANAGER);
        addMember(orgAOwnerToken, "staff@stockflow.io", "Staff A", "StaffPass123!", Role.STAFF);
        String managerToken = loginAndGetToken("manager@stockflow.io", "ManagerPass123!");
        String staffToken = loginAndGetToken("staff@stockflow.io", "StaffPass123!");

        // Create Supplier in Org A
        MvcResult supResult = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateSupplierRequest(
                                "Global Hardware Supply",
                                "Alice Wong",
                                "orders@globalhw.com",
                                "+1-555-0199",
                                "100 Industrial Way",
                                "TAX-8899",
                                true
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Global Hardware Supply"))
                .andExpect(jsonPath("$.email").value("orders@globalhw.com"))
                .andReturn();

        UUID supplierId = UUID.fromString(
                objectMapper.readTree(supResult.getResponse().getContentAsString()).get("id").asText());

        // Duplicate supplier name or email in same org returns 409
        mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateSupplierRequest(
                                "global hardware supply",
                                "Bob",
                                "other@globalhw.com",
                                null,
                                null,
                                null,
                                true
                        ))))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateSupplierRequest(
                                "Different Supplier Name",
                                "Bob",
                                "ORDERS@GLOBALHW.COM",
                                null,
                                null,
                                null,
                                true
                        ))))
                .andExpect(status().isConflict());

        // Same supplier email/name in Org B succeeds (per-org uniqueness)
        mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + orgBOwnerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateSupplierRequest(
                                "Global Hardware Supply",
                                "Alice Wong",
                                "orders@globalhw.com",
                                null,
                                null,
                                null,
                                true
                        ))))
                .andExpect(status().isCreated());

        // Create Customer in Org A
        MvcResult custResult = mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateCustomerRequest(
                                "Retail Mart LLC",
                                "buyer@retailmart.com",
                                "+1-555-0244",
                                "500 Commerce St",
                                "502 Dock B",
                                true
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Retail Mart LLC"))
                .andReturn();

        UUID customerId = UUID.fromString(
                objectMapper.readTree(custResult.getResponse().getContentAsString()).get("id").asText());

        // Duplicate customer email in same org returns 409
        mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateCustomerRequest(
                                "Another Customer",
                                "BUYER@RETAILMART.COM",
                                null,
                                null,
                                null,
                                true
                        ))))
                .andExpect(status().isConflict());

        // Multiple customers without email are allowed
        mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateCustomerRequest(
                                "Walk-in Customer",
                                null,
                                "+1-555-0999",
                                null,
                                null,
                                true
                        ))))
                .andExpect(status().isCreated());

        // Search by phone / email / name works and STAFF can read but not delete
        mockMvc.perform(get("/api/v1/suppliers")
                        .param("search", "555-0199")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/v1/customers")
                        .param("search", "retailmart")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(delete("/api/v1/customers/" + customerId)
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isForbidden());

        // Cross-tenant isolation: Org B cannot read or mutate Org A records
        mockMvc.perform(get("/api/v1/suppliers/" + supplierId)
                        .header("Authorization", "Bearer " + orgBOwnerToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/customers/" + customerId)
                        .header("Authorization", "Bearer " + orgBOwnerToken))
                .andExpect(status().isNotFound());

        // Update and delete work for manager
        mockMvc.perform(put("/api/v1/suppliers/" + supplierId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateSupplierRequest(
                                "Global Hardware Supply Ltd",
                                "Alice Wong",
                                "orders@globalhw.com",
                                "+1-555-0199",
                                "100 Industrial Way",
                                "TAX-8899",
                                false
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(put("/api/v1/customers/" + customerId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateCustomerRequest(
                                "Retail Mart Corp",
                                "buyer@retailmart.com",
                                "+1-555-0244",
                                "500 Commerce St",
                                "502 Dock B",
                                true
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Retail Mart Corp"));

        mockMvc.perform(delete("/api/v1/suppliers/" + supplierId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/v1/customers/" + customerId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isNoContent());
    }

    private void addMember(String ownerToken, String email, String fullName, String password, Role role) throws Exception {
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AddMemberRequest(email, fullName, null, password, role))))
                .andExpect(status().isCreated());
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
