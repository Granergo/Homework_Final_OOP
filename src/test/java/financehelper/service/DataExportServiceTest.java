package financehelper.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import financehelper.exception.FinanceException;
import financehelper.model.Budget;
import financehelper.model.Category;
import financehelper.model.FinancialOperation;
import financehelper.model.OperationType;
import financehelper.model.Wallet;
import financehelper.repository.memory.InMemoryBudgetRepository;
import financehelper.repository.memory.InMemoryCategoryRepository;
import financehelper.repository.memory.InMemoryFinancialOperationRepository;
import financehelper.repository.memory.InMemoryWalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataExportServiceTest {

    @TempDir
    Path temporaryDirectory;

    private InMemoryWalletRepository walletRepository;
    private InMemoryCategoryRepository categoryRepository;
    private InMemoryFinancialOperationRepository operationRepository;
    private InMemoryBudgetRepository budgetRepository;

    private DataExportService exportService;

    @BeforeEach
    void setUp() {

        walletRepository = new InMemoryWalletRepository();
        categoryRepository = new InMemoryCategoryRepository();
        operationRepository =
                new InMemoryFinancialOperationRepository();
        budgetRepository = new InMemoryBudgetRepository();

        walletRepository.save(
                new Wallet(
                        1,
                        100,
                        LocalDateTime.of(2026, 1, 1, 10, 0)
                )
        );

        walletRepository.save(
                new Wallet(
                        2,
                        200,
                        LocalDateTime.of(2026, 1, 1, 10, 0)
                )
        );

        categoryRepository.save(
                new Category(
                        1,
                        "Продукты",
                        OperationType.EXPENSE
                )
        );

        categoryRepository.save(
                new Category(
                        2,
                        "Зарплата",
                        OperationType.INCOME
                )
        );

        categoryRepository.save(
                new Category(
                        3,
                        "Продукты, дом",
                        OperationType.EXPENSE,
                        100
                )
        );

        exportService = new DataExportService(
                operationRepository,
                categoryRepository,
                walletRepository,
                budgetRepository
        );
    }

    // ==================== CSV ====================

    @Test
    void exportCsvShouldExportOnlyCurrentUserOperations()
            throws IOException {

        addOperations();

        Path file = temporaryDirectory.resolve("operations.csv");

        int exportedCount =
                exportService.exportOperationsToCsv(100, file);

        assertEquals(2, exportedCount);
        assertTrue(Files.exists(file));

        String csv = Files.readString(
                file,
                StandardCharsets.UTF_8
        );

        assertTrue(csv.startsWith("\uFEFF"));

        assertTrue(csv.contains("Продукты, дом"));
        assertTrue(csv.contains("1250.50"));
        assertTrue(csv.contains("100.00"));

        // Данные второго пользователя не экспортируются.
        assertFalse(csv.contains("9999.99"));
    }

    @Test
    void exportCsvShouldEscapeQuotesInCategoryName()
            throws IOException {

        categoryRepository.save(
                new Category(
                        4,
                        "Магазин \"У дома\"",
                        OperationType.EXPENSE,
                        100
                )
        );

        operationRepository.save(
                new FinancialOperation(
                        1,
                        1,
                        LocalDateTime.of(2026, 2, 1, 12, 0),
                        new BigDecimal("100"),
                        OperationType.EXPENSE,
                        4
                )
        );

        Path file = temporaryDirectory.resolve("quoted.csv");

        exportService.exportOperationsToCsv(100, file);

        String csv = Files.readString(file, StandardCharsets.UTF_8);

        assertTrue(
                csv.contains("\"Магазин \"\"У дома\"\"\"")
        );
    }

    // ==================== JSON ====================

    @Test
    void exportJsonShouldExportOnlyCurrentUserData()
            throws IOException {

        addOperations();

        budgetRepository.save(
                new Budget(
                        1,
                        100,
                        1,
                        new BigDecimal("5000"),
                        YearMonth.of(2026, 2)
                )
        );

        budgetRepository.save(
                new Budget(
                        2,
                        200,
                        1,
                        new BigDecimal("9000"),
                        YearMonth.of(2026, 2)
                )
        );

        Path file = temporaryDirectory.resolve("backup.json");

        DataExportService.ExportSummary summary =
                exportService.exportUserDataToJson(100, file);

        assertTrue(Files.exists(file));

        assertEquals(3, summary.categoryCount());
        assertEquals(2, summary.operationCount());
        assertEquals(1, summary.budgetCount());

        JsonObject json = JsonParser.parseString(
                Files.readString(file, StandardCharsets.UTF_8)
        ).getAsJsonObject();

        assertEquals(
                "FinanceHelperBackup",
                json.get("format").getAsString()
        );

        assertEquals(
                1,
                json.get("version").getAsInt()
        );

        JsonArray operations = json.getAsJsonArray("operations");

        assertEquals(2, operations.size());

        JsonArray budgets = json.getAsJsonArray("budgets");

        assertEquals(1, budgets.size());

        assertEquals(
                "5000",
                budgets.get(0)
                        .getAsJsonObject()
                        .get("amount")
                        .getAsString()
        );

        // Пароли и другие учётные данные в экспорт не попадают.
        assertFalse(json.has("users"));
        assertFalse(json.has("passwordHash"));
        assertFalse(json.has("passwordSalt"));

        // Операции второго пользователя не попадают в резервную копию.
        assertFalse(
                Files.readString(file, StandardCharsets.UTF_8)
                        .contains("9999.99")
        );
    }

    // ==================== ПРОВЕРКА ОШИБОК ====================

    @Test
    void exportShouldRejectInvalidUserId() {

        Path file = temporaryDirectory.resolve("invalid.csv");

        assertThrows(
                FinanceException.class,
                () -> exportService.exportOperationsToCsv(0, file)
        );
    }

    @Test
    void exportShouldRejectUserWithoutWallet() {

        Path file = temporaryDirectory.resolve("missing.csv");

        assertThrows(
                FinanceException.class,
                () -> exportService.exportOperationsToCsv(300, file)
        );
    }

    @Test
    void exportShouldRejectNullOutputPath() {

        assertThrows(
                IllegalArgumentException.class,
                () -> exportService.exportOperationsToCsv(100, null)
        );
    }

    @Test
    void exportShouldProtectMainStorageFile() {

        Path storageFile = Path.of(
                "data",
                "financehelper.json"
        ).toAbsolutePath().normalize();

        assertThrows(
                IOException.class,
                () -> exportService.exportUserDataToJson(
                        100,
                        storageFile
                )
        );
    }

    // ==================== ТЕСТОВЫЕ ДАННЫЕ ====================

    private void addOperations() {

        operationRepository.save(
                new FinancialOperation(
                        1,
                        1,
                        LocalDateTime.of(2026, 2, 1, 12, 0),
                        new BigDecimal("1250.50"),
                        OperationType.EXPENSE,
                        3
                )
        );

        operationRepository.save(
                new FinancialOperation(
                        2,
                        1,
                        LocalDateTime.of(2026, 2, 2, 12, 0),
                        new BigDecimal("100.00"),
                        OperationType.EXPENSE,
                        1
                )
        );

        operationRepository.save(
                new FinancialOperation(
                        3,
                        2,
                        LocalDateTime.of(2026, 2, 3, 12, 0),
                        new BigDecimal("9999.99"),
                        OperationType.EXPENSE,
                        1
                )
        );
    }
}