package io.github.priyanarora.qeue.identityservice.auth;

import io.github.priyanarora.qeue.identityservice.web.CurrentUser;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.http.HttpStatus.ACCEPTED;
import static org.springframework.http.HttpStatus.NO_CONTENT;

@RestController
@RequestMapping("/api/auth")
class AuthController {
    private final IdentityService identityService;

    public AuthController(IdentityService identityService) {
        this.identityService = identityService;
    }

    @PostMapping("/register")
    @ResponseStatus(ACCEPTED)
    public void register(@Valid @RequestBody RegisterRequestDTO request) {
        identityService.register(request);
    }

    @PostMapping("/verify")
    @ResponseStatus(NO_CONTENT)
    public void verify(@Valid @RequestBody VerifyRequestDTO request) {
        identityService.verify(request);
    }

    @PostMapping("/verify/resend")
    @ResponseStatus(ACCEPTED)
    public void resendVerification(@Valid @RequestBody ResendVerificationRequestDTO request) {
        identityService.resendVerification(request);
    }

    @PostMapping("/password/forgot")
    @ResponseStatus(ACCEPTED)
    public void forgotPassword(@Valid @RequestBody ForgotPasswordRequestDTO request) {
        identityService.forgotPassword(request);
    }

    @PostMapping("/password/reset")
    @ResponseStatus(NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequestDTO request) {
        identityService.resetPassword(request);
    }

    @PostMapping("/password/change")
    @ResponseStatus(NO_CONTENT)
    public void changePassword(CurrentUser user, @Valid @RequestBody ChangePasswordRequestDTO request) {
        identityService.changePassword(user.id(), request);
    }

    @PostMapping("/login")
    public AuthResponseDTO login(@Valid @RequestBody LoginRequestDTO request) {
        return identityService.login(request);
    }

    // The gateway verifies the token and sets the X-User-* headers
    @GetMapping("/me")
    public UserResponseDTO me(CurrentUser user) {
        return identityService.getCurrentUser(user.id());
    }
}
