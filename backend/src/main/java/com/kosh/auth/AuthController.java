package com.kosh.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Thin controller: HTTP in, HTTP out. Rules live in AuthService. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    // @Valid runs the Bean Validation annotations on RegisterRequest before this method body runs;
    // a failure throws MethodArgumentNotValidException → GlobalExceptionHandler → 400 VALIDATION_FAILED.
    public UserResponse register(@Valid @RequestBody RegisterRequest request) {
        return UserResponse.from(authService.register(request));
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        // getRemoteAddr() is the TCP peer. X-Forwarded-For is NOT used: any client can set it to a fresh value per
        // request and dodge the limit. Behind a real proxy, configure server.forward-headers-strategy instead.
        return authService.login(request, http.getRemoteAddr());
    }
}
