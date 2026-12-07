package com.stockflow.supplier.entity;

import com.stockflow.common.entity.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "suppliers")
public class Supplier extends TenantEntity {

    @Column(name = "name", nullable = false, length = 180)
    private String name;

    @Column(name = "contact_name", length = 120)
    private String contactName;

    @Column(name = "email", length = 255)
    private String email;

    @Column(name = "phone", length = 30)
    private String phone;

    @Column(name = "address", columnDefinition = "TEXT")
    private String address;

    @Column(name = "tax_id", length = 64)
    private String taxId;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
