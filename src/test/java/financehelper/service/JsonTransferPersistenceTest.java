
package financehelper.storage;

import financehelper.model.Category;
import financehelper.model.FinancialOperation;
import financehelper.model.OperationType;
import financehelper.model.TransferIntegrityValidator;
import financehelper.model.User;
import financehelper.model.Wallet;
import financehelper.repository.memory.InMemoryBudgetRepository;
import financehelper.repository.memory.InMemoryCategoryRepository;
import financehelper.repository.memory.InMemoryFinancialOperationRepository;
import financehelper.repository.memory.InMemoryUserRepository;
import financehelper.repository.memory.InMemoryWalletRepository;
import financehelper.service.FinanceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonTransferPersistenceTest {

    @TempDir
    Path temporaryDirectory;

    // ==================== СОХРАНЕНИЕ И ВОССТАНОВЛЕНИЕ ====================

    @Test
    void saveAndLoadShouldPreserveTransferPair() throws IOException {
        Path file = temporaryDirectory.resolve("financehelper.json");

        JsonDataStorage storage = new JsonDataStorage(file);

        Repositories source = createRepositories();

        source.users.save(
                createUser(1, "alice")
        );

        source.users.save(
                createUser(2, "bob")
        );

        LocalDateTime walletCreatedAt =
                LocalDateTime.of(2026, 11, 1, 10, 0);

        source.wallets.save(
                new Wallet(1, 1, walletCreatedAt)
        );

        source.wallets.save(
                new Wallet(2, 2, walletCreatedAt)
        );

        source.categories.save(
                new Category(
                        7,
                        "Прочие доходы",
                        OperationType.INCOME
                )
        );

        source.categories.save(
                new Category(
                        8,
                        "Прочие расходы",
                        OperationType.EXPENSE
                )
        );

        // Начальный доход отправителя.
        source.operations.save(
                new FinancialOperation(
                        1,
                        1,
                        LocalDateTime.of(2026, 11, 10, 10, 0),
                        new BigDecimal("1000.00"),
                        OperationType.INCOME,
                        7
                )
        );

        long originalTransferId = 41;

        LocalDateTime transferTime =
                LocalDateTime.of(2026, 11, 15, 12, 30);

        source.operations.saveTransferPair(
                new FinancialOperation(
                        2,
                        1,
                        transferTime,
                        new BigDecimal("250.00"),
                        OperationType.EXPENSE,
                        8,
                        originalTransferId
                ),
                new FinancialOperation(
                        3,
                        2,
                        transferTime,
                        new BigDecimal("250.00"),
                        OperationType.INCOME,
                        7,
                        originalTransferId
                )
        );

        // Сохраняем исходные данные.
        storage.save(
                source.users,
                source.wallets,
                source.categories,
                source.operations,
                source.budgets
        );

        assertTrue(Files.exists(file));

        // Восстанавливаем данные в совершенно новые репозитории.
        Repositories restored = createRepositories();

        boolean loaded = storage.load(
                restored.users,
                restored.wallets,
                restored.categories,
                restored.operations,
                restored.budgets
        );

        assertTrue(loaded);

        FinancialOperation restoredExpense =
                restored.operations.findById(2).orElseThrow();

        FinancialOperation restoredIncome =
                restored.operations.findById(3).orElseThrow();

        // Проверяем восстановление идентификатора.
        assertEquals(
                originalTransferId,
                restoredExpense.getTransferId()
        );

        assertEquals(
                originalTransferId,
                restoredIncome.getTransferId()
        );

        // Проверяем основные параметры пары.
        assertEquals(
                restoredExpense.getAmount(),
                restoredIncome.getAmount()
        );

        assertEquals(
                restoredExpense.getCreatedAt(),
                restoredIncome.getCreatedAt()
        );

        assertTrue(restoredExpense.isTransfer());
        assertTrue(restoredIncome.isTransfer());

        // Проверяем целостность всей восстановленной истории.
        TransferIntegrityValidator.validateAll(
                restored.operations.findAll()
        );

        /*
         * Дополнительная проверка:
         * FinanceService должен продолжить нумерацию переводов
         * с учётом загруженных данных.
         */
        FinanceService restoredFinanceService =
                new FinanceService(
                        restored.wallets,
                        restored.operations,
                        restored.categories
                );

        FinanceService.TransferOperations nextTransfer =
                restoredFinanceService.createTransferOperations(
                        1,
                        2,
                        new BigDecimal("100.00"),
                        8,
                        7
                );

        assertEquals(
                originalTransferId + 1,
                nextTransfer.expense().getTransferId()
        );

        assertEquals(
                nextTransfer.expense().getTransferId(),
                nextTransfer.income().getTransferId()
        );
    }

    // ==================== ПОВРЕЖДЁННАЯ ПАРА ====================

    @Test
    void loadShouldRejectIncompleteTransferPairWithoutChangingRepositories()
            throws IOException {

        Path file = temporaryDirectory.resolve("broken-transfer.json");

        String json = """
                {
                  "version": 1,
                  "users": [],
                  "wallets": [],
                  "categories": [],
                  "operations": [
                    {
                      "id": 1,
                      "walletId": 1,
                      "createdAt": "2026-11-15T12:30:00",
                      "amount": "100.00",
                      "type": "EXPENSE",
                      "categoryId": 8,
                      "transferId": 55
                    }
                  ],
                  "budgets": []
                }
                """;

        Files.writeString(file, json);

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

        // Проверяем, что данные не начали частично загружаться.
        assertTrue(repositories.users.findAll().isEmpty());
        assertTrue(repositories.wallets.findAll().isEmpty());
        assertTrue(repositories.categories.findAll().isEmpty());
        assertTrue(repositories.operations.findAll().isEmpty());
        assertTrue(repositories.budgets.findAll().isEmpty());
    }

    // ==================== СОВМЕСТИМОСТЬ СО СТАРЫМ JSON ====================

    @Test
    void loadShouldTreatMissingTransferIdAsRegularOperation()
            throws IOException {

        Path file = temporaryDirectory.resolve("old-format.json");

        // Старый формат JSON не содержит поля transferId.
        String json = """
                {
                  "version": 1,
                  "users": [],
                  "wallets": [],
                  "categories": [],
                  "operations": [
                    {
                      "id": 1,
                      "walletId": 1,
                      "createdAt": "2026-11-15T12:30:00",
                      "amount": "100.00",
                      "type": "INCOME",
                      "categoryId": 7
                    }
                  ],
                  "budgets": []
                }
                """;

        Files.writeString(file, json);

        JsonDataStorage storage = new JsonDataStorage(file);

        Repositories repositories = createRepositories();

        boolean loaded = storage.load(
                repositories.users,
                repositories.wallets,
                repositories.categories,
                repositories.operations,
                repositories.budgets
        );

        assertTrue(loaded);

        FinancialOperation operation =
                repositories.operations.findById(1).orElseThrow();

        assertEquals(0L, operation.getTransferId());
        assertFalse(operation.isTransfer());
    }

    // ==================== ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ====================

    private User createUser(long id, String login) {
        return new User(
                id,
                login,
                new byte[]{1, 2, 3},
                new byte[]{4, 5, 6}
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
