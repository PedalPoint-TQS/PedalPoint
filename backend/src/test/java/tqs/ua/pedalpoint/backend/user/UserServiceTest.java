package tqs.ua.pedalpoint.backend.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import tqs.ua.pedalpoint.backend.security.JwtTokenService;

/** Unit test: no Spring context, no database. Uses a real (low-cost) BCrypt encoder. */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final String PASSWORD = "Secret123!";

    @Mock
    private AppUserRepository userRepository;

    @Mock
    private JwtTokenService tokenService;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);

    private UserService userService;

    @BeforeEach
    void setUp() {
        userService = new UserService(userRepository, passwordEncoder, tokenService);
    }

    private AppUser savedUser() {
        ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
        verify(userRepository).save(captor.capture());
        return captor.getValue();
    }

    private void saveReturnsArgument() {
        when(userRepository.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    // --- register ---

    @Requirement("PDP-19")
    @Test
    void register_uaEmail_createsUserWithRoleUserAndProfile() {
        saveReturnsArgument();

        UserDto result = userService.register(new RegisterRequest("ana@ua.pt", PASSWORD, UserProfile.STAFF));

        assertThat(result.email()).isEqualTo("ana@ua.pt");
        assertThat(result.role()).isEqualTo(Role.USER);
        assertThat(result.profile()).isEqualTo(UserProfile.STAFF);
        assertThat(savedUser().getCreatedAt()).isNotNull();
    }

    @Requirement("PDP-19")
    @ParameterizedTest
    @ValueSource(strings = {"ana@gmail.com", "ana@ua.pt.com", "ana@fakeua.pt", "ana@uapt", "@ua.pt", "ana ua.pt", "ana smith@ua.pt", ""})
    void register_emailOutsideUaDomain_isRejected(String email) {
        RegisterRequest request = new RegisterRequest(email, PASSWORD, UserProfile.STUDENT);

        assertThatThrownBy(() -> userService.register(request))
                .isInstanceOf(InvalidEmailDomainException.class)
                .hasMessage("Only @ua.pt emails can register");
        verify(userRepository, never()).save(any());
    }

    @Requirement("PDP-19")
    @Test
    void register_uppercaseAndWhitespace_areNormalized() {
        saveReturnsArgument();

        UserDto result = userService.register(new RegisterRequest("  Ana@UA.PT \t", PASSWORD, UserProfile.STUDENT));

        assertThat(result.email()).isEqualTo("ana@ua.pt");
        verify(userRepository).existsByEmail("ana@ua.pt");
        assertThat(savedUser().getEmail()).isEqualTo("ana@ua.pt");
    }

    @Requirement("PDP-19")
    @Test
    void register_duplicateEmail_isRejected() {
        when(userRepository.existsByEmail("ana@ua.pt")).thenReturn(true);
        RegisterRequest request = new RegisterRequest("ANA@ua.pt", PASSWORD, UserProfile.STUDENT);

        assertThatThrownBy(() -> userService.register(request))
                .isInstanceOf(EmailAlreadyRegisteredException.class)
                .hasMessage("Email already registered");
        verify(userRepository, never()).save(any());
    }

    @Requirement("PDP-19")
    @Test
    void register_storesBcryptHashNotThePlainPassword() {
        saveReturnsArgument();

        userService.register(new RegisterRequest("ana@ua.pt", PASSWORD, UserProfile.STUDENT));

        String hash = savedUser().getPasswordHash();
        assertThat(hash).isNotEqualTo(PASSWORD).startsWith("$2");
        assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();
    }

    // --- login ---

    private AppUser existingUser() {
        return new AppUser("ana@ua.pt", passwordEncoder.encode(PASSWORD), Role.USER, UserProfile.STUDENT);
    }

    @Requirement("PDP-19")
    @Test
    void login_correctCredentials_returnsToken() {
        AppUser user = existingUser();
        TokenResponse token = TokenResponse.bearer("jwt", 3600);
        when(userRepository.findByEmail("ana@ua.pt")).thenReturn(Optional.of(user));
        when(tokenService.issueToken(user)).thenReturn(token);

        assertThat(userService.login(new LoginRequest(" Ana@UA.pt ", PASSWORD))).isEqualTo(token);
    }

    @Requirement("PDP-19")
    @Test
    void login_wrongPassword_isRejected() {
        when(userRepository.findByEmail("ana@ua.pt")).thenReturn(Optional.of(existingUser()));
        LoginRequest request = new LoginRequest("ana@ua.pt", "Wrong123!");

        assertThatThrownBy(() -> userService.login(request)).isInstanceOf(InvalidCredentialsException.class);
        verifyNoInteractions(tokenService);
    }

    @Requirement("PDP-19")
    @Test
    void login_unknownEmail_isRejectedWithSameError() {
        when(userRepository.findByEmail("bruno@ua.pt")).thenReturn(Optional.empty());
        LoginRequest request = new LoginRequest("bruno@ua.pt", PASSWORD);

        assertThatThrownBy(() -> userService.login(request))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");
        verifyNoInteractions(tokenService);
    }

    // --- admin: list users and change role (PDP-36) ---

    @Requirement("PDP-36")
    @Test
    void listUsers_mapsAccountsToDtosOrderedByEmail() {
        when(userRepository.findAllByOrderByEmailAsc()).thenReturn(List.of(existingUser()));

        List<UserDto> users = userService.listUsers();

        assertThat(users).extracting(UserDto::email, UserDto::role).containsExactly(
                tuple("ana@ua.pt", Role.USER));
    }

    @Requirement("PDP-36")
    @Test
    void changeRole_existingUser_updatesTheRole() {
        AppUser user = existingUser();
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));

        UserDto result = userService.changeRole(7L, Role.OPERATOR);

        assertThat(result.role()).isEqualTo(Role.OPERATOR);
        assertThat(user.getRole()).isEqualTo(Role.OPERATOR);
    }

    @Requirement("PDP-36")
    @Test
    void changeRole_unknownUser_throwsUserNotFound() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.changeRole(99L, Role.ADMIN))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining("99");
    }

    // --- admin bootstrap (PDP-36) ---

    @Requirement("PDP-36")
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void createAdminIfMissing_withoutCredentials_createsNothing(String blank) {
        assertThat(userService.createAdminIfMissing(blank, blank)).isFalse();
        verifyNoMoreInteractions(userRepository);
    }

    @Requirement("PDP-36")
    @Test
    void createAdminIfMissing_withOnlyOneCredential_failsFast() {
        assertThatThrownBy(() -> userService.createAdminIfMissing("admin@ua.pt", ""))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> userService.createAdminIfMissing(null, "Admin123!"))
                .isInstanceOf(IllegalStateException.class);
        verify(userRepository, never()).save(any());
    }

    @Requirement("PDP-36")
    @Test
    void createAdminIfMissing_createsAdminWithHashedPasswordAndNormalizedEmail() {
        saveReturnsArgument();

        assertThat(userService.createAdminIfMissing(" Admin@UA.pt ", "Admin123!")).isTrue();

        AppUser admin = savedUser();
        assertThat(admin.getEmail()).isEqualTo("admin@ua.pt");
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(admin.getProfile()).isEqualTo(UserProfile.STAFF);
        assertThat(admin.getPasswordHash()).isNotEqualTo("Admin123!");
        assertThat(passwordEncoder.matches("Admin123!", admin.getPasswordHash())).isTrue();
    }

    @Requirement("PDP-36")
    @Test
    void createAdminIfMissing_existingAdminAccount_isLeftUnchanged() {
        AppUser admin = new AppUser("admin@ua.pt", "old-hash", Role.ADMIN, UserProfile.STAFF);
        when(userRepository.findByEmail("admin@ua.pt")).thenReturn(Optional.of(admin));

        assertThat(userService.createAdminIfMissing("admin@ua.pt", "Admin123!")).isFalse();
        assertThat(admin.getPasswordHash()).isEqualTo("old-hash");
        verify(userRepository, never()).save(any());
    }

    @Requirement("PDP-36")
    @ParameterizedTest
    @ValueSource(ints = {1, 7, 73, 100})
    void createAdminIfMissing_passwordOutsideRegistrationRule_failsFast(int length) {
        String password = "#".repeat(length); // a character that never appears in the message

        assertThatThrownBy(() -> userService.createAdminIfMissing("admin@ua.pt", password))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PEDALPOINT_ADMIN_PASSWORD")
                .hasMessageContaining("8 and 72")
                .hasMessageNotContaining(password);
        verify(userRepository, never()).save(any());
    }

    @Requirement("PDP-36")
    @ParameterizedTest
    @ValueSource(ints = {8, 72})
    void createAdminIfMissing_passwordAtTheLimits_isAccepted(int length) {
        saveReturnsArgument();

        assertThat(userService.createAdminIfMissing("admin@ua.pt", "a".repeat(length))).isTrue();
    }

    @Requirement("PDP-36")
    @Test
    void createAdminIfMissing_emailOfANonAdminAccount_failsWithoutChangingIt() {
        AppUser ana = new AppUser("ana@ua.pt", "ana-hash", Role.USER, UserProfile.STUDENT);
        when(userRepository.findByEmail("ana@ua.pt")).thenReturn(Optional.of(ana));

        assertThatThrownBy(() -> userService.createAdminIfMissing("Ana@UA.pt", "Admin123!"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ana@ua.pt")
                .hasMessageContaining("USER");
        assertThat(ana.getRole()).isEqualTo(Role.USER);
        assertThat(ana.getPasswordHash()).isEqualTo("ana-hash");
        verify(userRepository, never()).save(any());
    }
}
