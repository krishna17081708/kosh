package com.kosh.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/**
 * Replaces Spring Boot's default security (everything locked, form login, generated password)
 * with Kosh's rules: stateless JWT API, URL rules in one place (PLAN §10).
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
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
                        .anyRequest().authenticated())
                // Without form login/Basic, Spring answers an anonymous request with 403.
                // PLAN §9 says "missing or invalid JWT → 401", so we say so explicitly.
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));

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
