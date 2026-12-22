package io.github.priyanarora.qeue.identityservice.auth;

import io.github.priyanarora.qeue.identityservice.account.AccountTokens;
import io.github.priyanarora.qeue.identityservice.account.LoginLockout;
import io.github.priyanarora.qeue.identityservice.account.TokenPurpose;
import io.github.priyanarora.qeue.identityservice.outbox.AccountMessage;
import io.github.priyanarora.qeue.identityservice.outbox.IdentityOutbox;
import io.github.priyanarora.qeue.identityservice.token.TokenIssuer;
import io.github.priyanarora.qeue.identityservice.user.User;
import io.github.priyanarora.qeue.identityservice.user.UserRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

@Service
class IdentityService {
    private static final Logger log = LoggerFactory.getLogger(IdentityService.class);
    // Logged for a failed login whose email matches no account
    private static final String UNKNOWN_USER = "none";
    // One answer for every refused login, so sign-up then login never tells which emails are verified
    private static final String LOGIN_REFUSED = "Invalid email or password, or the email is not confirmed yet";
    private static final String INVALID_LINK = "This link is invalid or has expired.";
    private static final String WRONG_PASSWORD = "Wrong password.";
    private static final String USER_GONE = "Current user no longer exists";
    private static final AccountMessage VERIFY_MESSAGE = AccountMessage.ACCOUNT_VERIFICATION_REQUESTED;
    private static final AccountMessage RESET_MESSAGE = AccountMessage.PASSWORD_RESET_REQUESTED;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenIssuer tokenIssuer;
    private final LoginLockout loginLockout;
    private final AccountTokens accountTokens;
    private final IdentityOutbox outbox;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final String dummyPasswordHash;

    public IdentityService(UserRepository userRepository,
                           PasswordEncoder passwordEncoder,
                           TokenIssuer tokenIssuer,
                           LoginLockout loginLockout,
                           AccountTokens accountTokens,
                           IdentityOutbox outbox,
                           TransactionTemplate transactionTemplate,
                           Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenIssuer = tokenIssuer;
        this.loginLockout = loginLockout;
        this.accountTokens = accountTokens;
        this.outbox = outbox;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.dummyPasswordHash = passwordEncoder.encode("dummy-password-for-unknown-emails");
    }

    // BCrypt runs before the transaction, and a verified email answers like a new one and mints a token
    public void register(RegisterRequestDTO request) {
        String passwordHash = passwordEncoder.encode(request.password());
        transactionTemplate.executeWithoutResult(status -> userRepository
                .saveUnlessVerified(request.email(), passwordHash, request.displayName().trim(), request.role().name())
                .ifPresentOrElse(userId -> {
                    accountTokens.voidAll(userId);
                    sendToken(userId, request.email(), TokenPurpose.VERIFY_EMAIL, VERIFY_MESSAGE);
                }, accountTokens::mint));
    }

    // Used, expired, unknown and malformed tokens all get the same answer, and BCrypt runs before the transaction
    public void verify(VerifyRequestDTO request) {
        User user = accountTokens.find(request.token(), TokenPurpose.VERIFY_EMAIL)
                .flatMap(userRepository::findById)
                .orElseThrow(IdentityService::invalidLink);
        requirePassword(user, request.password());
        boolean verified = Boolean.TRUE.equals(transactionTemplate.execute(status -> accountTokens
                .consume(request.token(), TokenPurpose.VERIFY_EMAIL)
                .map(userId -> {
                    userRepository.markEmailVerified(userId, clock.instant());
                    return true;
                })
                .orElse(false)));

        if (!verified) {
            throw invalidLink();
        }
    }

    // Only an unverified account gets a new link, and any other email still mints and drops a token
    public void resendVerification(ResendVerificationRequestDTO request) {
        transactionTemplate.executeWithoutResult(status -> userRepository.findByEmail(request.email())
                .filter(user -> !user.isEmailVerified())
                .ifPresentOrElse(user -> sendToken(
                        user.getId(), user.getEmail(), TokenPurpose.VERIFY_EMAIL, VERIFY_MESSAGE),
                        accountTokens::mint));
    }

