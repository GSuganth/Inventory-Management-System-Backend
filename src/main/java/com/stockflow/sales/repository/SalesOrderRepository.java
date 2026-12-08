package com.stockflow.sales.repository;

import com.stockflow.sales.entity.SalesOrder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;
import java.util.UUID;

public interface SalesOrderRepository
        extends JpaRepository<SalesOrder, UUID>, JpaSpecificationExecutor<SalesOrder> {

    @Override
    @EntityGraph(attributePaths = {"customer", "warehouse", "createdBy"})
    Page<SalesOrder> findAll(Specification<SalesOrder> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"customer", "warehouse", "createdBy", "items", "items.product"})
    Optional<SalesOrder> findWithDetailsByIdAndOrganizationId(UUID id, UUID organizationId);

    boolean existsByOrganizationIdAndSoNumberIgnoreCase(UUID organizationId, String soNumber);

    boolean existsByOrganizationIdAndSoNumberIgnoreCaseAndIdNot(UUID organizationId, String soNumber, UUID id);
}
