package com.stockflow.customer.service;

import com.stockflow.audit.service.AuditService;
import com.stockflow.common.dto.PageResponse;
import com.stockflow.common.exception.ConflictException;
import com.stockflow.common.exception.ResourceNotFoundException;
import com.stockflow.customer.dto.CreateCustomerRequest;
import com.stockflow.customer.dto.CustomerResponse;
import com.stockflow.customer.dto.CustomerSummary;
import com.stockflow.customer.dto.UpdateCustomerRequest;
import com.stockflow.customer.entity.Customer;
import com.stockflow.customer.mapper.CustomerMapper;
import com.stockflow.customer.repository.CustomerRepository;
import com.stockflow.security.TenantContext;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final CustomerMapper customerMapper;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PageResponse<CustomerResponse> listCustomers(String search, Boolean active, Pageable pageable) {
        UUID orgId = TenantContext.requireOrganizationId();

        Specification<Customer> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));

            if (active != null) {
                predicates.add(cb.equal(root.get("active"), active));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("email"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("phone"), "")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<CustomerResponse> page = customerRepository.findAll(spec, pageable).map(customerMapper::toResponse);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public List<CustomerSummary> listActiveOptions() {
        UUID orgId = TenantContext.requireOrganizationId();
        return customerRepository.findAllByOrganizationIdAndActiveTrueOrderByNameAsc(orgId)
                .stream()
                .map(customerMapper::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public CustomerResponse getCustomer(UUID customerId) {
        UUID orgId = TenantContext.requireOrganizationId();
        Customer customer = customerRepository.findByIdAndOrganizationId(customerId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
        return customerMapper.toResponse(customer);
    }

    @Transactional
    public CustomerResponse createCustomer(CreateCustomerRequest request) {
        UUID orgId = TenantContext.requireOrganizationId();
        String normalizedEmail = normalizeEmail(request.email());

        if (normalizedEmail != null && customerRepository.existsByOrganizationIdAndEmailIgnoreCase(orgId, normalizedEmail)) {
            throw new ConflictException("A customer with this email already exists in this organization");
        }

        Customer customer = new Customer();
        customer.setOrganizationId(orgId);
        customer.setName(request.name().trim());
        customer.setEmail(normalizedEmail);
        customer.setPhone(normalizeOptional(request.phone()));
        customer.setBillingAddress(normalizeOptional(request.billingAddress()));
        customer.setShippingAddress(normalizeOptional(request.shippingAddress()));
        customer.setActive(request.active() == null || request.active());
        customer = customerRepository.save(customer);

        auditService.record(
                "CUSTOMER_CREATE",
                "CUSTOMER",
                customer.getId(),
                "Created customer " + customer.getName(),
                Map.of("name", customer.getName())
        );
        return customerMapper.toResponse(customer);
    }

    @Transactional
    public CustomerResponse updateCustomer(UUID customerId, UpdateCustomerRequest request) {
        UUID orgId = TenantContext.requireOrganizationId();
        Customer customer = customerRepository.findByIdAndOrganizationId(customerId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        String normalizedEmail = normalizeEmail(request.email());
        if (normalizedEmail != null
                && customerRepository.existsByOrganizationIdAndEmailIgnoreCaseAndIdNot(orgId, normalizedEmail, customerId)) {
            throw new ConflictException("A customer with this email already exists in this organization");
        }

        customer.setName(request.name().trim());
        customer.setEmail(normalizedEmail);
        customer.setPhone(normalizeOptional(request.phone()));
        customer.setBillingAddress(normalizeOptional(request.billingAddress()));
        customer.setShippingAddress(normalizeOptional(request.shippingAddress()));
        if (request.active() != null) {
            customer.setActive(request.active());
        }
        customer = customerRepository.save(customer);

        auditService.record(
                "CUSTOMER_UPDATE",
                "CUSTOMER",
                customer.getId(),
                "Updated customer " + customer.getName(),
                Map.of("name", customer.getName(), "active", customer.isActive())
        );
        return customerMapper.toResponse(customer);
    }

    @Transactional
    public void deleteCustomer(UUID customerId) {
        UUID orgId = TenantContext.requireOrganizationId();
        Customer customer = customerRepository.findByIdAndOrganizationId(customerId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));

        String name = customer.getName();
        customerRepository.delete(customer);

        auditService.record(
                "CUSTOMER_DELETE",
                "CUSTOMER",
                customerId,
                "Deleted customer " + name,
                Map.of("name", name)
        );
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String normalizeEmail(String value) {
        String normalized = normalizeOptional(value);
        return normalized != null ? normalized.toLowerCase(Locale.ROOT) : null;
    }
}
