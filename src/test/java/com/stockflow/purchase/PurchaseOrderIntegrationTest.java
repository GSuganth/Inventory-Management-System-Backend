package com.stockflow.purchase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockflow.auth.dto.LoginRequest;
import com.stockflow.auth.dto.RegisterRequest;
import com.stockflow.organization.entity.Role;
import com.stockflow.product.dto.CreateProductRequest;
import com.stockflow.purchase.dto.CreatePurchaseOrderRequest;
import com.stockflow.purchase.dto.PurchaseOrderItemRequest;
import com.stockflow.purchase.dto.ReceivePurchaseOrderItemRequest;
import com.stockflow.purchase.dto.ReceivePurchaseOrderRequest;
import com.stockflow.purchase.dto.UpdatePurchaseOrderRequest;
import com.stockflow.supplier.dto.CreateSupplierRequest;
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
class PurchaseOrderIntegrationTest {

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
    void purchaseOrderLifecycle_calculationsReceiveInventoryAndRbac() throws Exception {
        String orgAOwner = registerAndGetToken("Owner A", "owner1@stockflow.io", "Alpha Supply");
        String orgBOwner = registerAndGetToken("Owner B", "owner2@stockflow.io", "Beta Supply");

        addMember(orgAOwner, "manager@stockflow.io", "Manager A", "ManagerPass123!", Role.MANAGER);
        addMember(orgAOwner, "staff@stockflow.io", "Staff A", "StaffPass123!", Role.STAFF);
        addMember(orgAOwner, "viewer@stockflow.io", "Viewer A", "ViewerPass123!", Role.VIEWER);
        String managerToken = loginAndGetToken("manager@stockflow.io", "ManagerPass123!");
        String staffToken = loginAndGetToken("staff@stockflow.io", "StaffPass123!");
        String viewerToken = loginAndGetToken("viewer@stockflow.io", "ViewerPass123!");

        UUID supplierId = createSupplier(managerToken, "Apex Hardware");
        UUID warehouseId = createWarehouse(managerToken, "WH-MAIN", "Main Depot");
        UUID prod1Id = createProduct(managerToken, "SKU-A1", "Industrial Valve", "25.00");
        UUID prod2Id = createProduct(managerToken, "SKU-B2", "Copper Pipe", "12.50");

        LocalDate today = LocalDate.now();

        // Create DRAFT PO: (4 * 25.00) + (2 * 12.50) = 125.00 + 10.00 tax = 135.00
        MvcResult createResult = mockMvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePurchaseOrderRequest(
                                "po-2026-001",
                                supplierId,
                                warehouseId,
                                today,
                                today.plusDays(5),
                                new BigDecimal("10.00"),
                                "Urgent restock",
                                false,
                                List.of(
                                        new PurchaseOrderItemRequest(prod1Id, 4, new BigDecimal("25.00")),
                                        new PurchaseOrderItemRequest(prod2Id, 2, new BigDecimal("12.50"))
                                )
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.poNumber").value("PO-2026-001"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.subtotal").value(125.00))
                .andExpect(jsonPath("$.taxAmount").value(10.00))
                .andExpect(jsonPath("$.totalAmount").value(135.00))
                .andReturn();

        JsonNode poJson = objectMapper.readTree(createResult.getResponse().getContentAsString());
        UUID poId = UUID.fromString(poJson.get("id").asText());

