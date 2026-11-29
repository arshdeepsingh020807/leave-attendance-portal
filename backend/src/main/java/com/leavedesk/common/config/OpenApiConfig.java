package com.leavedesk.common.config;

import java.util.List;
import java.util.Set;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem.HttpMethod;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;

/**
 * Title, description and security schemes of the generated OpenAPI document (served at /api/openapi outside
 * production and committed as docs/openapi.json). Every operation needs the session cookie except the public
 * sign-in endpoints; every state-changing operation also needs the CSRF header.
 */
@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

    static final String SESSION = "session";
    static final String CSRF = "csrf";
    private static final Set<String> PUBLIC = Set.of("/api/auth/login", "/api/auth/forgot-password",
            "/api/auth/reset-password", "/api/auth/csrf", "/api/auth/config");
    private static final Set<HttpMethod> SAFE = Set.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.OPTIONS);

    @Bean
    OpenAPI leaveDeskOpenApi() {
        return new OpenAPI()
                .info(new Info().title("LeaveDesk API").version("1.0.0").description("""
                        REST API of LeaveDesk, the leave and attendance management portal. Sign in with \
                        POST /api/auth/login; the server keeps the session and returns it in the HttpOnly LDSESSION \
                        cookie. State-changing requests must echo the XSRF-TOKEN cookie in the X-XSRF-TOKEN header. \
                        Errors use RFC 9457 problem details with a stable `code`. See API_DOCUMENTATION.md."""))
                .servers(List.of(new Server().url("/").description("Same origin as the web app")))
                .components(new Components()
                        .addSecuritySchemes(SESSION, new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE).name("LDSESSION")
                                .description("Session cookie set by POST /api/auth/login."))
                        .addSecuritySchemes(CSRF, new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER).name("X-XSRF-TOKEN")
                                .description("Value of the XSRF-TOKEN cookie (issued by GET /api/auth/csrf and "
                                        + "rotated at sign-in), required on POST, PUT, PATCH and DELETE.")));
    }

    @Bean
    OpenApiCustomizer securityRequirements() {
        return api -> api.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
            SecurityRequirement requirement = new SecurityRequirement();
            if (!PUBLIC.contains(path)) {
                requirement.addList(SESSION);
            }
            if (!SAFE.contains(method)) {
                requirement.addList(CSRF);
            }
            operation.setSecurity(requirement.isEmpty() ? List.of() : List.of(requirement));
        }));
    }
}
