package com.kosh.user;

import com.kosh.account.AccountRepository;
import com.kosh.auth.AuthenticatedUser;
import com.kosh.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MeController {

    private final UserRepository users;
    private final AccountRepository accounts;

    public MeController(UserRepository users, AccountRepository accounts) {
        this.users = users;
        this.accounts = accounts;
    }

    /**
     * @AuthenticationPrincipal hands us the AuthenticatedUser that JwtAuthFilter put in the SecurityContext.
     * The id comes from the verified token, never from a request parameter, so nobody can ask for
     * someone else's profile. Profile and balance are read fresh from the DB (the token holds neither).
     */
    @GetMapping("/api/me")
    @Transactional(readOnly = true)
    public MeResponse me(@AuthenticationPrincipal AuthenticatedUser principal) {
        User user = users.findById(principal.id())
                .orElseThrow(() -> new ApiException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "User not found"));
        return MeResponse.of(user, accounts.findByUserId(user.getId()).orElse(null));
    }
}
