package com.kosh.config;

import com.kosh.auth.JwtService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.time.Clock;

/**
 * Replaces Spring Boot's default security (everything locked, form login, generated password)
 * with Kosh's rules: stateless JWT API, URL rules in one place (PLAN §10).
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService, Clock clock)
            throws Exception {
        JsonSecurityErrors errors = new JsonSecurityErrors(clock);
        http
                // CSRF abuses cookies the browser sends automatically. We use a Bearer header,
                // which the browser never attaches on its own, so CSRF protection is not needed.
                .csrf(csrf -> csrf.disable())
                // Never create or read an HttpSession: every request must prove who it is (the JWT).
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // No browser login page and no Basic auth popup: this is a JSON API.
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                // Rules are checked top to bottom; the first match wins. Default for anything else: logged in.
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/**").permitAll()
                        // Spring forwards errors to /error; locking it would turn a 404 into a 401.
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        // Admins have no wallet (D15), so money endpoints are USER-only: an admin gets a clean 403.
                        .requestMatchers("/api/wallet/**", "/api/transfers/**", "/api/transactions/**", "/api/dashboard/**")
                        .hasRole("USER")
                        .anyRequest().authenticated())
                // Read the JWT before the authorization rules run. "Before UsernamePasswordAuthenticationFilter"
                // is the conventional slot: early, after the context/header filters. (That filter itself is
                // absent here because formLogin is disabled; the position still exists in Spring's ordering.)
                .addFilterBefore(new JwtAuthFilter(jwtService), UsernamePasswordAuthenticationFilter.class)
                // Without form login/Basic, Spring answers an anonymous request with 403.
                // PLAN §9 says "missing or invalid JWT → 401", so we say so explicitly, with a JSON body.
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(errors)   // 401: who are you?
                        .accessDeniedHandler(errors));      // 403: I know you, and no.

        return http.build();
    }

    /**
     * BCrypt: slow on purpose (cost factor), salted per hash, salt stored inside the hash string.
     * Default strength 10 = 2^10 rounds. Output is 60 chars, fits users.password_hash VARCHAR(100).
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
