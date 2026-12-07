package com.stockflow.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockflow.auth.dto.LoginRequest;
import com.stockflow.auth.dto.RegisterRequest;
import com.stockflow.category.dto.CreateCategoryRequest;
import com.stockflow.category.dto.UpdateCategoryRequest;
import com.stockflow.organization.entity.Role;
import com.stockflow.product.dto.CreateProductRequest;
import com.stockflow.product.dto.UpdateProductRequest;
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

import java.math.BigDecimal;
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
class CatalogIntegrationTest {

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
    void categoriesAndProducts_crudSearchFilterRbacAndTenantIsolation() throws Exception {
        String orgAOwnerToken = registerAndGetToken("Owner A", "ownera@stockflow.io", "Org Alpha");
        String orgBOwnerToken = registerAndGetToken("Owner B", "ownerb@stockflow.io", "Org Beta");

        // Add MANAGER and VIEWER in Org A
        addMember(orgAOwnerToken, "manager@stockflow.io", "Manager A", "ManagerPass123!", Role.MANAGER);
        addMember(orgAOwnerToken, "viewer@stockflow.io", "Viewer A", "ViewerPass123!", Role.VIEWER);
        String managerToken = loginAndGetToken("manager@stockflow.io", "ManagerPass123!");
        String viewerToken = loginAndGetToken("viewer@stockflow.io", "ViewerPass123!");

        // Create parent and child categories in Org A
        MvcResult parentCatResult = mockMvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateCategoryRequest("Electronics", "Electronic hardware", null, true))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Electronics"))
                .andReturn();

        UUID electronicsId = UUID.fromString(
                objectMapper.readTree(parentCatResult.getResponse().getContentAsString()).get("id").asText());

        MvcResult childCatResult = mockMvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateCategoryRequest("Peripherals", "Keyboards and mice", electronicsId, true))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parentId").value(electronicsId.toString()))
                .andExpect(jsonPath("$.parentName").value("Electronics"))
                .andReturn();

        UUID peripheralsId = UUID.fromString(
                objectMapper.readTree(childCatResult.getResponse().getContentAsString()).get("id").asText());

        // Duplicate category name in same org fails with 409
        mockMvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateCategoryRequest("electronics", "Duplicate", null, true))))
                .andExpect(status().isConflict());

        // Circular parent check: setting Electronics parent to Peripherals must fail with 400
        mockMvc.perform(put("/api/v1/categories/" + electronicsId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateCategoryRequest("Electronics", "Electronic hardware", peripheralsId, true))))
                .andExpect(status().isBadRequest());

        // Create two products in Org A
        MvcResult prod1Result = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateProductRequest(
                                peripheralsId,
                                "KB-100",
                                "8901234567890",
                                "Mechanical Keyboard",
                                "Tactile wireless keyboard",
                                "PCS",
                                new BigDecimal("45.00"),
                                new BigDecimal("89.99"),
                                15,
                                true
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value("KB-100"))
                .andExpect(jsonPath("$.categoryName").value("Peripherals"))
                .andReturn();

        UUID prod1Id = UUID.fromString(
                objectMapper.readTree(prod1Result.getResponse().getContentAsString()).get("id").asText());

        mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateProductRequest(
                                electronicsId,
                                "MON-200",
                                null,
                                "27-inch Monitor",
                                "4K IPS display",
                                "PCS",
                                new BigDecimal("210.00"),
                                new BigDecimal("349.00"),
                                5,
                                true
                        ))))
                .andExpect(status().isCreated());

        // Duplicate SKU in same org fails with 409
        mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateProductRequest(
                                null,
                                "kb-100",
                                null,
                                "Duplicate SKU Product",
                                null,
                                "PCS",
                                new BigDecimal("10.00"),
                                new BigDecimal("20.00"),
                                5,
                                true
                        ))))
                .andExpect(status().isConflict());

        // Same SKU in Org B succeeds (unique per organization)
        mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + orgBOwnerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateProductRequest(
                                null,
                                "KB-100",
                                null,
                                "Org B Keyboard",
                                null,
                                "PCS",
                                new BigDecimal("30.00"),
                                new BigDecimal("60.00"),
                                10,
                                true
                        ))))
                .andExpect(status().isCreated());

        // Org B cannot access or reference Org A's product or category
        mockMvc.perform(get("/api/v1/products/" + prod1Id)
                        .header("Authorization", "Bearer " + orgBOwnerToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + orgBOwnerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateProductRequest(
                                peripheralsId,
                                "CROSS-ORG",
                                null,
                                "Cross Org Attempt",
                                null,
                                "PCS",
                                new BigDecimal("10.00"),
                                new BigDecimal("15.00"),
                                1,
                                true
                        ))))
                .andExpect(status().isNotFound());

        // VIEWER can list and filter products by category and search, but cannot mutate
        mockMvc.perform(get("/api/v1/products")
                        .param("categoryId", peripheralsId.toString())
                        .param("search", "Mechanical")
                        .param("sort", "sellingPrice,asc")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].sku").value("KB-100"));

        mockMvc.perform(delete("/api/v1/products/" + prod1Id)
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden());

        // Bean validation rejects negative cost price
        mockMvc.perform(put("/api/v1/products/" + prod1Id)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateProductRequest(
                                peripheralsId,
                                "KB-100",
                                null,
                                "Mechanical Keyboard",
                                null,
                                "PCS",
                                new BigDecimal("-1.00"),
                                new BigDecimal("89.99"),
                                10,
                                true
                        ))))
                .andExpect(status().isBadRequest());

        // Manager updates and deletes product
        mockMvc.perform(put("/api/v1/products/" + prod1Id)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateProductRequest(
                                peripheralsId,
                                "KB-100",
                                "8901234567890",
                                "Mechanical Keyboard Pro",
                                "Updated description",
                                "PCS",
                                new BigDecimal("48.00"),
                                new BigDecimal("99.99"),
                                20,
                                true
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Mechanical Keyboard Pro"));

        mockMvc.perform(delete("/api/v1/products/" + prod1Id)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/categories/options")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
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
