package tqs.ua.pedalpoint.backend.user;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tqs.ua.pedalpoint.backend.security.JwtTokenService;

@Service
public class UserService {

    /** One non-empty local part, no spaces, and exactly the ua.pt domain (no subdomains). */
    private static final Pattern UA_EMAIL = Pattern.compile("^[^@\\s]+@ua\\.pt$");

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokenService;

    public UserService(AppUserRepository userRepository, PasswordEncoder passwordEncoder,
            JwtTokenService tokenService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
    }

    @Transactional
    public UserDto register(RegisterRequest request) {
        String email = normalize(request.email());
        if (!UA_EMAIL.matcher(email).matches()) {
            throw new InvalidEmailDomainException();
        }
        if (userRepository.existsByEmail(email)) {
            throw new EmailAlreadyRegisteredException();
        }
        AppUser user = new AppUser(email, passwordEncoder.encode(request.password()), Role.USER, request.profile());
        return UserDto.from(userRepository.save(user));
    }

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        AppUser user = userRepository.findByEmail(normalize(request.email()))
                .filter(u -> passwordEncoder.matches(request.password(), u.getPasswordHash()))
                .orElseThrow(InvalidCredentialsException::new);
        return tokenService.issueToken(user);
    }

    @Transactional(readOnly = true)
    public List<UserDto> listUsers() {
        return userRepository.findAllByOrderByEmailAsc().stream().map(UserDto::from).toList();
    }

    /** The new role is in the user's next token: tokens already issued keep their role until they expire. */
    @Transactional
    public UserDto changeRole(Long userId, Role newRole) {
        AppUser user = userRepository.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        user.changeRole(newRole);
        return UserDto.from(user);
    }

    /**
     * Creates the first ADMIN account at startup (see {@link AdminBootstrap}).
     * Does nothing when no credentials are configured or when the account already exists.
     *
     * @return true if the account was created
     */
    @Transactional
    public boolean createAdminIfMissing(String email, String password) {
        boolean noEmail = email == null || email.isBlank();
        boolean noPassword = password == null || password.isBlank();
        if (noEmail && noPassword) {
            return false;
        }
        if (noEmail || noPassword) {
            throw new IllegalStateException(
                    "Set both PEDALPOINT_ADMIN_EMAIL and PEDALPOINT_ADMIN_PASSWORD, or neither");
        }
        String normalized = normalize(email);
        if (userRepository.existsByEmail(normalized)) {
            return false;
        }
        userRepository.save(new AppUser(normalized, passwordEncoder.encode(password), Role.ADMIN, UserProfile.STAFF));
        return true;
    }

    static String normalize(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }
}