        // Update DRAFT PO: change qty of prod1 to 5 -> subtotal 150.00, total 160.00
        MvcResult updateResult = mockMvc.perform(put("/api/v1/purchase-orders/" + poId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdatePurchaseOrderRequest(
                                "PO-2026-001",
                                supplierId,
                                warehouseId,
                                today,
                                today.plusDays(7),
                                new BigDecimal("10.00"),
                                "Updated qty",
                                List.of(
                                        new PurchaseOrderItemRequest(prod1Id, 5, new BigDecimal("25.00")),
                                        new PurchaseOrderItemRequest(prod2Id, 2, new BigDecimal("12.50"))
                                )
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subtotal").value(150.00))
                .andExpect(jsonPath("$.totalAmount").value(160.00))
                .andReturn();

        UUID item1Id = UUID.fromString(
                objectMapper.readTree(updateResult.getResponse().getContentAsString())
                        .get("items").get(0).get("id").asText());

        // Cannot receive a DRAFT order
        mockMvc.perform(post("/api/v1/purchase-orders/" + poId + "/receive")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isBadRequest());

        // Mark as ORDERED (STAFF cannot mark as ordered, MANAGER can)
        mockMvc.perform(post("/api/v1/purchase-orders/" + poId + "/order")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/purchase-orders/" + poId + "/order")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ORDERED"));

        // Cannot edit an ORDERED PO
        mockMvc.perform(put("/api/v1/purchase-orders/" + poId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdatePurchaseOrderRequest(
                                "PO-2026-001",
                                supplierId,
                                warehouseId,
                                today,
                                today.plusDays(7),
                                new BigDecimal("10.00"),
                                "Blocked edit",
                                List.of(new PurchaseOrderItemRequest(prod1Id, 5, new BigDecimal("25.00")))
                        ))))
                .andExpect(status().isBadRequest());

        // VIEWER cannot receive stock
        mockMvc.perform(post("/api/v1/purchase-orders/" + poId + "/receive")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isForbidden());

        // STAFF partially receives 3 units of item1
        mockMvc.perform(post("/api/v1/purchase-orders/" + poId + "/receive")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ReceivePurchaseOrderRequest(
                                List.of(new ReceivePurchaseOrderItemRequest(item1Id, 3))))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTIALLY_RECEIVED"));

        // STAFF receives remaining quantities across all items
        mockMvc.perform(post("/api/v1/purchase-orders/" + poId + "/receive")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.receivedAt").isNotEmpty());

        // Receiving or cancelling an already RECEIVED PO fails with 400
        mockMvc.perform(post("/api/v1/purchase-orders/" + poId + "/receive")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/purchase-orders/" + poId + "/cancel")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isBadRequest());

        // Inventory reflects received quantities (prod1 = 5, prod2 = 2) and 3 stock movements exist
        mockMvc.perform(get("/api/v1/inventory")
                        .param("warehouseId", warehouseId.toString())
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/api/v1/inventory/movements")
                        .param("movementType", "PURCHASE_RECEIPT")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));

        // Create and cancel a second PO, verify delete is blocked on CANCELLED
        MvcResult po2Result = mockMvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePurchaseOrderRequest(
                                null,
                                supplierId,
                                warehouseId,
                                today,
                                null,
                                BigDecimal.ZERO,
                                null,
                                true,
                                List.of(new PurchaseOrderItemRequest(prod1Id, 1, new BigDecimal("25.00")))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ORDERED"))
                .andReturn();
        UUID po2Id = UUID.fromString(
                objectMapper.readTree(po2Result.getResponse().getContentAsString()).get("id").asText());

        mockMvc.perform(post("/api/v1/purchase-orders/" + po2Id + "/cancel")
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(delete("/api/v1/purchase-orders/" + po2Id)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isBadRequest());

        // Cross-tenant isolation: Org B cannot access Org A PO
        mockMvc.perform(get("/api/v1/purchase-orders/" + poId)
                        .header("Authorization", "Bearer " + orgBOwner))
                .andExpect(status().isNotFound());

        // Filter list by status=RECEIVED
        mockMvc.perform(get("/api/v1/purchase-orders")
                        .param("status", "RECEIVED")
                        .param("supplierId", supplierId.toString())
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    private UUID createSupplier(String token, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateSupplierRequest(name, null, null, null, null, null, true))))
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

    private UUID createProduct(String token, String sku, String name, String cost) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateProductRequest(
                                null, sku, null, name, null, "PCS",
                                new BigDecimal(cost), new BigDecimal("50.00"), 5, true))))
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
