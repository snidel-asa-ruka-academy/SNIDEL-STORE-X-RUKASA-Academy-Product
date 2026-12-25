package com.snidel.store.shared.config;

import com.snidel.store.carrier.config.GhnProperties;
import com.snidel.store.shared.security.LockedAccountFilter;
import com.snidel.store.shared.security.UserAuthSnapshot;
import com.snidel.store.shared.security.UserAuthorityProvider;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jwt.SignedJWT;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties({CorsProperties.class, FirebaseAuthProperties.class, StaffJwtProperties.class, GhnProperties.class})
@RequiredArgsConstructor
public class SecurityConfig {

    private static final String STAFF_JWT_ISSUER = "snidel-staff-auth";
    private static final String STAFF_HMAC_ALGORITHM = "HmacSHA256";

    private final JsonMapper jsonMapper;
    private final LockedAccountFilter lockedAccountFilter;

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            ObjectProvider<UserAuthorityProvider> authorityProvider
    ) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, res, authEx) -> writeProblem(
                                req, res, HttpStatus.UNAUTHORIZED,
                                "Chưa xác thực",
                                "Bạn cần đăng nhập để thực hiện thao tác này.",
                                "UNAUTHORIZED"
                        ))
                        .accessDeniedHandler((req, res, deniedEx) -> writeProblem(
                                req, res, HttpStatus.FORBIDDEN,
                                "Không đủ quyền",
                                "Bạn không có quyền thực hiện thao tác này.",
                                "FORBIDDEN"
                        ))
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter(authorityProvider)))
                        .authenticationEntryPoint((req, res, authEx) -> writeProblem(
                                req, res, HttpStatus.UNAUTHORIZED,
                                "Token không hợp lệ",
                                "Phiên đăng nhập không hợp lệ hoặc đã hết hạn.",
                                "UNAUTHORIZED"
                        ))
                        .accessDeniedHandler((req, res, deniedEx) -> writeProblem(
                                req, res, HttpStatus.FORBIDDEN,
                                "Không đủ quyền",
                                "Bạn không có quyền thực hiện thao tác này.",
                                "FORBIDDEN"
                        ))
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/actuator/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/products/*/reviews/eligibility").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/lookbooks/me").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/gifts/me").authenticated()
                        .requestMatchers("/api/v1/lookbooks/referrals/**").authenticated()
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/categories",
                                "/api/v1/gifts/*",
                                "/api/v1/fit-check/*",
                                "/api/v1/lookbooks/feed",
                                "/api/v1/lookbooks/*",
                                "/api/v1/challenges/active",
                                "/api/v1/promotions/active",
                                "/api/v1/locations",
                                "/api/v1/cms/blocks",
                                "/api/v1/styling-appointments/slots",
                                "/api/v1/products",
                                "/api/v1/products/*/reviews",
                                "/api/v1/products/*/reviews/summary",
                                "/api/v1/products/*/availability",
                                "/api/v1/products/*/size-twin",
                                "/api/v1/products/**",
                                "/api/v1/orders/shipping-quote",
                                "/api/v1/orders/*/returns",
                                "/api/v1/reservations/*",
                                "/api/v1/realtime/orders/*/stream",
                                "/api/v1/admin/realtime/stream",
                                "/api/v1/vouchers/active",
                                "/api/v1/voice/status"
                        ).permitAll()
                        .requestMatchers(HttpMethod.DELETE,
                                "/api/v1/reservations/*"
                        ).permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/gifts/*/claim",
                                "/api/v1/fit-check",
                                "/api/v1/fit-check/*/votes",
                                "/api/v1/orders/guest",
                                "/api/v1/orders/guest/lookup",
                                "/api/v1/orders/guest/payment-status",
                                "/api/v1/orders/guest/cancel",
                                "/api/v1/orders/guest/payment/retry",
                                "/api/v1/orders/guest/realtime-ticket",
                                "/api/v1/reservations",
                                "/api/v1/returns",
                                "/api/v1/restock-subscriptions",
                                "/api/v1/vouchers/preview",
                                "/api/v1/promotions/evaluate",
                                "/api/v1/payments/sepay/webhook",
                                "/api/v1/webhooks/carriers/ghn",
                                "/api/v1/events/batch",
                                "/api/v1/staff/auth/login",
                                "/api/v1/voice/stylist",
                                "/api/v1/voice/chat-stream",
                                "/api/v1/voice/voice-tts",
                                "/api/v1/voice/chat-tts",
                                "/api/v1/voice/image-stylist",
                                "/api/v1/voice/actions/*",
                                "/api/v1/try-on",
                                "/api/v1/mcp"
                        ).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/staff/auth/change-password").hasAnyRole("STAFF", "CSKH", "MERCHANDISER", "ADMIN")
                        .requestMatchers("/api/v1/staff/auth/mfa/**").hasAnyRole("STAFF", "CSKH", "MERCHANDISER", "ADMIN")
                        .requestMatchers("/api/v1/admin/users/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/admin/audit-logs/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/admin/outbox/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/admin/observability/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/admin/customers/*/store-credit/adjust").hasRole("ADMIN")
                        .requestMatchers("/api/v1/admin/insights/**").hasAnyRole("ADMIN", "MERCHANDISER")
                        .requestMatchers("/api/v1/admin/lookbooks/**").hasAnyRole("ADMIN", "MERCHANDISER")
                        .requestMatchers("/api/v1/admin/**").hasAnyRole("STAFF", "CSKH", "MERCHANDISER", "ADMIN")
                        .anyRequest().authenticated()
                )
                .addFilterAfter(lockedAccountFilter, BearerTokenAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public JwtEncoder staffJwtEncoder(StaffJwtProperties staffJwtProps) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(staffSecretKey(staffJwtProps)));
    }

    @Bean
    public JwtDecoder jwtDecoder(FirebaseAuthProperties firebaseProps, StaffJwtProperties staffJwtProps) {
        NimbusJwtDecoder firebaseDecoder = NimbusJwtDecoder.withJwkSetUri(firebaseProps.jwkSetUri()).build();
        String expectedIssuer = "https://securetoken.google.com/" + firebaseProps.projectId();
        OAuth2TokenValidator<Jwt> withIssuer = JwtValidators.createDefaultWithIssuer(expectedIssuer);
        OAuth2TokenValidator<Jwt> withAudience = jwt -> {
            List<String> audiences = jwt.getAudience();
            if (audiences != null && audiences.contains(firebaseProps.projectId())) {
                return OAuth2TokenValidatorResult.success();
            }
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "Audience không khớp Firebase project", null)
            );
        };
        firebaseDecoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(withIssuer, withAudience));

        NimbusJwtDecoder staffDecoder = NimbusJwtDecoder.withSecretKey(staffSecretKey(staffJwtProps))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        staffDecoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(STAFF_JWT_ISSUER));

        return token -> STAFF_JWT_ISSUER.equals(readIssuer(token))
                ? staffDecoder.decode(token)
                : firebaseDecoder.decode(token);
    }

    private static String readIssuer(String token) {
        try {
            return SignedJWT.parse(token).getJWTClaimsSet().getIssuer();
        } catch (ParseException ex) {
            throw new JwtException("Token không hợp lệ.", ex);
        }
    }

    private static SecretKey staffSecretKey(StaffJwtProperties staffJwtProps) {
        return new SecretKeySpec(
                staffJwtProps.secret().getBytes(StandardCharsets.UTF_8),
                STAFF_HMAC_ALGORITHM
        );
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(CorsProperties corsProperties) {
        CorsConfiguration cfg = new CorsConfiguration();
        List<String> origins = corsProperties.allowedOrigins() != null
                ? corsProperties.allowedOrigins()
                : List.of("http://localhost:5173", "http://localhost:8081", "http://localhost:3001");
        cfg.setAllowedOrigins(origins);
        cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cfg.setAllowedHeaders(List.of("*"));
        cfg.setExposedHeaders(List.of("Retry-After", "X-User-Text", "X-Reply-Text", "X-Voice-STT-Provider",
                "X-Voice-Products", "X-Voice-Outfit", "X-Voice-Action", "X-Voice-Comparison"));
        cfg.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cfg);
        return source;
    }

    private JwtAuthenticationConverter jwtAuthenticationConverter(
            ObjectProvider<UserAuthorityProvider> authorityProvider
    ) {
        JwtGrantedAuthoritiesConverter claimAuthoritiesConverter = new JwtGrantedAuthoritiesConverter();
        claimAuthoritiesConverter.setAuthoritiesClaimName("role");
        claimAuthoritiesConverter.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            UserAuthorityProvider provider = authorityProvider.getIfAvailable();
            if (provider == null) {
                return claimAuthoritiesConverter.convert(jwt);
            }
            String firebaseUid = jwt.getSubject();
            if (firebaseUid == null || firebaseUid.isBlank()) {
                return List.of();
            }
            String role = provider.findByFirebaseUid(firebaseUid)
                    .map(UserAuthSnapshot::role)
                    .orElse("CUSTOMER");
            return List.<GrantedAuthority>of(new SimpleGrantedAuthority("ROLE_" + role));
        });
        return converter;
    }

    private void writeProblem(
            HttpServletRequest request,
            HttpServletResponse response,
            HttpStatus status,
            String title,
            String detail,
            String code
    ) throws IOException {
        response.setStatus(status.value());
        response.setContentType("application/problem+json;charset=UTF-8");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "about:blank");
        body.put("title", title);
        body.put("status", status.value());
        body.put("detail", detail);
        body.put("instance", request.getRequestURI());
        body.put("code", code);
        body.put("field", null);
        jsonMapper.writeValue(response.getOutputStream(), body);
    }
}
