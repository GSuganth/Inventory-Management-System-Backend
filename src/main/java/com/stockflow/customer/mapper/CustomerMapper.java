package com.stockflow.customer.mapper;

import com.stockflow.customer.dto.CustomerResponse;
import com.stockflow.customer.dto.CustomerSummary;
import com.stockflow.customer.entity.Customer;
import org.springframework.stereotype.Component;

@Component
public class CustomerMapper {

    public CustomerResponse toResponse(Customer customer) {
        return new CustomerResponse(
                customer.getId(),
                customer.getName(),
                customer.getEmail(),
                customer.getPhone(),
                customer.getBillingAddress(),
                customer.getShippingAddress(),
                customer.isActive(),
                customer.getCreatedAt(),
                customer.getUpdatedAt()
        );
    }

    public CustomerSummary toSummary(Customer customer) {
        return new CustomerSummary(customer.getId(), customer.getName());
    }
}
