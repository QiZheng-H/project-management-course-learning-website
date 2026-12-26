package com.spm.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 运行中的 Swagger 扫描全部业务控制器，只展示已经实现并注册的接口；
 * 尚未实现的 M1 契约只写在 docs/api/openapi-v1.yaml，不进入运行时文档。
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI spmOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("SPM 后端已实现接口")
                        .version("1.1.0")
                        .description("""
                                本页面只展示当前运行代码中已经实现并注册的接口：注册、登录、当前用户与管理员权限探针。
                                课程、选课、题库、组卷、测验、批改与成绩接口尚未实现，不在本页面展示；
                                其契约定稿见仓库 docs/api/openapi-v1.yaml，并标注为“M1 待实现”。
                                """))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("登录接口返回的 JWT，放在 Authorization: Bearer <token> 请求头中")));
    }
}
