package financehelper.service;

import financehelper.exception.FinanceException;
import financehelper.model.Budget;
import financehelper.model.Category;
import financehelper.model.FinancialOperation;
import financehelper.model.OperationType;
import financehelper.model.Wallet;
import financehelper.repository.BudgetRepository;
import financehelper.repository.memory.InMemoryBudgetRepository;
import financehelper.repository.memory.InMemoryCategoryRepository;
import financehelper.repository.memory.InMemoryFinancialOperationRepository;
import financehelper.repository.memory.InMemoryWalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataImportServiceTest {

    private static final long USER_ID = 100;
    private static final long WALLET_ID = 1;

    @TempDir
    Path temporaryDirectory;

    private InMemoryWalletRepository walletRepository;
    private InMemoryCategoryRepository categoryRepository;
    private InMemoryFinancialOperationRepository operationRepository;
    private BudgetRepository budgetRepository;

    private CategoryService categoryService;
    private FinanceService financeService;
    private BudgetService budgetService;

    private DataImportService importService;

    @BeforeEach
    void setUp() {
        initializeServices(new InMemoryBudgetRepository());
    }

    private void initializeServices(BudgetRepository budgetRepository) {

        walletRepository = new InMemoryWalletRepository();
        categoryRepository = new InMemoryCategoryRepository();
        operationRepository =
                new InMemoryFinancialOperationRepository();

        this.budgetRepository = budgetRepository;

        walletRepository.save(
                new Wallet(
                        WALLET_ID,
                        USER_ID,
                        LocalDateTime.of(2026, 1, 1, 10, 0)
                )
        );

        categoryService = new CategoryService(
                categoryRepository,
                operationRepository,
                budgetRepository
        );

        financeService = new FinanceService(
                walletRepository,
                operationRepository,
                categoryRepository
        );

        budgetService = new BudgetService(
                budgetRepository,
                categoryRepository,
                operationRepository,
                walletRepository
        );

        importService = new DataImportService(
                categoryService,
                financeService,
                budgetService,
                categoryRepository,
                operationRepository,
                walletRepository,
                budgetRepository
        );
    }

    // ==================== ПРЕДВАРИТЕЛЬНЫЙ ПРОСМОТР ====================

    @Test
    void prepareImportShouldBuildPreviewWithoutChangingRepositories()
            throws IOException {

        Path file = writeBackup(createBackup());

        DataImportService.PreparedImport prepared =
                importService.prepareImport(USER_ID, file);

        DataImportService.ImportPreview preview =
                prepared.preview();

        assertEquals(1, preview.categoriesToCreate());
        assertEquals(2, preview.categoriesToReuse());

        assertEquals(2, preview.operationsToImport());
        assertEquals(0, preview.operationsAlreadyPresent());

        assertEquals(1, preview.budgetsToImport());
        assertEquals(0, preview.budgetsAlreadyPresent());

        // Подготовка не изменяет репозитории.
        assertEquals(8, categoryRepository.findAll().size());
        assertTrue(operationRepository.findAll().isEmpty());
        assertTrue(budgetRepository.findAll().isEmpty());
    }

    // ==================== УСПЕШНЫЙ ИМПОРТ ====================

    @Test
    void importShouldCreateCategoriesOperationsAndBudgets()
            throws IOException {

        Path file = writeBackup(createBackup());

        DataImportService.PreparedImport prepared =
                importService.prepareImport(USER_ID, file);

        DataImportService.ImportResult result =
                importService.importPrepared(prepared);

        assertEquals(1, result.categoriesCreated());
        assertEquals(2, result.operationsImported());
        assertEquals(0, result.operationsSkipped());
        assertEquals(1, result.budgetsImported());
        assertEquals(0, result.budgetsSkipped());

        assertEquals(9, categoryRepository.findAll().size());
        assertEquals(2, operationRepository.findAll().size());
        assertEquals(1, budgetRepository.findAll().size());

        Category importedCategory =
                categoryRepository.findAvailableForUser(USER_ID)
                        .stream()
                        .filter(category ->
                                category.getName().equals("Медицина")
                        )
                        .findFirst()
                        .orElseThrow();

        assertEquals(USER_ID, importedCategory.getOwnerUserId());

        assertEquals(
                OperationType.EXPENSE,
                importedCategory.getType()
        );

        FinancialOperation importedExpense =
                operationRepository.findAll()
                        .stream()
                        .filter(operation ->
                                operation.getType() == OperationType.EXPENSE
                        )
                        .findFirst()
                        .orElseThrow();

        assertEquals(
                LocalDateTime.of(2026, 11, 1, 10, 0),
                importedExpense.getCreatedAt()
        );

        assertEquals(
                new BigDecimal("125.50"),
                importedExpense.getAmount()
        );

        assertEquals(
                importedCategory.getId(),
                importedExpense.getCategoryId()
        );

        Budget importedBudget =
                budgetRepository.findAll().get(0);

        assertEquals(USER_ID, importedBudget.getOwnerUserId());

        assertEquals(
                new BigDecimal("30000"),
                importedBudget.getAmount()
        );

        assertEquals(
                YearMonth.of(2026, 11),
                importedBudget.getPeriod()
        );
    }

    // ==================== ЗАЩИТА ОТ ПОВТОРНОГО ИМПОРТА ====================

    @Test
    void importShouldSkipRecordsWhenSameBackupIsImportedAgain()
            throws IOException {

        Path file = writeBackup(createBackup());

        DataImportService.PreparedImport first =
                importService.prepareImport(USER_ID, file);

        importService.importPrepared(first);

        DataImportService.PreparedImport second =
                importService.prepareImport(USER_ID, file);

        DataImportService.ImportPreview preview =
                second.preview();

        assertEquals(0, preview.categoriesToCreate());
        assertEquals(3, preview.categoriesToReuse());

        assertEquals(0, preview.operationsToImport());
        assertEquals(2, preview.operationsAlreadyPresent());

        assertEquals(0, preview.budgetsToImport());
        assertEquals(1, preview.budgetsAlreadyPresent());

        DataImportService.ImportResult result =
                importService.importPrepared(second);

        assertEquals(0, result.categoriesCreated());
        assertEquals(0, result.operationsImported());
        assertEquals(2, result.operationsSkipped());
        assertEquals(0, result.budgetsImported());
        assertEquals(1, result.budgetsSkipped());

        // Повторная загрузка не создаёт копий.
        assertEquals(9, categoryRepository.findAll().size());
        assertEquals(2, operationRepository.findAll().size());
        assertEquals(1, budgetRepository.findAll().size());
    }

    @Test
    void importShouldRecognizeSameDataWithDifferentExportTimestamp()
            throws IOException {

        Path firstFile = writeBackup(
                createBackup("2026-11-30T10:00:00")
        );

        importService.importPrepared(
                importService.prepareImport(USER_ID, firstFile)
        );

        Path secondFile = writeBackup(
                createBackup("2026-12-01T12:00:00"),
                "second-backup.json"
        );

        DataImportService.PreparedImport prepared =
                importService.prepareImport(USER_ID, secondFile);

        assertEquals(0, prepared.preview().operationsToImport());
        assertEquals(2, prepared.preview().operationsAlreadyPresent());

        assertEquals(0, prepared.preview().budgetsToImport());
        assertEquals(1, prepared.preview().budgetsAlreadyPresent());

        DataImportService.ImportResult result =
                importService.importPrepared(prepared);

        assertEquals(0, result.operationsImported());
        assertEquals(2, result.operationsSkipped());

        assertEquals(2, operationRepository.findAll().size());
        assertEquals(1, budgetRepository.findAll().size());
    }

    // ==================== ПРОВЕРКА ИЗМЕНЕНИЯ ФАЙЛА ====================

    @Test
    void importShouldRejectFileChangedAfterPreview()
            throws IOException {

        Path file = writeBackup(createBackup());

        DataImportService.PreparedImport prepared =
                importService.prepareImport(USER_ID, file);

        String changedContent = createBackup()
                .replace(
                        "\"125.50\"",
                        "\"126.50\""
                );

        Files.writeString(file, changedContent);

        assertThrows(
                FinanceException.class,
                () -> importService.importPrepared(prepared)
        );

        assertEquals(8, categoryRepository.findAll().size());
        assertTrue(operationRepository.findAll().isEmpty());
        assertTrue(budgetRepository.findAll().isEmpty());
    }

    // ==================== СОПОСТАВЛЕНИЕ ОПЕРАЦИЙ ====================

    @Test
    void prepareImportShouldRecognizeExistingOperation()
            throws IOException {

        financeService.addIncome(
                WALLET_ID,
                new BigDecimal("100000"),
                5
        );

        FinancialOperation current =
                operationRepository.findAll().get(0);

        operationRepository.update(
                new FinancialOperation(
                        current.getId(),
                        current.getWalletId(),
                        LocalDateTime.of(
                                2026,
                                11,
                                30,
                                20,
                                56,
                                14,
                                665459300
                        ),
                        current.getAmount(),
                        current.getType(),
                        current.getCategoryId()
                )
        );

        Path file = writeBackup(createBackup());

        DataImportService.PreparedImport prepared =
                importService.prepareImport(USER_ID, file);

        assertEquals(
                1,
                prepared.preview().operationsAlreadyPresent()
        );

        assertEquals(
                1,
                prepared.preview().operationsToImport()
        );

        DataImportService.ImportResult result =
                importService.importPrepared(prepared);

        assertEquals(1, result.operationsSkipped());
        assertEquals(1, result.operationsImported());
        assertEquals(2, operationRepository.findAll().size());
    }

    // ==================== КОНФЛИКТЫ БЮДЖЕТОВ ====================

    @Test
    void prepareImportShouldRejectBudgetWithDifferentExistingLimit()
            throws IOException {

        budgetService.createBudget(
                USER_ID,
                1,
                new BigDecimal("10000"),
                YearMonth.of(2026, 11)
        );

        Path file = writeBackup(createBackup());

        assertThrows(
                FinanceException.class,
                () -> importService.prepareImport(USER_ID, file)
        );

        assertEquals(8, categoryRepository.findAll().size());
        assertTrue(operationRepository.findAll().isEmpty());
        assertEquals(1, budgetRepository.findAll().size());
    }

    // ==================== ПРОВЕРКА ЦЕЛОСТНОСТИ ====================

    @Test
    void prepareImportShouldRejectUnsupportedVersion()
            throws IOException {

        String invalidBackup = createBackup()
                .replace(
                        "\"version\": 1",
                        "\"version\": 2"
                );

        Path file = writeBackup(invalidBackup);

        assertThrows(
                FinanceException.class,
                () -> importService.prepareImport(USER_ID, file)
        );

        assertEquals(8, categoryRepository.findAll().size());
        assertTrue(operationRepository.findAll().isEmpty());
    }

    @Test
    void prepareImportShouldRejectOperationWithWrongCategoryType()
            throws IOException {

        String backup = createBackup();

        int operationsIndex = backup.indexOf("\"operations\"");

        String beforeOperations = backup.substring(0, operationsIndex);

        String operationsPart = backup.substring(operationsIndex)
                .replaceFirst(
                        "\"type\": \"EXPENSE\"",
                        "\"type\": \"INCOME\""
                );

        Path file = writeBackup(
                beforeOperations + operationsPart
        );

        assertThrows(
                FinanceException.class,
                () -> importService.prepareImport(USER_ID, file)
        );

        assertTrue(operationRepository.findAll().isEmpty());
    }

    @Test
    void prepareImportShouldRejectInvalidJson()
            throws IOException {

        Path file = writeBackup(
                "{ this is not valid json"
        );

        assertThrows(
                IOException.class,
                () -> importService.prepareImport(USER_ID, file)
        );
    }

    // ==================== ОТКАТ ПРИ ОШИБКЕ ====================

    @Test
    void importShouldRollbackCategoriesAndOperationsWhenBudgetSaveFails()
            throws IOException {

        FailingBudgetRepository failingRepository =
                new FailingBudgetRepository();

        initializeServices(failingRepository);

        Path file = writeBackup(createBackup());

        DataImportService.PreparedImport prepared =
                importService.prepareImport(USER_ID, file);

        assertThrows(
                IllegalStateException.class,
                () -> importService.importPrepared(prepared)
        );

        // Категория и операции, добавленные до сбоя,
        // должны быть удалены.
        assertEquals(8, categoryRepository.findAll().size());
        assertTrue(operationRepository.findAll().isEmpty());
        assertTrue(failingRepository.delegate.findAll().isEmpty());
    }

    // ==================== ТЕСТОВЫЙ JSON ====================

    private String createBackup() {
        return createBackup("2026-11-30T10:00:00");
    }

    private String createBackup(String exportedAt) {

        return """
                {
                  "format": "FinanceHelperBackup",
                  "version": 1,
                  "exportedAt": "%s",
                  "categories": [
                    {
                      "sourceCategoryId": 1,
                      "name": "Продукты",
                      "type": "EXPENSE"
                    },
                    {
                      "sourceCategoryId": 5,
                      "name": "Зарплата",
                      "type": "INCOME"
                    },
                    {
                      "sourceCategoryId": 9,
                      "name": "Медицина",
                      "type": "EXPENSE"
                    }
                  ],
                  "operations": [
                    {
                      "sourceOperationId": 11,
                      "createdAt": "2026-11-01T10:00:00",
                      "amount": "125.50",
                      "type": "EXPENSE",
                      "sourceCategoryId": 9
                    },
                    {
                      "sourceOperationId": 12,
                      "createdAt": "2026-11-30T20:56:14.665459300",
                      "amount": "100000",
                      "type": "INCOME",
                      "sourceCategoryId": 5
                    }
                  ],
                  "budgets": [
                    {
                      "sourceBudgetId": 7,
                      "sourceCategoryId": 1,
                      "amount": "30000",
                      "period": "2026-11"
                    }
                  ]
                }
                """.formatted(exportedAt);
    }

    private Path writeBackup(String content) throws IOException {
        return writeBackup(content, "backup.json");
    }

    private Path writeBackup(
            String content,
            String fileName
    ) throws IOException {

        Path file = temporaryDirectory.resolve(fileName);

        Files.writeString(file, content);

        return file;
    }

    // ==================== ТЕСТОВЫЙ РЕПОЗИТОРИЙ ====================

    private static final class FailingBudgetRepository
            implements BudgetRepository {

        private final InMemoryBudgetRepository delegate =
                new InMemoryBudgetRepository();

        @Override
        public void save(Budget budget) {
            throw new IllegalStateException(
                    "Искусственная ошибка сохранения бюджета."
            );
        }

        @Override
        public void update(Budget budget) {
            delegate.update(budget);
        }

        @Override
        public Optional<Budget> findById(long id) {
            return delegate.findById(id);
        }

        @Override
        public Optional<Budget>
        findByOwnerUserIdAndCategoryIdAndPeriod(
                long ownerUserId,
                long categoryId,
                YearMonth period
        ) {
            return delegate.findByOwnerUserIdAndCategoryIdAndPeriod(
                    ownerUserId,
                    categoryId,
                    period
            );
        }

        @Override
        public List<Budget> findByOwnerUserIdAndPeriod(
                long ownerUserId,
                YearMonth period
        ) {
            return delegate.findByOwnerUserIdAndPeriod(
                    ownerUserId,
                    period
            );
        }

        @Override
        public boolean existsByCategoryId(long categoryId) {
            return delegate.existsByCategoryId(categoryId);
        }

        @Override
        public boolean deleteById(long id) {
            return delegate.deleteById(id);
        }

        @Override
        public List<Budget> findAll() {
            return delegate.findAll();
        }
    }
}