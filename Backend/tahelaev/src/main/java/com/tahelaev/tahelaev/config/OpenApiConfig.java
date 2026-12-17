package com.tahelaev.tahelaev.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.ExternalDocumentation;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    public static final String SESSION_SECURITY_SCHEME = "sessionCookie";

    @Bean
    public OpenAPI tahelaevOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("TäheLaev REST API")
                        .version("1.0.0")
                        .description("""
                                REST API for **TäheLaev**, a multi-tenant Fleet-as-a-Service (FaaS) platform for \
                                autonomous medicine delivery robots.

                                ### Authentication & Authorization
                                - Authentication uses a server-side HTTP session cookie (`JSESSIONID`). Call \
                                `POST /api/auth/login` first; Swagger UI sends the cookie automatically on subsequent requests.
                                - Public endpoints: `POST /api/auth/login`, `POST /api/auth/logout`, `GET /api/auth/me`, \
                                and `POST /api/users/end-users`.
                                - Roles: `PLATFORM_ADMIN` (onboards hospitals, platform fees, global read-only support), \
                                `SYSTEM_ADMIN` (manages own hospital fleet, dispatch, alerts, controls), and \
                                `END_USER` (creates, tracks, and cancels own orders).
                                - **Tenant isolation (BR10):** Unauthenticated calls return `401`, unauthorized roles \
                                return `403`, and cross-hospital resource access returns `404`.

                                ### Real-Time Updates
                                Streaming endpoints (`/api/fleets/{fleetId}/dashboard/stream` and \
                                `/api/parcels/{id}/events`) use **Server-Sent Events (SSE)** (`text/event-stream`).""")
                        .contact(new Contact()
                                .name("TäheLaev Team — TQS Group 1")
                                .url("https://github.com/Haerdy/TQS-Project-Group-1")))
                .externalDocs(new ExternalDocumentation()
                        .description("Project Repository & Documentation")
                        .url("https://github.com/Haerdy/TQS-Project-Group-1"))
                .servers(List.of(
                        new Server().url("/").description("Current host (local or deployed)")))
                .components(new Components()
                        .addSecuritySchemes(SESSION_SECURITY_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name("JSESSIONID")
                                .description("HTTP session cookie issued by POST /api/auth/login")))
                .addSecurityItem(new SecurityRequirement().addList(SESSION_SECURITY_SCHEME))
                .tags(List.of(
                        new Tag().name("Authentication").description("Session login, logout, and current user identity."),
                        new Tag().name("Users").description("End-user registration and user directory lookup."),
                        new Tag().name("Fleets").description("Hospital onboarding, fleet lookup, and institutional pricing policies."),
                        new Tag().name("Fleet Dashboard").description("Live operational dashboard, summary metrics, active orders, and SSE updates."),
                        new Tag().name("Robots").description("Robot CRUD, lifecycle transitions, telemetry, operational controls, and malfunctions."),
                        new Tag().name("Parcels").description("Delivery order creation, tracking, SSE status stream, cancellation, and dispatch overrides."),
                        new Tag().name("Pricing & Reports").description("Itemized price previews, platform fee policies, and monthly revenue reports."),
                        new Tag().name("Alerts").description("Operational fleet alerts, history, acknowledgement, and delay checks."),
                        new Tag().name("Simulation").description("Deterministic telemetry simulator for routes, ticks, and malfunction injection.")));
    }
}
