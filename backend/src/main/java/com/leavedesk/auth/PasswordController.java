package com.leavedesk.auth;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.security.AuthenticatedUser;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/auth")
class PasswordController {

    private final PasswordService passwords;

    PasswordController(PasswordService passwords) {
        this.passwords = passwords;
    }

    record ChangePasswordRequest(
            @NotBlank(message = "Enter your current password.")
            @Size(max = 128, message = "The current password is incorrect.") String currentPassword,
            @NotBlank(message = "Enter a new password.") String newPassword) {
    }

    record ForgotPasswordRequest(
            @NotBlank(message = "Enter your email.") @Email(message = "Enter a valid email.")
            @Size(max = 254, message = "Enter a valid email.") String email) {
    }

    record ResetPasswordRequest(
            @NotBlank(message = "The reset link is incomplete.")
            @Size(max = 100, message = "The reset link is invalid.") String token,
            @NotBlank(message = "Enter a new password.") String newPassword) {
    }

    @PostMapping("/change-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void change(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody ChangePasswordRequest body,
            HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        passwords.change(user.userId(), body.currentPassword(), body.newPassword(),
                session == null ? null : session.getId());
    }

    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void forgot(@Valid @RequestBody ForgotPasswordRequest body) {
        passwords.requestReset(body.email());
    }

    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@Valid @RequestBody ResetPasswordRequest body) {
        passwords.reset(body.token(), body.newPassword());
    }
}
