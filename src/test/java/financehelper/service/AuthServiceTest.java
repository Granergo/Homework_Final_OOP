package financehelper.service;

import financehelper.exception.FinanceException;
import financehelper.model.User;
import financehelper.repository.memory.InMemoryUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthServiceTest {

    private InMemoryUserRepository userRepository;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        userRepository = new InMemoryUserRepository();
        authService = new AuthService(userRepository);
    }

    @Test
    void registerShouldCreateUserAndClearPasswordArray() {
        char[] password = "SecurePass123".toCharArray();

        User user = authService.register("researcher", password);

        assertEquals(1L, user.getId());
        assertEquals("researcher", user.getLogin());
        assertTrue(userRepository.findByLogin("researcher").isPresent());
        assertFalse(authService.isAuthenticated());
        assertEquals('\0', password[0]);
    }

    @Test
    void loginShouldAuthenticateUserWithCorrectPassword() {
        authService.register("researcher", "SecurePass123".toCharArray());

        User loggedInUser = authService.login(
                "researcher",
                "SecurePass123".toCharArray()
        );

        assertEquals("researcher", loggedInUser.getLogin());
        assertTrue(authService.isAuthenticated());
        assertEquals(loggedInUser, authService.getCurrentUser().orElseThrow());
    }

    @Test
    void loginShouldRejectIncorrectPassword() {
        authService.register("researcher", "SecurePass123".toCharArray());
        char[] incorrectPassword = "WrongPass123".toCharArray();

        assertThrows(
                FinanceException.class,
                () -> authService.login("researcher", incorrectPassword)
        );

        assertFalse(authService.isAuthenticated());
        assertEquals('\0', incorrectPassword[0]);
    }

    @Test
    void registerShouldRejectDuplicateLoginIgnoringCase() {
        authService.register("Researcher", "SecurePass123".toCharArray());

        assertThrows(
                FinanceException.class,
                () -> authService.register(
                        "researcher",
                        "AnotherPass123".toCharArray()
                )
        );
    }
}
