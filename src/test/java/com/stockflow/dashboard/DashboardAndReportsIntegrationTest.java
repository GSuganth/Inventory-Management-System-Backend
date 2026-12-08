package com.stockflow.dashboard;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockflow.auth.dto.RegisterRequest;
import com.stockflow.category.dto.CreateCategoryRequest;
import com.stockflow.customer.dto.CreateCustomerRequest;
import com.stockflow.product.dto.CreateProductRequest;
import com.stockflow.purchase.dto.CreatePurchaseOrderRequest;
import com.stockflow.purchase.dto.PurchaseOrderItemRequest;
import com.stockflow.sales.dto.CreateSalesOrderRequest;
import com.stockflow.sales.dto.SalesOrderItemRequest;
import com.stockflow.supplier.dto.CreateSupplierRequest;
import com.stockflow.support.TestDatabaseCleaner;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DashboardAndReportsIntegrationTest {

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
    void dashboardAndReports_computeAggregationsAndEnforceTenantIsolation() throws Exception {
        String orgAOwner = registerAndGetToken("Owner A", "owner1@stockflow.io", "Analytics Alpha");
        String orgBOwner = registerAndGetToken("Owner B", "owner2@stockflow.io", "Analytics Beta");

        UUID catId = createCategory(orgAOwner, "Hardware");
        UUID warehouseId = createWarehouse(orgAOwner, "WH-01", "Central Warehouse");
        UUID supplierId = createSupplier(orgAOwner, "Prime Supplier");
        UUID customerId = createCustomer(orgAOwner, "North Retail");

        // Product 1: cost 10.00, sell 25.00, reorder 6
        UUID prod1Id = createProduct(orgAOwner, catId, "HW-01", "Drill Kit", "10.00", "25.00", 6);
        // Product 2: cost 5.00, sell 12.00, reorder 2
        UUID prod2Id = createProduct(orgAOwner, catId, "HW-02", "Safety Gloves", "5.00", "12.00", 2);

        LocalDate today = LocalDate.now();

        // Receive PO: 10 of prod1 (cost 100) + 10 of prod2 (cost 50) = 150 purchase spend
        UUID poId = createAndOrderPo(orgAOwner, supplierId, warehouseId, today, List.of(
                new PurchaseOrderItemRequest(prod1Id, 10, new BigDecimal("10.00")),
                new PurchaseOrderItemRequest(prod2Id, 10, new BigDecimal("5.00"))
        ));
        mockMvc.perform(post("/api/v1/purchase-orders/" + poId + "/receive")
                        .header("Authorization", "Bearer " + orgAOwner))
                .andExpect(status().isOk());

        // Fulfill SO: 5 of prod1 (@25 = 125) + 2 of prod2 (@12 = 24) = 149 revenue
        // Remaining stock: prod1 = 5 (<= reorder 6 -> LOW STOCK!), prod2 = 8 (> reorder 2)
        // Remaining valuation: (5 * 10) + (8 * 5) = 90.00
        UUID soId = createAndConfirmSo(orgAOwner, customerId, warehouseId, today, List.of(
                new SalesOrderItemRequest(prod1Id, 5, new BigDecimal("25.00")),
                new SalesOrderItemRequest(prod2Id, 2, new BigDecimal("12.00"))
        ));
        mockMvc.perform(post("/api/v1/sales-orders/" + soId + "/fulfill")
                        .header("Authorization", "Bearer " + orgAOwner))
                .andExpect(status().isOk());

        // Add one DRAFT PO so pendingOrdersCount = 1
        mockMvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + orgAOwner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePurchaseOrderRequest(
                                null, supplierId, warehouseId, today, null, BigDecimal.ZERO, null, false,
                                List.of(new PurchaseOrderItemRequest(prod1Id, 2, new BigDecimal("10.00")))))))
                .andExpect(status().isCreated());

        // Dashboard Summary KPIs
        mockMvc.perform(get("/api/v1/dashboard/summary")
                        .param("fromDate", today.minusDays(6).toString())
                        .param("toDate", today.toString())
                        .header("Authorization", "Bearer " + orgAOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalActiveProducts").value(2))
                .andExpect(jsonPath("$.totalUnitsOnHand").value(13))
                .andExpect(jsonPath("$.totalInventoryValuation").value(90.00))
                .andExpect(jsonPath("$.lowStockItemCount").value(1))
                .andExpect(jsonPath("$.totalSalesRevenue").value(149.00))
                .andExpect(jsonPath("$.totalPurchaseSpend").value(150.00))
                .andExpect(jsonPath("$.pendingOrdersCount").value(1));

        // Trends returns 7 daily points
        mockMvc.perform(get("/api/v1/dashboard/trends")
                        .param("fromDate", today.minusDays(6).toString())
                        .param("toDate", today.toString())
                        .header("Authorization", "Bearer " + orgAOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(7))
                .andExpect(jsonPath("$[6].salesRevenue").value(149.00))
                .andExpect(jsonPath("$[6].purchaseSpend").value(150.00));

        // Stock distribution by warehouse & category
        mockMvc.perform(get("/api/v1/dashboard/stock-distribution")
                        .header("Authorization", "Bearer " + orgAOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.byWarehouse[0].code").value("WH-01"))
                .andExpect(jsonPath("$.byWarehouse[0].valuation").value(90.00))
                .andExpect(jsonPath("$.byCategory[0].label").value("Hardware"));

        // Low stock alerts & recent movements
        mockMvc.perform(get("/api/v1/dashboard/low-stock")
                        .header("Authorization", "Bearer " + orgAOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].productSku").value("HW-01"))
                .andExpect(jsonPath("$[0].shortfall").value(1));

        mockMvc.perform(get("/api/v1/dashboard/recent-movements")
                        .header("Authorization", "Bearer " + orgAOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4));

        // Reports endpoints
        mockMvc.perform(get("/api/v1/reports/inventory-valuation")
                        .param("categoryId", catId.toString())
                        .header("Authorization", "Bearer " + orgAOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totalCostValuation").value(90.00))
                .andExpect(jsonPath("$.totalRetailValuation").value(221.00));

        mockMvc.perform(get("/api/v1/reports/low-stock")
                        .header("Authorization", "Bearer " + orgAOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAlerts").value(1));

        mockMvc.perform(get("/api/v1/reports/sales-purchase-summary")
                        .param("fromDate", today.minusDays(6).toString())
                        .param("toDate", today.toString())
                        .header("Authorization", "Bearer " + orgAOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSalesOrders").value(1))
                .andExpect(jsonPath("$.totalPurchaseOrders").value(1))
                .andExpect(jsonPath("$.netCashFlow").value(-1.00));

        mockMvc.perform(get("/api/v1/reports/top-selling-products")
                        .param("fromDate", today.minusDays(6).toString())
                        .param("toDate", today.toString())
                        .header("Authorization", "Bearer " + orgAOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].productSku").value("HW-01"))
                .andExpect(jsonPath("$.items[0].totalQuantityOrdered").value(5));

        // Tenant isolation: Org B sees zero metrics across dashboard & reports
        mockMvc.perform(get("/api/v1/dashboard/summary")
                        .header("Authorization", "Bearer " + orgBOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalActiveProducts").value(0))
                .andExpect(jsonPath("$.totalInventoryValuation").value(0));

        mockMvc.perform(get("/api/v1/reports/top-selling-products")
                        .header("Authorization", "Bearer " + orgBOwner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    private UUID createCategory(String token, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateCategoryRequest(name, null, null, true))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private UUID createWarehouse(String token, String code, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/warehouses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateWarehouseRequest(code, name, null, true, true))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private UUID createSupplier(String token, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateSupplierRequest(name, null, null, null, null, null, true))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private UUID createCustomer(String token, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/customers")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateCustomerRequest(name, null, null, null, null, true))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private UUID createProduct(
            String token, UUID categoryId, String sku, String name, String cost, String price, int reorder)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateProductRequest(
                                categoryId, sku, null, name, null, "PCS",
                                new BigDecimal(cost), new BigDecimal(price), reorder, true))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private UUID createAndOrderPo(
            String token, UUID supplierId, UUID warehouseId, LocalDate orderDate, List<PurchaseOrderItemRequest> items)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/purchase-orders")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePurchaseOrderRequest(
                                null, supplierId, warehouseId, orderDate, null, BigDecimal.ZERO, null, true, items))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private UUID createAndConfirmSo(
            String token, UUID customerId, UUID warehouseId, LocalDate orderDate, List<SalesOrderItemRequest> items)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/sales-orders")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateSalesOrderRequest(
                                null, customerId, warehouseId, orderDate, BigDecimal.ZERO, null, true, items))))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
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
}
