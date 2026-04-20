package com.rag.system.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * SpringDoc OpenAPI (Swagger UI) configuration.
 *
 * Swagger UI available at: http://localhost:8080/swagger-ui.html
 * OpenAPI JSON spec at:    http://localhost:8080/v3/api-docs
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI ragOpenAPI() {
        return new OpenAPI()
            .info(new Info()
                .title("RAG System API")
                .version("1.0.0")
                .description("Retrieval-Augmented Generation system — Spring Boot 3 / LangChain4j / Qdrant")
                .contact(new Contact()
                    .name("RAG System")
                    .email("admin@example.com")))
            // Phase 5: JWT bearer auth scheme shown in Swagger UI
            .addSecurityItem(new SecurityRequirement().addList("Bearer Authentication"))
            .components(new Components()
                .addSecuritySchemes("Bearer Authentication",
                    new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")
                        .description("Provide a valid JWT token. Phase 5+ only.")));
    }
}
