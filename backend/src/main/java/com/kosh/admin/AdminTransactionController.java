package com.kosh.admin;

import com.kosh.common.PageResponse;
import com.kosh.ledger.TransactionStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** ADMIN-only through /api/admin/** in SecurityConfig. An unknown ?status= value is a 400 from Spring MVC. */
@RestController
@RequestMapping("/api/admin/transactions")
public class AdminTransactionController {

    private final AdminTransactionService service;

    public AdminTransactionController(AdminTransactionService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<AdminTransactionService.AdminTransactionView> list(
            @RequestParam(required = false) TransactionStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(status, page, size);
    }
}
