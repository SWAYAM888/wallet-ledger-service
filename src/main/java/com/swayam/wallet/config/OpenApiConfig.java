package com.swayam.wallet.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI walletOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Wallet & Ledger Service API")
                .version("1.0.0")
                .description("Double-entry wallet API with idempotent, concurrency-safe transfers. "
                        + "All amounts are integers in minor units (for example paise or cents).")
                .license(new License().name("MIT")));
    }
}
