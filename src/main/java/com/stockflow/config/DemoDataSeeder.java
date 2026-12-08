package com.stockflow.config;

import com.stockflow.category.entity.Category;
import com.stockflow.category.repository.CategoryRepository;
import com.stockflow.customer.entity.Customer;
import com.stockflow.customer.repository.CustomerRepository;
import com.stockflow.inventory.entity.Inventory;
import com.stockflow.inventory.entity.MovementType;
import com.stockflow.inventory.entity.ReferenceType;
import com.stockflow.inventory.entity.StockMovement;
import com.stockflow.inventory.repository.InventoryRepository;
import com.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.organization.entity.Membership;
import com.stockflow.organization.entity.MembershipStatus;
import com.stockflow.organization.entity.Organization;
import com.stockflow.organization.entity.Role;
import com.stockflow.organization.repository.MembershipRepository;
import com.stockflow.organization.repository.OrganizationRepository;
import com.stockflow.product.entity.Product;
import com.stockflow.product.repository.ProductRepository;
import com.stockflow.purchase.entity.PurchaseOrder;
import com.stockflow.purchase.entity.PurchaseOrderItem;
import com.stockflow.purchase.entity.PurchaseOrderStatus;
import com.stockflow.purchase.repository.PurchaseOrderRepository;
import com.stockflow.sales.entity.SalesOrder;
import com.stockflow.sales.entity.SalesOrderItem;
import com.stockflow.sales.entity.SalesOrderStatus;
import com.stockflow.sales.repository.SalesOrderRepository;
import com.stockflow.supplier.entity.Supplier;
import com.stockflow.supplier.repository.SupplierRepository;
import com.stockflow.user.entity.User;
import com.stockflow.user.repository.UserRepository;
import com.stockflow.warehouse.entity.Warehouse;
import com.stockflow.warehouse.repository.WarehouseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Opt-in demo dataset loader for portfolio and cloud preview deployments.
 * Enabled only when {@code app.seed-demo-data=true} (env: {@code SEED_DEMO_DATA=true}).
 * All names, emails (.example), and addresses are strictly fictional.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.seed-demo-data", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {

    private static final String DEMO_ORG_SLUG = "stockflow-demo";
    private static final String DEMO_OWNER_EMAIL = "demo.owner@stockflow-demo.example";
    private static final String DEMO_MANAGER_EMAIL = "demo.manager@stockflow-demo.example";

    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final CategoryRepository categoryRepository;
    private final WarehouseRepository warehouseRepository;
    private final ProductRepository productRepository;
    private final SupplierRepository supplierRepository;
    private final CustomerRepository customerRepository;
    private final InventoryRepository inventoryRepository;
    private final StockMovementRepository stockMovementRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.demo-password:DemoPass123!}")
    private String demoPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (organizationRepository.existsBySlug(DEMO_ORG_SLUG)
                || userRepository.existsByEmailIgnoreCase(DEMO_OWNER_EMAIL)) {
            log.info("Demo seed data already exists; skipping.");
            return;
        }

        Organization org = createOrganization();
        UUID orgId = org.getId();

        User owner = createUser(DEMO_OWNER_EMAIL, "Alex Rivera", "+1-555-0101");
        User manager = createUser(DEMO_MANAGER_EMAIL, "Jordan Lee", "+1-555-0102");
        createMembership(org, owner, Role.OWNER);
        createMembership(org, manager, Role.MANAGER);

        Category hardware = createCategory(orgId, "Hardware & Peripherals", "Keyboards, monitors, and workstation accessories");
        Category networking = createCategory(orgId, "Networking Equipment", "Routers, switches, and structured cabling");

        Warehouse centralWh = createWarehouse(orgId, "WH-CENTRAL", "Central Distribution Hub", "100 Commerce Way, Demo City", true);
        Warehouse eastWh = createWarehouse(orgId, "WH-EAST", "East Fulfillment Center", "450 Harbor Blvd, Demo Port", false);

        Product keyboard = createProduct(orgId, hardware, "SF-KBD-101", "Mechanical Keyboard Pro", "PCS", "55.00", "99.00", 15);
        Product monitor = createProduct(orgId, hardware, "SF-MON-204", "27-Inch IPS Monitor", "PCS", "180.00", "299.00", 10);
        Product router = createProduct(orgId, networking, "SF-RTR-308", "Enterprise Wi-Fi 6 Router", "PCS", "110.00", "189.00", 12);
        Product cable = createProduct(orgId, networking, "SF-CBL-412", "Cat6A Ethernet Pack (10m)", "BOX", "18.00", "35.00", 20);

        Supplier apexSupplier = createSupplier(orgId, "Apex Electronics Wholesale", "Morgan Chen", "orders@apex-wholesale.example", "+1-555-0140", "TAX-DEMO-881");
        createSupplier(orgId, "Pacific Component Supply", "Taylor Brooks", "supply@pacific-components.example", "+1-555-0141", "TAX-DEMO-882");

        Customer northwindCustomer = createCustomer(orgId, "Northwind Office Systems", "purchasing@northwind-office.example", "+1-555-0180", "220 Market St, Demo City");
        createCustomer(orgId, "Summit Retail Group", "ops@summit-retail.example", "+1-555-0181", "780 Ridge Ave, Demo Port");

        PurchaseOrder receivedPo = createPurchaseOrder(orgId, "PO-DEMO-1001", apexSupplier, centralWh, owner,
                PurchaseOrderStatus.RECEIVED, LocalDate.now().minusDays(7), Instant.now().minus(5, ChronoUnit.DAYS),
                List.of(
                        new OrderLine(keyboard, 50, 50, new BigDecimal("55.00")),
                        new OrderLine(monitor, 25, 25, new BigDecimal("180.00")),
                        new OrderLine(router, 15, 15, new BigDecimal("110.00"))
                ));

        createPurchaseOrder(orgId, "PO-DEMO-1002", apexSupplier, eastWh, manager,
                PurchaseOrderStatus.ORDERED, LocalDate.now().minusDays(1), null,
                List.of(new OrderLine(cable, 40, 0, new BigDecimal("18.00"))));

        SalesOrder fulfilledSo = createSalesOrder(orgId, "SO-DEMO-1001", northwindCustomer, centralWh, manager,
                SalesOrderStatus.FULFILLED, LocalDate.now().minusDays(2), Instant.now().minus(1, ChronoUnit.DAYS),
                List.of(
                        new OrderLine(keyboard, 12, 12, new BigDecimal("99.00")),
                        new OrderLine(monitor, 5, 5, new BigDecimal("299.00")),
                        new OrderLine(router, 8, 8, new BigDecimal("189.00"))
                ));

        createInventoryAndMovement(orgId, centralWh, keyboard, 38, 15, owner, receivedPo.getId(), fulfilledSo.getId(), 50, 12);
        createInventoryAndMovement(orgId, centralWh, monitor, 20, 10, owner, receivedPo.getId(), fulfilledSo.getId(), 25, 5);
        // Intentionally low stock (7 <= reorder level 12) so Dashboard Low Stock alerts render immediately
        createInventoryAndMovement(orgId, centralWh, router, 7, 12, owner, receivedPo.getId(), fulfilledSo.getId(), 15, 8);

        Inventory eastCableInv = new Inventory();
        eastCableInv.setOrganizationId(orgId);
        eastCableInv.setWarehouse(eastWh);
        eastCableInv.setProduct(cable);
        eastCableInv.setQuantityOnHand(45);
        eastCableInv.setQuantityReserved(0);
        eastCableInv.setReorderLevel(20);
        inventoryRepository.save(eastCableInv);

        recordMovement(orgId, eastWh, cable, MovementType.ADJUSTMENT_IN, 45, 0, 45,
                ReferenceType.MANUAL_ADJUSTMENT, null, "Initial demo warehouse stock", manager);

        log.info("Seeded StockFlow demo organization '{}' with demo owner '{}'.", DEMO_ORG_SLUG, DEMO_OWNER_EMAIL);
    }

    private Organization createOrganization() {
        Organization org = new Organization();
        org.setName("StockFlow Demo Supply");
        org.setSlug(DEMO_ORG_SLUG);
        org.setBaseCurrency("USD");
        org.setTimezone("UTC");
        org.setActive(true);
        return organizationRepository.save(org);
    }

    private User createUser(String email, String fullName, String phone) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(demoPassword));
        user.setFullName(fullName);
        user.setPhone(phone);
        user.setActive(true);
        return userRepository.save(user);
    }

    private void createMembership(Organization org, User user, Role role) {
        Membership membership = new Membership();
        membership.setOrganization(org);
        membership.setUser(user);
        membership.setRole(role);
        membership.setStatus(MembershipStatus.ACTIVE);
        membershipRepository.save(membership);
    }

    private Category createCategory(UUID orgId, String name, String description) {
        Category category = new Category();
        category.setOrganizationId(orgId);
        category.setName(name);
        category.setDescription(description);
        category.setActive(true);
        return categoryRepository.save(category);
    }

    private Warehouse createWarehouse(UUID orgId, String code, String name, String address, boolean isDefault) {
        Warehouse warehouse = new Warehouse();
        warehouse.setOrganizationId(orgId);
        warehouse.setCode(code);
        warehouse.setName(name);
        warehouse.setAddress(address);
        warehouse.setDefault(isDefault);
        warehouse.setActive(true);
        return warehouseRepository.save(warehouse);
    }

    private Product createProduct(UUID orgId, Category category, String sku, String name,
                                  String uom, String cost, String price, int reorderLevel) {
        Product product = new Product();
        product.setOrganizationId(orgId);
        product.setCategory(category);
        product.setSku(sku);
        product.setName(name);
        product.setUnitOfMeasure(uom);
        product.setCostPrice(new BigDecimal(cost));
        product.setSellingPrice(new BigDecimal(price));
        product.setDefaultReorderLevel(reorderLevel);
        product.setActive(true);
        return productRepository.save(product);
    }

    private Supplier createSupplier(UUID orgId, String name, String contactName,
                                    String email, String phone, String taxId) {
        Supplier supplier = new Supplier();
        supplier.setOrganizationId(orgId);
        supplier.setName(name);
        supplier.setContactName(contactName);
        supplier.setEmail(email);
        supplier.setPhone(phone);
        supplier.setTaxId(taxId);
        supplier.setActive(true);
        return supplierRepository.save(supplier);
    }

    private Customer createCustomer(UUID orgId, String name, String email, String phone, String address) {
        Customer customer = new Customer();
        customer.setOrganizationId(orgId);
        customer.setName(name);
        customer.setEmail(email);
        customer.setPhone(phone);
        customer.setBillingAddress(address);
        customer.setShippingAddress(address);
        customer.setActive(true);
        return customerRepository.save(customer);
    }

    private PurchaseOrder createPurchaseOrder(UUID orgId, String poNumber, Supplier supplier, Warehouse warehouse,
                                              User createdBy, PurchaseOrderStatus status, LocalDate orderDate,
                                              Instant receivedAt, List<OrderLine> lines) {
        PurchaseOrder po = new PurchaseOrder();
        po.setOrganizationId(orgId);
        po.setPoNumber(poNumber);
        po.setSupplier(supplier);
        po.setWarehouse(warehouse);
        po.setStatus(status);
        po.setOrderDate(orderDate);
        po.setExpectedDate(orderDate.plusDays(5));
        po.setReceivedAt(receivedAt);
        po.setCreatedBy(createdBy);

        BigDecimal subtotal = BigDecimal.ZERO;
        for (OrderLine line : lines) {
            BigDecimal lineTotal = line.unitPrice().multiply(BigDecimal.valueOf(line.ordered()));
            PurchaseOrderItem item = new PurchaseOrderItem();
            item.setOrganizationId(orgId);
            item.setPurchaseOrder(po);
            item.setProduct(line.product());
            item.setQuantityOrdered(line.ordered());
            item.setQuantityReceived(line.processed());
            item.setUnitCost(line.unitPrice());
            item.setLineTotal(lineTotal);
            po.getItems().add(item);
            subtotal = subtotal.add(lineTotal);
        }
        po.setSubtotal(subtotal);
        po.setTaxAmount(BigDecimal.ZERO);
        po.setTotalAmount(subtotal);
        return purchaseOrderRepository.save(po);
    }

    private SalesOrder createSalesOrder(UUID orgId, String soNumber, Customer customer, Warehouse warehouse,
                                        User createdBy, SalesOrderStatus status, LocalDate orderDate,
                                        Instant fulfilledAt, List<OrderLine> lines) {
        SalesOrder so = new SalesOrder();
        so.setOrganizationId(orgId);
        so.setSoNumber(soNumber);
        so.setCustomer(customer);
        so.setWarehouse(warehouse);
        so.setStatus(status);
        so.setOrderDate(orderDate);
        so.setFulfilledAt(fulfilledAt);
        so.setCreatedBy(createdBy);

        BigDecimal subtotal = BigDecimal.ZERO;
        for (OrderLine line : lines) {
            BigDecimal lineTotal = line.unitPrice().multiply(BigDecimal.valueOf(line.ordered()));
            SalesOrderItem item = new SalesOrderItem();
            item.setOrganizationId(orgId);
            item.setSalesOrder(so);
            item.setProduct(line.product());
            item.setQuantityOrdered(line.ordered());
            item.setQuantityFulfilled(line.processed());
            item.setUnitPrice(line.unitPrice());
            item.setLineTotal(lineTotal);
            so.getItems().add(item);
            subtotal = subtotal.add(lineTotal);
        }
        so.setSubtotal(subtotal);
        so.setTaxAmount(BigDecimal.ZERO);
        so.setTotalAmount(subtotal);
        return salesOrderRepository.save(so);
    }

    private void createInventoryAndMovement(UUID orgId, Warehouse warehouse, Product product,
                                            int currentQty, int reorderLevel, User actor,
                                            UUID poId, UUID soId, int receivedQty, int shippedQty) {
        Inventory inventory = new Inventory();
        inventory.setOrganizationId(orgId);
        inventory.setWarehouse(warehouse);
        inventory.setProduct(product);
        inventory.setQuantityOnHand(currentQty);
        inventory.setQuantityReserved(0);
        inventory.setReorderLevel(reorderLevel);
        inventoryRepository.save(inventory);

        recordMovement(orgId, warehouse, product, MovementType.PURCHASE_RECEIPT,
                receivedQty, 0, receivedQty, ReferenceType.PURCHASE_ORDER, poId, "Demo PO receipt", actor);
        recordMovement(orgId, warehouse, product, MovementType.SALES_SHIPMENT,
                -shippedQty, receivedQty, currentQty, ReferenceType.SALES_ORDER, soId, "Demo SO fulfillment", actor);
    }

    private void recordMovement(UUID orgId, Warehouse warehouse, Product product, MovementType type,
                                int delta, int before, int after, ReferenceType refType,
                                UUID refId, String reason, User actor) {
        StockMovement movement = new StockMovement();
        movement.setOrganizationId(orgId);
        movement.setWarehouse(warehouse);
        movement.setProduct(product);
        movement.setMovementType(type);
        movement.setQuantityDelta(delta);
        movement.setQuantityBefore(before);
        movement.setQuantityAfter(after);
        movement.setReferenceType(refType);
        movement.setReferenceId(refId);
        movement.setReason(reason);
        movement.setPerformedBy(actor);
        stockMovementRepository.save(movement);
    }

    private record OrderLine(Product product, int ordered, int processed, BigDecimal unitPrice) {
    }
}
