package com.nexabank.account;

import com.nexabank.exception.GlobalExceptionHandler;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class AccountController {
    private final AccountService service;
    AccountController(AccountService service) { this.service = service; }

    public record Profile(@NotBlank @Size(max=100) String fullName,
                          @NotNull @Pattern(regexp="[+]?[0-9]{7,15}") String phone,
                          @NotNull @Past LocalDate birthDate,
                          @NotBlank @Size(max=250) String address) {}
    public record Request(@NotNull @Pattern(regexp="SAVINGS|CURRENT") String type) {}
    public record Review(@NotNull Boolean approve) {}
    public record Change(@NotNull @Pattern(regexp="ACTIVE|SUSPENDED") String status,
                         @NotNull @PositiveOrZero Long version) {}

    @GetMapping("/customer/accounts")
    public AccountService.Dashboard customer(Principal p) { return service.customer(p.getName()); }

    @PostMapping("/customer/profile")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void submit(Principal p, @Valid @RequestBody Profile form) {
        service.submit(p.getName(), form);
    }

    @PostMapping("/customer/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public void request(Principal p, @Valid @RequestBody Request form) {
        service.request(p.getName(), form.type());
    }

    @GetMapping("/employee/reviews")
    public AccountService.Dashboard queue(Principal p) { return service.queue(p.getName()); }

    @PostMapping("/employee/profiles/{id}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void profile(Principal p, @PathVariable UUID id, @Valid @RequestBody Review form) {
        service.reviewProfile(p.getName(), id, form.approve());
    }

    @PostMapping("/employee/accounts/{id}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void review(Principal p, @PathVariable UUID id, @Valid @RequestBody Review form) {
        service.reviewAccount(p.getName(), id, form.approve());
    }

    @GetMapping("/admin/accounts")
    public AccountService.Dashboard admin(Principal p) { return service.admin(p.getName()); }

    @PostMapping("/admin/accounts/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void status(Principal p, @PathVariable UUID id, @Valid @RequestBody Change form) {
        service.change(p.getName(), id, form);
    }

    @ExceptionHandler(AccountService.Conflict.class)
    public ProblemDetail conflict(AccountService.Conflict e) {
        return GlobalExceptionHandler.problem(HttpStatus.CONFLICT, "ACCOUNT_CONFLICT", e.getMessage());
    }

    @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
    public ProblemDetail invalidId() {
        return GlobalExceptionHandler.problem(HttpStatus.BAD_REQUEST, "INVALID_ID", "Invalid reference.");
    }
}
