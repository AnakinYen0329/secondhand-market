package com.yensf.market.common;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
/** Swagger/OpenAPI 共用設定：Bearer JWT Authorize。 */
@Configuration
public class OpenApiConfig{
  @Bean OpenAPI openApi(@Value("${spring.application.name:market}") String app){
    return new OpenAPI()
      .info(new Info().title("二手交易平台 API — "+app).version("1.0.0")
        .description("分散式二手交易平台：每件商品只有一件，下單以 Redis 原子預扣防超賣、Kafka 非同步建單。"))
      .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
      .components(new Components().addSecuritySchemes("bearerAuth",
        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
  }
}
