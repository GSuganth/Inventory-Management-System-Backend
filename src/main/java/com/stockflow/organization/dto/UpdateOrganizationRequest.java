package com.stockflow.organization.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateOrganizationRequest(
        @NotBlank(message = "Organization name is required")
        @Size(min = 2, max = 150, message = "Organization name must be between 2 and 150 characters")
        String name,

        @NotBlank(message = "Base currency is required")
        @Pattern(regexp = "^[A-Z]{3}$", message = "Base currency must be a 3-letter ISO code")
        String baseCurrency,

        @NotBlank(message = "Timezone is required")
        @Size(max = 64, message = "Timezone must not exceed 64 characters")
        String timezone
) {
}
