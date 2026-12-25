package com.kosh.admin;

import com.kosh.account.AccountAdminService;
import com.kosh.account.AccountAdminService.AccountStatusResponse;
import com.kosh.admin.AdminUserService.AdminUserView;
import com.kosh.common.PageResponse;
import com.kosh.ledger.LedgerHealthService;
import com.kosh.ledger.LedgerHealthService.LedgerHealthReport;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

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

    @PostMapping("/accounts/{id}/freeze")
    public AccountStatusResponse freeze(@PathVariable Long id) {
        return accountAdmin.setFrozen(id, true);
    }

    @PostMapping("/accounts/{id}/unfreeze")
    public AccountStatusResponse unfreeze(@PathVariable Long id) {
        return accountAdmin.setFrozen(id, false);
    }
}
