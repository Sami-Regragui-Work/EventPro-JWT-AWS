package com.eventpro.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
    private static final String BASIC_AUTH = "basicAuth";

    @Bean
    OpenAPI eventProOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("EventPro API")
                        .version("1.0"))
                .addSecurityItem(new SecurityRequirement().addList(OpenApiConfig.BASIC_AUTH))
                .components(new Components().addSecuritySchemes(OpenApiConfig.BASIC_AUTH,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("basic")
                                .description("Database-backed HTTP Basic credentials")));
    }
}