    // Only a verified account gets a reset link, and any other email still mints and drops a token
    public void forgotPassword(ForgotPasswordRequestDTO request) {
        transactionTemplate.executeWithoutResult(status -> userRepository.findByEmail(request.email())
                .filter(User::isEmailVerified)
                .ifPresentOrElse(user -> sendToken(
                        user.getId(), user.getEmail(), TokenPurpose.RESET_PASSWORD, RESET_MESSAGE),
                        accountTokens::mint));
    }

    // BCrypt runs before the transaction, and the reset proves the inbox, so it verifies and unlocks too
    public void resetPassword(ResetPasswordRequestDTO request) {
        String passwordHash = passwordEncoder.encode(request.password());
        boolean reset = Boolean.TRUE.equals(transactionTemplate.execute(status -> accountTokens
                .consume(request.token(), TokenPurpose.RESET_PASSWORD)
                .flatMap(userRepository::findById)
                .map(user -> {
                    userRepository.replacePassword(user.getId(), passwordHash, clock.instant());
                    accountTokens.voidAll(user.getId());
                    loginLockout.clear(user.getEmail());
                    return true;
                })
                .orElse(false)));

        if (!reset) {
            throw invalidLink();
        }
    }

    // The current password is one guess through the lockout, and BCrypt runs before the transaction
    public void changePassword(UUID userId, ChangePasswordRequestDTO request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, USER_GONE));
        requirePassword(user, request.currentPassword());
        String passwordHash = passwordEncoder.encode(request.newPassword());
        // A reset that lands after the check wins, and emailed reset links keep working
        boolean changed = Boolean.TRUE.equals(transactionTemplate.execute(status -> userRepository
                .changePassword(userId, user.getPasswordHash(), passwordHash, clock.instant()) == 1));

        if (!changed) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, WRONG_PASSWORD);
        }
    }

    public AuthResponseDTO login(LoginRequestDTO request) {
        Optional<User> user = userRepository.findByEmail(request.email());

        if (!passwordAccepted(request.email(), user, request.password()) || !user.get().isEmailVerified()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, LOGIN_REFUSED);
        }

        return toAuthResponse(user.get());
    }

    @Transactional(readOnly = true)
    public UserResponseDTO getCurrentUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, USER_GONE));
        return AuthMapper.toUser(user);
    }

    // Inside the cooldown or over the hourly cap no token is issued and no email is sent
    private void sendToken(UUID userId, String email, TokenPurpose purpose, AccountMessage kind) {
        accountTokens.issue(userId, purpose)
                .ifPresent(issued -> outbox.tokenIssued(kind, userId, issued.id(), email, issued.token()));
    }

    // One password guess counted like a login, answered 400 so a signed-in web client keeps its session
    private void requirePassword(User user, String password) {
        if (!passwordAccepted(user.getEmail(), Optional.of(user), password)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, WRONG_PASSWORD);
        }
    }

    // Every password guess runs here: lock read, BCrypt, lock re-read on a match, then a failure or a cleared count
    private boolean passwordAccepted(String email, Optional<User> user, String password) {
        // Read on every guess so a locked right password takes as long as a wrong one
        boolean locked = loginLockout.isLocked(email);
        // Unknown emails still run BCrypt so response time does not reveal which emails exist
        String passwordHash = user.map(User::getPasswordHash).orElse(dummyPasswordHash);
        boolean passwordMatches = passwordEncoder.matches(password, passwordHash);
        // A right password reads the lock again, so a lock set while BCrypt ran still refuses it
        boolean lockedNow = locked || passwordMatches && loginLockout.isLocked(email);

        if (user.isEmpty() || !passwordMatches || lockedNow) {
            String userId = user.map(User::getId).map(UUID::toString).orElse(UNKNOWN_USER);
            log.warn("Login failed action=login_failed userId={}", userId);

            if (loginLockout.recordFailure(email)) {
                log.warn("Login locked action=login_locked userId={}", userId);
            }

            return false;
        }

        loginLockout.clear(email);
        return true;
    }

    private static ResponseStatusException invalidLink() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, INVALID_LINK);
    }

    private AuthResponseDTO toAuthResponse(User user) {
        return AuthMapper.toAuth(user, tokenIssuer.issue(user));
    }
}
