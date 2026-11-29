package financehelper.storage;

import financehelper.model.Budget;
import financehelper.model.Category;
import financehelper.model.FinancialOperation;
import financehelper.model.OperationType;
import financehelper.model.User;
import financehelper.model.Wallet;
import financehelper.repository.memory.InMemoryBudgetRepository;
import financehelper.repository.memory.InMemoryCategoryRepository;
import financehelper.repository.memory.InMemoryFinancialOperationRepository;
import financehelper.repository.memory.InMemoryUserRepository;
import financehelper.repository.memory.InMemoryWalletRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonDataStorageTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void saveAndLoadShouldRestoreAllApplicationData() throws IOException {

        Path file = temporaryDirectory.resolve("financehelper.json");

        JsonDataStorage storage = new JsonDataStorage(file);

        // Создаём исходные репозитории.
        Repositories source = createRepositories();

        byte[] passwordHash = {10, 20, 30, 40};
        byte[] passwordSalt = {50, 60, 70, 80};

        source.users.save(
                new User(
                        1,
                        "alice",
                        passwordHash,
                        passwordSalt
                )
        );

        LocalDateTime walletCreatedAt =
                LocalDateTime.of(2026, 11, 1, 10, 15, 30);

        source.wallets.save(
                new Wallet(
                        1,
                        1,
                        walletCreatedAt
                )
        );

        source.categories.save(
                new Category(
                        1,
                        "Зарплата",
                        OperationType.INCOME
                )
        );

        source.categories.save(
                new Category(
                        2,
                        "Продукты",
                        OperationType.EXPENSE
                )
        );

        source.categories.save(
                new Category(
                        3,
                        "Личные покупки",
                        OperationType.EXPENSE,
                        1
                )
        );

        LocalDateTime operationDate =
                LocalDateTime.of(2026, 11, 15, 18, 45, 10);

        source.operations.save(
                new FinancialOperation(
                        1,
                        1,
                        operationDate,
                        new BigDecimal("1250.50"),
                        OperationType.EXPENSE,
                        2
                )
        );

        source.budgets.save(
                new Budget(
                        1,
                        1,
                        2,
                        new BigDecimal("5000.00"),
                        YearMonth.of(2026, 11)
                )
        );

        // Сохраняем данные.
        storage.save(
                source.users,
                source.wallets,
                source.categories,
                source.operations,
                source.budgets
        );

        assertTrue(Files.exists(file));

        // Создаём совершенно новые репозитории.
        Repositories restored = createRepositories();

        // Восстанавливаем данные из JSON.
        boolean loaded = storage.load(
                restored.users,
                restored.wallets,
                restored.categories,
                restored.operations,
                restored.budgets
        );

        assertTrue(loaded);

        // Проверяем пользователя.
        assertEquals(1, restored.users.findAll().size());

        User restoredUser =
                restored.users.findById(1).orElseThrow();

        assertEquals("alice", restoredUser.getLogin());

        assertArrayEquals(
                passwordHash,
                restoredUser.getPasswordHash()
        );

        assertArrayEquals(
                passwordSalt,
                restoredUser.getPasswordSalt()
        );

        // Проверяем кошелёк.
        assertEquals(1, restored.wallets.findAll().size());

        Wallet restoredWallet =
                restored.wallets.findById(1).orElseThrow();

        assertEquals(
                walletCreatedAt,
                restoredWallet.getCreatedAt()
        );

        assertEquals(1, restoredWallet.getOwnerUserId());

        // Проверяем категории.
        assertEquals(3, restored.categories.findAll().size());

        Category restoredCategory =
                restored.categories.findById(3).orElseThrow();

        assertEquals("Личные покупки", restoredCategory.getName());
        assertEquals(1, restoredCategory.getOwnerUserId());
        assertEquals(
                OperationType.EXPENSE,
                restoredCategory.getType()
        );

        // Проверяем финансовую операцию.
        assertEquals(1, restored.operations.findAll().size());

        FinancialOperation restoredOperation =
                restored.operations.findById(1).orElseThrow();

        assertEquals(
                operationDate,
                restoredOperation.getCreatedAt()
        );

        assertEquals(
                new BigDecimal("1250.50"),
                restoredOperation.getAmount()
        );

        assertEquals(
                OperationType.EXPENSE,
                restoredOperation.getType()
        );

        // Проверяем бюджет.
        assertEquals(1, restored.budgets.findAll().size());

        Budget restoredBudget =
                restored.budgets.findById(1).orElseThrow();

        assertEquals(
                new BigDecimal("5000.00"),
                restoredBudget.getAmount()
        );

        assertEquals(
                YearMonth.of(2026, 11),
                restoredBudget.getPeriod()
        );

        assertEquals(1, restoredBudget.getOwnerUserId());
        assertEquals(2, restoredBudget.getCategoryId());
    }

    @Test
    void loadShouldReturnFalseWhenFileDoesNotExist() throws IOException {

        Path file = temporaryDirectory.resolve("missing.json");

        JsonDataStorage storage = new JsonDataStorage(file);

        Repositories repositories = createRepositories();

        boolean loaded = storage.load(
                repositories.users,
                repositories.wallets,
                repositories.categories,
                repositories.operations,
                repositories.budgets
        );

        assertFalse(loaded);

        assertTrue(repositories.users.findAll().isEmpty());
        assertTrue(repositories.wallets.findAll().isEmpty());
        assertTrue(repositories.categories.findAll().isEmpty());
        assertTrue(repositories.operations.findAll().isEmpty());
        assertTrue(repositories.budgets.findAll().isEmpty());
    }

    @Test
    void loadShouldRejectCorruptedJson() throws IOException {

        Path file = temporaryDirectory.resolve("broken.json");

        Files.writeString(
                file,
                "{ this is not valid json"
        );

        JsonDataStorage storage = new JsonDataStorage(file);

        Repositories repositories = createRepositories();

        assertThrows(
                IOException.class,
                () -> storage.load(
                        repositories.users,
                        repositories.wallets,
                        repositories.categories,
                        repositories.operations,
                        repositories.budgets
                )
        );
    }

    private Repositories createRepositories() {

        return new Repositories(
                new InMemoryUserRepository(),
                new InMemoryWalletRepository(),
                new InMemoryCategoryRepository(),
                new InMemoryFinancialOperationRepository(),
                new InMemoryBudgetRepository()
        );
    }

    private record Repositories(
            InMemoryUserRepository users,
            InMemoryWalletRepository wallets,
            InMemoryCategoryRepository categories,
            InMemoryFinancialOperationRepository operations,
            InMemoryBudgetRepository budgets
    ) {
    }
}