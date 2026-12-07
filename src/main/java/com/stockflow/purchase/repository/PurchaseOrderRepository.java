package com.stockflow.purchase.repository;

import com.stockflow.purchase.entity.PurchaseOrder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;
import java.util.UUID;

public interface PurchaseOrderRepository
        extends JpaRepository<PurchaseOrder, UUID>, JpaSpecificationExecutor<PurchaseOrder> {

    @Override
    @EntityGraph(attributePaths = {"supplier", "warehouse", "createdBy"})
    Page<PurchaseOrder> findAll(Specification<PurchaseOrder> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"supplier", "warehouse", "createdBy", "items", "items.product"})
    Optional<PurchaseOrder> findWithDetailsByIdAndOrganizationId(UUID id, UUID organizationId);

    boolean existsByOrganizationIdAndPoNumberIgnoreCase(UUID organizationId, String poNumber);

    boolean existsByOrganizationIdAndPoNumberIgnoreCaseAndIdNot(UUID organizationId, String poNumber, UUID id);
}
