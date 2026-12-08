package com.stockflow.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockflow.auth.dto.RegisterRequest;
import com.stockflow.product.dto.CreateProductRequest;
import com.stockflow.support.TestDatabaseCleaner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiValidationAndOpenApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TestDatabaseCleaner databaseCleaner;

    @BeforeEach
    void cleanDatabase() {
        databaseCleaner.cleanAll();
    }

    @Test
    void validationErrors_and_openApiSpec_doNotExposeSensitiveInternals() throws Exception {
        // 1. Register validation returns structured 400 fieldErrors without stack traces
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(
                                "", "not-an-email", "short", "", "US", "UTC"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.password").exists())
                .andExpect(content().string(not(containsString("Exception"))))
                .andExpect(content().string(not(containsString("at com.stockflow"))));

        // 2. Register valid user & test product Bean Validation
        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(
                                "Owner", "owner@stockflow.io", "StrongPass123!", "Spec Corp", "USD", "UTC"))))
                .andExpect(status().isCreated())
                .andReturn();
        String token = objectMapper.readTree(regResult.getResponse().getContentAsString()).get("accessToken").asText();

        mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateProductRequest(
                                null, "", null, "", null, "", new BigDecimal("-5.00"), new BigDecimal("-1.00"), -1, true))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.sku").exists())
                .andExpect(jsonPath("$.fieldErrors.costPrice").exists())
                .andExpect(jsonPath("$.fieldErrors.sellingPrice").exists())
                .andExpect(jsonPath("$.fieldErrors.defaultReorderLevel").exists());

        // 3. Unauthenticated access returns clean 401 JSON
        mockMvc.perform(get("/api/v1/dashboard/summary"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").isNotEmpty());

        // 4. OpenAPI docs expose JWT BearerAuth scheme and all core API paths
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.BearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/v1/products']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/inventory/transfers']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/purchase-orders']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/sales-orders']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/dashboard/summary']").exists());
    }
}
