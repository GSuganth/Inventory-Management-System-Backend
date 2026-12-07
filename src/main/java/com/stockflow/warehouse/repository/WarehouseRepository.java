package com.stockflow.warehouse.repository;

import com.stockflow.warehouse.entity.Warehouse;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WarehouseRepository extends JpaRepository<Warehouse, UUID>, JpaSpecificationExecutor<Warehouse> {

    Optional<Warehouse> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<Warehouse> findAllByOrganizationIdAndActiveTrueOrderByIsDefaultDescNameAsc(UUID organizationId);

    boolean existsByOrganizationIdAndCodeIgnoreCase(UUID organizationId, String code);

    boolean existsByOrganizationIdAndCodeIgnoreCaseAndIdNot(UUID organizationId, String code, UUID id);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE Warehouse w SET w.isDefault = false WHERE w.organizationId = :orgId AND w.isDefault = true")
    int clearDefaultForOrganization(@Param("orgId") UUID orgId);
}
