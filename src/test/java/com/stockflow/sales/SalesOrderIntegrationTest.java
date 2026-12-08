package com.stockflow.sales;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockflow.auth.dto.LoginRequest;
import com.stockflow.auth.dto.RegisterRequest;
import com.stockflow.customer.dto.CreateCustomerRequest;
import com.stockflow.inventory.dto.AdjustStockRequest;
import com.stockflow.inventory.entity.MovementType;
import com.stockflow.organization.entity.Role;
import com.stockflow.product.dto.CreateProductRequest;
import com.stockflow.sales.dto.CreateSalesOrderRequest;
import com.stockflow.sales.dto.FulfillSalesOrderItemRequest;
import com.stockflow.sales.dto.FulfillSalesOrderRequest;
import com.stockflow.sales.dto.SalesOrderItemRequest;
import com.stockflow.sales.dto.UpdateSalesOrderRequest;
import com.stockflow.support.TestDatabaseCleaner;
import com.stockflow.user.dto.AddMemberRequest;
import com.stockflow.warehouse.dto.CreateWarehouseRequest;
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
import java.time.LocalDate;
import java.util.List;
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
class SalesOrderIntegrationTest {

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
    void salesOrderLifecycle_calculationsInsufficientStockFulfillAndRbac() throws Exception {
        String orgAOwner = registerAndGetToken("Owner A", "owner1@stockflow.io", "Alpha Retail");
        String orgBOwner = registerAndGetToken("Owner B", "owner2@stockflow.io", "Beta Retail");

        addMember(orgAOwner, "manager@stockflow.io", "Manager A", "ManagerPass123!", Role.MANAGER);
        addMember(orgAOwner, "staff@stockflow.io", "Staff A", "StaffPass123!", Role.STAFF);
        addMember(orgAOwner, "viewer@stockflow.io", "Viewer A", "ViewerPass123!", Role.VIEWER);
        String managerToken = loginAndGetToken("manager@stockflow.io", "ManagerPass123!");
        String staffToken = loginAndGetToken("staff@stockflow.io", "StaffPass123!");
        String viewerToken = loginAndGetToken("viewer@stockflow.io", "ViewerPass123!");

        UUID customerId = createCustomer(managerToken, "Summit Stores");
        UUID warehouseId = createWarehouse(managerToken, "WH-SOUTH", "South Fulfillment");
        UUID prod1Id = createProduct(managerToken, "SKU-S1", "Wireless Scanner", "120.00");
        UUID prod2Id = createProduct(managerToken, "SKU-S2", "Thermal Labels", "15.50");

        // Seed stock: 5 of SKU-S1, 10 of SKU-S2
        adjustIn(staffToken, warehouseId, prod1Id, 5);
        adjustIn(staffToken, warehouseId, prod2Id, 10);

        LocalDate today = LocalDate.now();

        // Create DRAFT SO: (4 * 120.00) + (3 * 15.50) = 526.50 + 23.50 tax = 550.00
        MvcResult createResult = mockMvc.perform(post("/api/v1/sales-orders")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateSalesOrderRequest(
                                "so-2026-001",
                                customerId,
                                warehouseId,
                                today,
                                new BigDecimal("23.50"),
                                "Priority dispatch",
                                false,
                                List.of(
                                        new SalesOrderItemRequest(prod1Id, 4, new BigDecimal("120.00")),
                                        new SalesOrderItemRequest(prod2Id, 3, new BigDecimal("15.50"))
                                )
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.soNumber").value("SO-2026-001"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.subtotal").value(526.50))
                .andExpect(jsonPath("$.taxAmount").value(23.50))
                .andExpect(jsonPath("$.totalAmount").value(550.00))
                .andReturn();

        JsonNode soJson = objectMapper.readTree(createResult.getResponse().getContentAsString());
        UUID soId = UUID.fromString(soJson.get("id").asText());

        // Update DRAFT SO: change qty of prod1 to 5 -> subtotal 646.50, total 670.00
        MvcResult updateResult = mockMvc.perform(put("/api/v1/sales-orders/" + soId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateSalesOrderRequest(
                                "SO-2026-001",
                                customerId,
                                warehouseId,
                                today,
                                new BigDecimal("23.50"),
                                "Updated qty",
                                List.of(
                                        new SalesOrderItemRequest(prod1Id, 5, new BigDecimal("120.00")),
                                        new SalesOrderItemRequest(prod2Id, 3, new BigDecimal("15.50"))
                                )
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subtotal").value(646.50))
                .andExpect(jsonPath("$.totalAmount").value(670.00))
                .andReturn();

        UUID item1Id = UUID.fromString(
                objectMapper.readTree(updateResult.getResponse().getContentAsString())
                        .get("items").get(0).get("id").asText());

        // Cannot fulfill DRAFT order
        mockMvc.perform(post("/api/v1/sales-orders/" + soId + "/fulfill")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isBadRequest());

        // Confirm SO (STAFF forbidden, MANAGER allowed)
        mockMvc.perform(post("/api/v1/sales-orders/" + soId + "/confirm")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/sales-orders/" + soId + "/confirm")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        // Cannot edit CONFIRMED SO
        mockMvc.perform(put("/api/v1/sales-orders/" + soId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateSalesOrderRequest(
                                "SO-2026-001",
                                customerId,
                                warehouseId,
                                today,
                                BigDecimal.ZERO,
                                null,
                                List.of(new SalesOrderItemRequest(prod1Id, 1, new BigDecimal("120.00")))
                        ))))
                .andExpect(status().isBadRequest());

        // STAFF partially fulfills 2 units of prod1 -> inventory prod1 drops 5 -> 3
        mockMvc.perform(post("/api/v1/sales-orders/" + soId + "/fulfill")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new FulfillSalesOrderRequest(
                                List.of(new FulfillSalesOrderItemRequest(item1Id, 2))))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTIALLY_FULFILLED"));

        // Create a second confirmed SO requesting 4 units of prod1 (only 3 left -> must fail with 409 Conflict!)
        MvcResult overOrderResult = mockMvc.perform(post("/api/v1/sales-orders")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateSalesOrderRequest(
                                null,
                                customerId,
                                warehouseId,
                                today,
                                BigDecimal.ZERO,
                                null,
                                true,
                                List.of(
                                        new SalesOrderItemRequest(prod2Id, 2, new BigDecimal("15.50")),
                                        new SalesOrderItemRequest(prod1Id, 4, new BigDecimal("120.00"))
                                )
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andReturn();
        UUID overOrderId = UUID.fromString(
                objectMapper.readTree(overOrderResult.getResponse().getContentAsString()).get("id").asText());

        // Fulfilling overOrderId fails atomically with 409 Conflict (prod2 must NOT be decremented either!)
        mockMvc.perform(post("/api/v1/sales-orders/" + overOrderId + "/fulfill")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isConflict());

        // Verify prod2 is still 10 (transactional rollback worked!)
        mockMvc.perform(get("/api/v1/inventory")
                        .param("productId", prod2Id.toString())
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].quantityOnHand").value(10));

        // Fulfill remaining items on SO 1 (3 of prod1 + 3 of prod2) -> status FULFILLED
        mockMvc.perform(post("/api/v1/sales-orders/" + soId + "/fulfill")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FULFILLED"))
                .andExpect(jsonPath("$.fulfilledAt").isNotEmpty());

        // Cannot fulfill or cancel an already FULFILLED order
        mockMvc.perform(post("/api/v1/sales-orders/" + soId + "/fulfill")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/sales-orders/" + soId + "/cancel")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isBadRequest());

        // Cancel overOrderId and verify delete is blocked on CANCELLED
        mockMvc.perform(post("/api/v1/sales-orders/" + overOrderId + "/cancel")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(delete("/api/v1/sales-orders/" + overOrderId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isBadRequest());

        // Cross-tenant isolation: Org B cannot view Org A SO
        mockMvc.perform(get("/api/v1/sales-orders/" + soId)
                        .header("Authorization", "Bearer " + orgBOwner))
                .andExpect(status().isNotFound());

        // Verify 3 SALES_SHIPMENT movements were recorded
        mockMvc.perform(get("/api/v1/inventory/movements")
                        .param("movementType", "SALES_SHIPMENT")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    private void adjustIn(String token, UUID warehouseId, UUID productId, int qty) throws Exception {
        mockMvc.perform(post("/api/v1/inventory/adjustments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AdjustStockRequest(
                                warehouseId, productId, MovementType.ADJUSTMENT_IN, qty, null, "Seed"))))
                .andExpect(status().isOk());
    }

    private UUID createCustomer(String token, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateCustomerRequest(name, null, null, null, null, true))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private UUID createWarehouse(String token, String code, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/warehouses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateWarehouseRequest(code, name, null, true, true))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private UUID createProduct(String token, String sku, String name, String price) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateProductRequest(
                                null, sku, null, name, null, "PCS",
                                new BigDecimal("5.00"), new BigDecimal(price), 2, true))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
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
