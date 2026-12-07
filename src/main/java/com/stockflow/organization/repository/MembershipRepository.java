package com.stockflow.organization.repository;

import com.stockflow.organization.entity.Membership;
import com.stockflow.organization.entity.MembershipStatus;
import com.stockflow.organization.entity.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MembershipRepository extends JpaRepository<Membership, UUID>, JpaSpecificationExecutor<Membership> {

    @Override
    @EntityGraph(attributePaths = {"user"})
    Page<Membership> findAll(Specification<Membership> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"organization"})
    List<Membership> findAllByUserIdAndStatusOrderByCreatedAtAsc(UUID userId, MembershipStatus status);

    @EntityGraph(attributePaths = {"organization"})
    Optional<Membership> findByUserIdAndOrganizationIdAndStatus(
            UUID userId, UUID organizationId, MembershipStatus status);

    @EntityGraph(attributePaths = {"user"})
    Optional<Membership> findByIdAndOrganizationId(UUID id, UUID organizationId);

    boolean existsByOrganizationIdAndUserId(UUID organizationId, UUID userId);

    long countByOrganizationIdAndRoleAndStatus(UUID organizationId, Role role, MembershipStatus status);
}
