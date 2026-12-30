package com.nexabank.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.*;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.nexabank.exception.GlobalExceptionHandler;

@Configuration
@EnableMethodSecurity
public class SecurityConfiguration {
    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }

    @Bean
    SecurityFilterChain applicationSecurity(HttpSecurity http, JwtService jwt,
            CustomUserDetailsService users, GlobalExceptionHandler errors) throws Exception {
        var csrf = new CookieCsrfTokenRepository();
        csrf.setCookieCustomizer(cookie -> cookie.secure(true).httpOnly(true).sameSite("Strict").path("/"));
        csrf.setCookieName("__Host-NexaCsrf");
        csrf.setHeaderName("X-CSRF-TOKEN");
        String auth = "/api/v1/auth/";
        return http
            .csrf(c -> c.csrfTokenRepository(csrf))
            .exceptionHandling(e -> e.authenticationEntryPoint(errors).accessDeniedHandler(errors))
            .logout(l -> l.disable())
            .addFilterBefore(new AuthRateFilter(errors), CsrfFilter.class)
            .addFilterBefore(new JwtAuthenticationFilter(jwt, users), UsernamePasswordAuthenticationFilter.class)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(rules -> rules
                .requestMatchers(HttpMethod.GET, "/actuator/health/readiness", auth+"csrf").permitAll()
                .requestMatchers(HttpMethod.POST, auth+"register", auth+"login", auth+"logout",
                    auth+"refresh", auth+"verify-email", auth+"resend-verification",
                    auth+"forgot-password", auth+"reset-password").permitAll()
                .requestMatchers(HttpMethod.GET, auth+"me").authenticated()
                .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                .requestMatchers("/api/v1/employee/**").hasRole("EMPLOYEE")
                .requestMatchers("/api/v1/customer/**").hasRole("CUSTOMER")
                .anyRequest().denyAll())
            .build();
    }
}
