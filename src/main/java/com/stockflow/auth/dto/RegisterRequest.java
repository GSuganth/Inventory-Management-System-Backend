package com.stockflow.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank(message = "Full name is required")
        @Size(min = 2, max = 150, message = "Full name must be between 2 and 150 characters")
        String fullName,

        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email format")
        @Size(max = 255, message = "Email must not exceed 255 characters")
        String email,

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 100, message = "Password must be between 8 and 100 characters")
        String password,

        @NotBlank(message = "Organization name is required")
        @Size(min = 2, max = 150, message = "Organization name must be between 2 and 150 characters")
        String organizationName,

        @Pattern(regexp = "^[A-Z]{3}$", message = "Base currency must be a 3-letter ISO code")
        String baseCurrency,

        @Size(max = 64, message = "Timezone must not exceed 64 characters")
        String timezone
) {
}
