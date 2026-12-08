package com.stockflow.sales;

import com.stockflow.audit.service.AuditService;
import com.stockflow.common.exception.BusinessException;
import com.stockflow.common.exception.InsufficientStockException;
import com.stockflow.customer.entity.Customer;
import com.stockflow.customer.repository.CustomerRepository;
import com.stockflow.inventory.entity.Inventory;
import com.stockflow.inventory.entity.MovementType;
import com.stockflow.inventory.entity.ReferenceType;
import com.stockflow.inventory.service.InventoryService;
import com.stockflow.organization.entity.Role;
import com.stockflow.product.entity.Product;
import com.stockflow.product.repository.ProductRepository;
import com.stockflow.sales.dto.CreateSalesOrderRequest;
import com.stockflow.sales.dto.SalesOrderDetailResponse;
import com.stockflow.sales.dto.SalesOrderItemRequest;
import com.stockflow.sales.entity.SalesOrder;
import com.stockflow.sales.entity.SalesOrderItem;
import com.stockflow.sales.entity.SalesOrderStatus;
import com.stockflow.sales.mapper.SalesOrderMapper;
import com.stockflow.sales.repository.SalesOrderRepository;
import com.stockflow.sales.service.SalesOrderService;
import com.stockflow.security.TenantContext;
import com.stockflow.security.UserPrincipal;
import com.stockflow.user.entity.User;
import com.stockflow.user.repository.UserRepository;
import com.stockflow.warehouse.entity.Warehouse;
import com.stockflow.warehouse.repository.WarehouseRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SalesOrderServiceTest {

    @Mock
    private SalesOrderRepository salesOrderRepository;
    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private WarehouseRepository warehouseRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private InventoryService inventoryService;
    @Mock
    private AuditService auditService;

    private SalesOrderService salesOrderService;

    private UUID orgId;
    private UUID customerId;
    private UUID warehouseId;
    private UUID productId;
    private Customer customer;
    private Warehouse warehouse;
    private Product product;
    private User user;
    private UserPrincipal principal;

    @BeforeEach
    void setUp() {
        salesOrderService = new SalesOrderService(
                salesOrderRepository,
                customerRepository,
                warehouseRepository,
                productRepository,
                userRepository,
                inventoryService,
                new SalesOrderMapper(),
                auditService
        );

        orgId = UUID.randomUUID();
        customerId = UUID.randomUUID();
        warehouseId = UUID.randomUUID();
        productId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        TenantContext.setOrganizationId(orgId);

        customer = new Customer();
        customer.setId(customerId);
        customer.setOrganizationId(orgId);
        customer.setName("Acme Buyer");
        customer.setActive(true);

        warehouse = new Warehouse();
        warehouse.setId(warehouseId);
        warehouse.setOrganizationId(orgId);
        warehouse.setCode("WH-1");
        warehouse.setName("Main");
        warehouse.setActive(true);

        product = new Product();
        product.setId(productId);
        product.setOrganizationId(orgId);
        product.setSku("SKU-9");
        product.setName("Scanner");
        product.setUnitOfMeasure("PCS");
        product.setActive(true);

        user = new User();
        user.setId(userId);
        user.setFullName("Manager");
        principal = new UserPrincipal(userId, "mgr@stockflow.io", "Manager", "hash", true, orgId, Role.MANAGER);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void createSalesOrder_computesBigDecimalTotalsAccurately() {
        when(customerRepository.findByIdAndOrganizationId(customerId, orgId)).thenReturn(Optional.of(customer));
        when(warehouseRepository.findByIdAndOrganizationId(warehouseId, orgId)).thenReturn(Optional.of(warehouse));
        when(userRepository.getReferenceById(principal.getUserId())).thenReturn(user);
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));
        when(salesOrderRepository.save(any(SalesOrder.class))).thenAnswer(inv -> {
            SalesOrder so = inv.getArgument(0);
            so.setId(UUID.randomUUID());
            return so;
        });

        SalesOrderDetailResponse response = salesOrderService.createSalesOrder(
                new CreateSalesOrderRequest(
                        null,
                        customerId,
                        warehouseId,
                        LocalDate.now(),
                        new BigDecimal("12.50"),
                        null,
                        true,
                        List.of(new SalesOrderItemRequest(productId, 4, new BigDecimal("24.95")))
                ),
                principal);

        assertThat(response.status()).isEqualTo(SalesOrderStatus.CONFIRMED);
        assertThat(response.subtotal()).isEqualByComparingTo("99.80");
        assertThat(response.taxAmount()).isEqualByComparingTo("12.50");
        assertThat(response.totalAmount()).isEqualByComparingTo("112.30");
    }

    @Test
    void fulfillSalesOrder_decrementsInventoryAndMarksFulfilled() {
        UUID soId = UUID.randomUUID();
        SalesOrder so = buildConfirmedOrder(soId, 5);

        when(salesOrderRepository.findWithDetailsByIdAndOrganizationId(soId, orgId)).thenReturn(Optional.of(so));
        when(warehouseRepository.findByIdAndOrganizationId(warehouseId, orgId)).thenReturn(Optional.of(warehouse));
        when(userRepository.getReferenceById(principal.getUserId())).thenReturn(user);
        when(inventoryService.applyStockChange(any(), any(), any(), any(), eq(-5), any(), any(), any(), any(), any()))
                .thenReturn(new Inventory());
        when(salesOrderRepository.save(any(SalesOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        SalesOrderDetailResponse response = salesOrderService.fulfillSalesOrder(soId, null, principal);

        assertThat(response.status()).isEqualTo(SalesOrderStatus.FULFILLED);
        assertThat(response.fulfilledAt()).isNotNull();
        verify(inventoryService).applyStockChange(
                eq(orgId), eq(warehouse), eq(product), eq(MovementType.SALES_SHIPMENT),
                eq(-5), eq(ReferenceType.SALES_ORDER), eq(soId), eq(null), any(), eq(user));
    }

    @Test
    void fulfillSalesOrder_insufficientStock_propagatesConflictException() {
        UUID soId = UUID.randomUUID();
        SalesOrder so = buildConfirmedOrder(soId, 10);

        when(salesOrderRepository.findWithDetailsByIdAndOrganizationId(soId, orgId)).thenReturn(Optional.of(so));
        when(warehouseRepository.findByIdAndOrganizationId(warehouseId, orgId)).thenReturn(Optional.of(warehouse));
        when(userRepository.getReferenceById(principal.getUserId())).thenReturn(user);
        when(inventoryService.applyStockChange(any(), any(), any(), any(), eq(-10), any(), any(), any(), any(), any()))
                .thenThrow(new InsufficientStockException("Insufficient stock"));

        assertThatThrownBy(() -> salesOrderService.fulfillSalesOrder(soId, null, principal))
                .isInstanceOf(InsufficientStockException.class);
    }

    @Test
    void fulfillSalesOrder_rejectsCancelledOrder() {
        UUID soId = UUID.randomUUID();
        SalesOrder so = buildConfirmedOrder(soId, 5);
        so.setStatus(SalesOrderStatus.CANCELLED);

        when(salesOrderRepository.findWithDetailsByIdAndOrganizationId(soId, orgId)).thenReturn(Optional.of(so));

        assertThatThrownBy(() -> salesOrderService.fulfillSalesOrder(soId, null, principal))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("CANCELLED");
    }

    private SalesOrder buildConfirmedOrder(UUID soId, int qty) {
        SalesOrder so = new SalesOrder();
        so.setId(soId);
        so.setOrganizationId(orgId);
        so.setSoNumber("SO-100");
        so.setCustomer(customer);
        so.setWarehouse(warehouse);
        so.setStatus(SalesOrderStatus.CONFIRMED);
        so.setOrderDate(LocalDate.now());
        so.setCreatedBy(user);

        SalesOrderItem item = new SalesOrderItem();
        item.setId(UUID.randomUUID());
        item.setOrganizationId(orgId);
        item.setSalesOrder(so);
        item.setProduct(product);
        item.setQuantityOrdered(qty);
        item.setQuantityFulfilled(0);
        item.setUnitPrice(new BigDecimal("20.00"));
        item.setLineTotal(new BigDecimal("20.00").multiply(BigDecimal.valueOf(qty)));
        so.getItems().add(item);
        return so;
    }
}
