package com.stockflow.inventory;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockflow.auth.dto.LoginRequest;
import com.stockflow.auth.dto.RegisterRequest;
import com.stockflow.inventory.dto.AdjustStockRequest;
import com.stockflow.inventory.dto.TransferStockRequest;
import com.stockflow.inventory.dto.UpdateReorderLevelRequest;
import com.stockflow.inventory.entity.Inventory;
import com.stockflow.inventory.entity.MovementType;
import com.stockflow.inventory.repository.InventoryRepository;
import com.stockflow.organization.entity.Role;
import com.stockflow.product.dto.CreateProductRequest;
import com.stockflow.support.TestDatabaseCleaner;
import com.stockflow.user.dto.AddMemberRequest;
import com.stockflow.warehouse.dto.CreateWarehouseRequest;
import com.stockflow.warehouse.dto.UpdateWarehouseRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
class WarehouseAndInventoryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private TestDatabaseCleaner databaseCleaner;

    @BeforeEach
    void cleanDatabase() {
        databaseCleaner.cleanAll();
    }

    @Test
    void warehousesAndInventory_adjustTransferNonNegativeRbacAndOptimisticLock() throws Exception {
        String orgAOwnerToken = registerAndGetToken("Owner A", "owner1@stockflow.io", "Alpha Ops");
        String orgBOwnerToken = registerAndGetToken("Owner B", "owner2@stockflow.io", "Beta Ops");

        addMember(orgAOwnerToken, "manager@stockflow.io", "Manager A", "ManagerPass123!", Role.MANAGER);
        addMember(orgAOwnerToken, "staff@stockflow.io", "Staff A", "StaffPass123!", Role.STAFF);
        addMember(orgAOwnerToken, "viewer@stockflow.io", "Viewer A", "ViewerPass123!", Role.VIEWER);
        String managerToken = loginAndGetToken("manager@stockflow.io", "ManagerPass123!");
        String staffToken = loginAndGetToken("staff@stockflow.io", "StaffPass123!");
        String viewerToken = loginAndGetToken("viewer@stockflow.io", "ViewerPass123!");

        // Create two warehouses; second one becomes new default
        MvcResult wh1Result = mockMvc.perform(post("/api/v1/warehouses")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateWarehouseRequest(
                                "wh-main", "Main Warehouse", "100 Harbor Rd", true, true))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("WH-MAIN"))
                .andExpect(jsonPath("$.isDefault").value(true))
                .andReturn();
        UUID whMainId = UUID.fromString(
                objectMapper.readTree(wh1Result.getResponse().getContentAsString()).get("id").asText());

        MvcResult wh2Result = mockMvc.perform(post("/api/v1/warehouses")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateWarehouseRequest(
                                "wh-east", "East Hub", "200 East Ave", true, true))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("WH-EAST"))
                .andExpect(jsonPath("$.isDefault").value(true))
                .andReturn();
        UUID whEastId = UUID.fromString(
                objectMapper.readTree(wh2Result.getResponse().getContentAsString()).get("id").asText());

        // Previous default warehouse is no longer default
        mockMvc.perform(get("/api/v1/warehouses/" + whMainId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isDefault").value(false));

        // Cannot deactivate default warehouse
        mockMvc.perform(put("/api/v1/warehouses/" + whEastId)
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateWarehouseRequest(
                                "WH-EAST", "East Hub", "200 East Ave", true, false))))
                .andExpect(status().isBadRequest());

        // Create product in Org A
        MvcResult prodResult = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateProductRequest(
                                null, "SKU-001", null, "Steel Bolt Box", null, "BOX",
                                new BigDecimal("12.00"), new BigDecimal("25.00"), 15, true))))
                .andExpect(status().isCreated())
                .andReturn();
        UUID productId = UUID.fromString(
                objectMapper.readTree(prodResult.getResponse().getContentAsString()).get("id").asText());

        // STAFF adjusts stock in WH-MAIN (+50)
        MvcResult adjustInResult = mockMvc.perform(post("/api/v1/inventory/adjustments")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AdjustStockRequest(
                                whMainId, productId, MovementType.ADJUSTMENT_IN, 50, null, "Initial stock"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantityOnHand").value(50))
                .andExpect(jsonPath("$.availableQuantity").value(50))
                .andExpect(jsonPath("$.lowStock").value(false))
                .andReturn();
        UUID mainInventoryId = UUID.fromString(
                objectMapper.readTree(adjustInResult.getResponse().getContentAsString()).get("id").asText());

        // Negative stock attempt fails with 409 Conflict
        mockMvc.perform(post("/api/v1/inventory/adjustments")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AdjustStockRequest(
                                whMainId, productId, MovementType.ADJUSTMENT_OUT, 80, null, "Over-deduction"))))
                .andExpect(status().isConflict());

        // VIEWER cannot adjust or transfer stock
        mockMvc.perform(post("/api/v1/inventory/adjustments")
                        .header("Authorization", "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AdjustStockRequest(
                                whMainId, productId, MovementType.ADJUSTMENT_IN, 5, null, "Blocked"))))
                .andExpect(status().isForbidden());

        // Transfer 40 units from WH-MAIN to WH-EAST (leaving 10 <= reorderLevel 15 -> lowStock!)
        mockMvc.perform(post("/api/v1/inventory/transfers")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new TransferStockRequest(
                                whMainId, whEastId, productId, 40, "Rebalance east stock"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transferId").isNotEmpty())
                .andExpect(jsonPath("$.sourceInventory.quantityOnHand").value(10))
                .andExpect(jsonPath("$.sourceInventory.lowStock").value(true))
                .andExpect(jsonPath("$.destinationInventory.quantityOnHand").value(40))
                .andExpect(jsonPath("$.destinationInventory.lowStock").value(false));

        // Low stock filter returns only WH-MAIN inventory row
        mockMvc.perform(get("/api/v1/inventory")
                        .param("lowStockOnly", "true")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].warehouseCode").value("WH-MAIN"));

        // Movement history contains 3 entries (ADJUSTMENT_IN, TRANSFER_OUT, TRANSFER_IN)
        mockMvc.perform(get("/api/v1/inventory/movements")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));

        mockMvc.perform(get("/api/v1/inventory/movements")
                        .param("movementType", "TRANSFER_OUT")
                        .header("Authorization", "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].quantityDelta").value(-40));

        // Update reorder level
        mockMvc.perform(patch("/api/v1/inventory/" + mainInventoryId + "/reorder-level")
                        .header("Authorization", "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateReorderLevelRequest(5))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reorderLevel").value(5))
                .andExpect(jsonPath("$.lowStock").value(false));

        // Warehouse with stock movements cannot be deleted (ON DELETE RESTRICT -> 409)
        mockMvc.perform(delete("/api/v1/warehouses/" + whMainId)
                        .header("Authorization", "Bearer " + managerToken))
                .andExpect(status().isConflict());

        // Tenant isolation: Org B cannot view Org A warehouse or inventory
        mockMvc.perform(get("/api/v1/warehouses/" + whMainId)
                        .header("Authorization", "Bearer " + orgBOwnerToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/inventory")
                        .header("Authorization", "Bearer " + orgBOwnerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Optimistic locking (@Version) rejects stale concurrent updates
        Inventory firstRead = inventoryRepository.findById(mainInventoryId).orElseThrow();
        Inventory secondRead = inventoryRepository.findById(mainInventoryId).orElseThrow();
        assertThat(firstRead.getVersion()).isEqualTo(secondRead.getVersion());

        firstRead.setQuantityOnHand(firstRead.getQuantityOnHand() + 1);
        inventoryRepository.saveAndFlush(firstRead);

        secondRead.setQuantityOnHand(secondRead.getQuantityOnHand() + 2);
        assertThatThrownBy(() -> inventoryRepository.saveAndFlush(secondRead))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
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
