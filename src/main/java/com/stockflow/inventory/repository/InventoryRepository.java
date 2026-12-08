package com.stockflow.inventory.repository;

import com.stockflow.inventory.entity.Inventory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;
import java.util.UUID;

public interface InventoryRepository extends JpaRepository<Inventory, UUID>, JpaSpecificationExecutor<Inventory> {

    @Override
    @EntityGraph(attributePaths = {"warehouse", "product"})
    Page<Inventory> findAll(Specification<Inventory> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"warehouse", "product"})
    Optional<Inventory> findByIdAndOrganizationId(UUID id, UUID organizationId);

    @EntityGraph(attributePaths = {"warehouse", "product"})
    Optional<Inventory> findByOrganizationIdAndWarehouseIdAndProductId(
            UUID organizationId, UUID warehouseId, UUID productId);
}
