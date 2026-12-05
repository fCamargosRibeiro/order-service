package com.orderservice.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI serviceOrdersOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Service Orders API")
                .description("API que cadastra ordens de serviço.")
                .version("1.0.0")
                .contact(new Contact().name("Felipe Ribeiro").email("28111750+fCamargosRibeiro@users.noreply.github.com")));
    }
}
