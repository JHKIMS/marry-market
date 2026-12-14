package com.marrymarket.identity

import com.fasterxml.jackson.databind.ObjectMapper
import com.marrymarket.common.web.ApiError
import jakarta.servlet.DispatcherType
import jakarta.servlet.http.HttpServletResponse
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.access.AccessDeniedHandler

@Configuration
@EnableConfigurationProperties(AccessProperties::class)
class ApiSecurityConfiguration {
    @Bean
    internal fun apiSecurity(
        http: HttpSecurity,
        properties: AccessProperties,
        mapper: ObjectMapper,
        testLogin: ObjectProvider<TestCustomerLogin>,
        sessions: ObjectProvider<CustomerSessionIntrospector>,
    ): SecurityFilterChain {
        val localLogin = testLogin.ifAvailable
        val access = AccessProperties(properties.accounts + localLogin?.accounts.orEmpty())
        val bearerChallenge = BearerTokenAuthenticationEntryPoint()
        val unauthenticated = AuthenticationEntryPoint { request, response, exception ->
            bearerChallenge.commence(request, response, exception)
            writeError(response, HttpStatus.UNAUTHORIZED, mapper)
        }
        val forbidden = AccessDeniedHandler { _, response, _ ->
            writeError(response, HttpStatus.FORBIDDEN, mapper)
        }

        http
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .exceptionHandling {
                it.authenticationEntryPoint(unauthenticated)
                it.accessDeniedHandler(forbidden)
            }
            .authorizeHttpRequests {
                it.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                if (localLogin != null) it.requestMatchers(HttpMethod.POST, TestCustomerLogin.PATH).permitAll()
                it.requestMatchers(HttpMethod.POST, "/api/customers", "/api/customers/sessions").permitAll()
                it.requestMatchers("/api/customers/me", "/api/customers/me/password", "/api/customers/sessions/current").hasRole("CUSTOMER")
                it.requestMatchers(
                    HttpMethod.GET,
                    "/api/categories", "/api/products", "/api/products/{id}", "/api/products/{id}/slots",
                    "/api/products/{id}/reviews", "/api/products/{id}/supplement",
                    "/actuator/health", "/v3/api-docs", "/v3/api-docs/swagger-config",
                    "/swagger-ui.html", "/swagger-ui/**",
                ).permitAll()
                it.requestMatchers("/api/admin/**", "/actuator/metrics", "/actuator/metrics/**").hasRole("ADMIN")
                it.requestMatchers("/api/quotes", "/api/orders", "/api/orders/**", "/api/reservations", "/api/reservations/**")
                    .hasRole("CUSTOMER")
                it.requestMatchers("/api/products/{id}/reviews", "/api/products/{id}/reviews/mine", "/api/reviews/{id}")
                    .hasRole("CUSTOMER")
                it.anyRequest().denyAll()
            }
            .oauth2ResourceServer {
                it.authenticationEntryPoint(unauthenticated)
                it.opaqueToken { opaque -> opaque.introspector(ConfiguredTokenIntrospector(access, sessions.ifAvailable)) }
            }

        return http.build()
    }

    private fun writeError(response: HttpServletResponse, status: HttpStatus, mapper: ObjectMapper) {
        response.status = status.value()
        response.contentType = MediaType.APPLICATION_JSON_VALUE
        mapper.writeValue(response.outputStream, ApiError.forStatus(status))
    }
}
