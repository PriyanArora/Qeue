package io.github.priyanarora.qeue.identityservice.auth;

import io.github.priyanarora.qeue.identityservice.account.LoginLockout;
import io.github.priyanarora.qeue.identityservice.token.TokenIssuer;
import io.github.priyanarora.qeue.identityservice.user.User;
import io.github.priyanarora.qeue.identityservice.user.UserRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

@Service
class IdentityService {
    private static final Logger log = LoggerFactory.getLogger(IdentityService.class);
    // Logged for a failed login whose email matches no account
    private static final String UNKNOWN_USER = "none";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenIssuer tokenIssuer;
    private final LoginLockout loginLockout;
    private final String dummyPasswordHash;

    public IdentityService(UserRepository userRepository,
                           PasswordEncoder passwordEncoder,
                           TokenIssuer tokenIssuer,
                           LoginLockout loginLockout) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenIssuer = tokenIssuer;
        this.loginLockout = loginLockout;
        this.dummyPasswordHash = passwordEncoder.encode("dummy-password-for-unknown-emails");
    }

    // No transaction here so BCrypt never holds a database connection
    public AuthResponseDTO register(RegisterRequestDTO request) {
        User user = new User(request.email(), passwordEncoder.encode(request.password()),
                request.displayName().trim(), request.role());

        // saveAndFlush so a duplicate email fails here as a 409 from the handler, not at commit
        return toAuthResponse(userRepository.saveAndFlush(user));
    }

    public AuthResponseDTO login(LoginRequestDTO request) {
        String email = request.email();
        Optional<User> user = userRepository.findByEmail(email);
        // Read on every guess so a locked right password takes as long as a wrong one
        boolean locked = loginLockout.isLocked(email);
        // Unknown emails still run BCrypt so response time does not reveal which emails exist
        String passwordHash = user.map(User::getPasswordHash).orElse(dummyPasswordHash);
        boolean passwordMatches = passwordEncoder.matches(request.password(), passwordHash);

        if (user.isEmpty() || !passwordMatches || locked) {
            String userId = user.map(User::getId).map(UUID::toString).orElse(UNKNOWN_USER);
            log.warn("Login failed action=login_failed userId={}", userId);

            if (loginLockout.recordFailure(email)) {
                log.warn("Login locked action=login_locked userId={}", userId);
            }

            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        loginLockout.clear(email);
        return toAuthResponse(user.get());
    }

    @Transactional(readOnly = true)
    public UserResponseDTO getCurrentUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Current user no longer exists"));
        return AuthMapper.toUser(user);
    }

    private AuthResponseDTO toAuthResponse(User user) {
        return AuthMapper.toAuth(user, tokenIssuer.issue(user));
    }
}
