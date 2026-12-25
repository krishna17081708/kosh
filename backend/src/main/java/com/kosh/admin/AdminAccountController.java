package com.kosh.admin;

import com.kosh.account.AccountAdminService;
import com.kosh.account.AccountAdminService.AccountStatusResponse;
import com.kosh.admin.AdminUserService.AdminUserView;
import com.kosh.auth.AuthenticatedUser;
import com.kosh.common.PageResponse;
import com.kosh.ledger.LedgerHealthService;
import com.kosh.ledger.LedgerHealthService.LedgerHealthReport;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** ADMIN-only via the /api/admin/** rule in SecurityConfig. */
@RestController
@RequestMapping("/api/admin")
public class AdminAccountController {

    private final AccountAdminService accountAdmin;
    private final AdminUserService adminUsers;
    private final LedgerHealthService ledgerHealth;

    public AdminAccountController(AccountAdminService accountAdmin, AdminUserService adminUsers,
                                  LedgerHealthService ledgerHealth) {
        this.accountAdmin = accountAdmin;
        this.adminUsers = adminUsers;
        this.ledgerHealth = ledgerHealth;
    }

    /** Always 200: the report says healthy or not. A 5xx would mean "the CHECK failed", which is different. */
    @GetMapping("/ledger/health")
    public LedgerHealthReport ledgerHealth() {
        return ledgerHealth.check();
    }

    @GetMapping("/users")
    public PageResponse<AdminUserView> users(@RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        return adminUsers.list(page, size);
    }

    /** The acting admin comes from the verified token, never from the request: the audit trail can't be forged. */
    @PostMapping("/accounts/{id}/freeze")
    public AccountStatusResponse freeze(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable Long id) {
        return accountAdmin.setFrozen(id, true, admin.id());
    }

    @PostMapping("/accounts/{id}/unfreeze")
    public AccountStatusResponse unfreeze(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable Long id) {
        return accountAdmin.setFrozen(id, false, admin.id());
    }

    @GetMapping("/accounts/{id}/status-changes")
    public List<AccountAdminService.StatusChangeView> statusChanges(@PathVariable Long id) {
        return accountAdmin.history(id);
    }
}
