package com.ucsal.gateway.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("API Gateway - Monitoria UCSAL")
                        .description("Ponto de entrada único da arquitetura de microserviços do Sistema de Monitoria UCSAL. " +
                                "Responsável pelo roteamento, validação de JWT e orquestração de serviços.")
                        .version("1.0")
                        .contact(new Contact()
                                .name("UCSAL - Universidade Católica do Salvador")
                                .email("monitoria@ucsal.edu.br")))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Informe o token JWT obtido no endpoint /api/auth/login")));
    }
}
