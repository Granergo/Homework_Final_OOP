package financehelper.service;

import financehelper.exception.FinanceException;
import financehelper.model.Category;
import financehelper.model.CategoryStatistics;
import financehelper.model.FinancialOperation;
import financehelper.model.FinancialStatistics;
import financehelper.model.OperationType;
import financehelper.model.PeriodComparison;
import financehelper.model.Wallet;
import financehelper.repository.memory.InMemoryBudgetRepository;
import financehelper.repository.memory.InMemoryCategoryRepository;
import financehelper.repository.memory.InMemoryFinancialOperationRepository;
import financehelper.repository.memory.InMemoryWalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StatisticsServiceTest {

    private static final long FIRST_USER_ID = 100;
    private static final long SECOND_USER_ID = 200;

    private InMemoryWalletRepository walletRepository;
    private InMemoryFinancialOperationRepository operationRepository;
    private InMemoryCategoryRepository categoryRepository;

    private CategoryService categoryService;
    private StatisticsService statisticsService;

    @BeforeEach
    void setUp() {

        walletRepository = new InMemoryWalletRepository();
        operationRepository =
                new InMemoryFinancialOperationRepository();
        categoryRepository = new InMemoryCategoryRepository();

        categoryService = new CategoryService(
                categoryRepository,
                operationRepository,
                new InMemoryBudgetRepository()
        );

        walletRepository.save(
                new Wallet(
                        1,
                        FIRST_USER_ID,
                        LocalDateTime.of(2026, 1, 1, 10, 0)
                )
        );

        walletRepository.save(
                new Wallet(
                        2,
                        SECOND_USER_ID,
                        LocalDateTime.of(2026, 1, 1, 10, 0)
                )
        );

        statisticsService = new StatisticsService(
                operationRepository,
                categoryRepository,
                walletRepository
        );
    }

    // ==================== ОБЩАЯ СТАТИСТИКА ====================

    @Test
    void getStatisticsShouldCalculateTotalsAndBalance() {

        addStandardOperations();

        FinancialStatistics statistics =
                statisticsService.getStatistics(FIRST_USER_ID);

        assertEquals(
                new BigDecimal("1200"),
                statistics.totalIncome()
        );

        assertEquals(
                new BigDecimal("1449"),
                statistics.totalExpenses()
        );

        assertEquals(
                new BigDecimal("-249"),
                statistics.balance()
        );

        assertEquals(2, statistics.incomeOperationCount());
        assertEquals(4, statistics.expenseOperationCount());
        assertEquals(6, statistics.operationCount());
    }

    @Test
    void getStatisticsShouldReturnZeroForWalletWithoutOperations() {

        FinancialStatistics statistics =
                statisticsService.getStatistics(SECOND_USER_ID);

        assertEquals(
                BigDecimal.ZERO,
                statistics.totalIncome()
        );

        assertEquals(
                BigDecimal.ZERO,
                statistics.totalExpenses()
        );

        assertEquals(
                BigDecimal.ZERO,
                statistics.balance()
        );

        assertEquals(0, statistics.operationCount());
    }

    @Test
    void getStatisticsShouldNotIncludeOperationsOfAnotherUser() {

        addStandardOperations();

        FinancialStatistics statistics =
                statisticsService.getStatistics(SECOND_USER_ID);

        assertEquals(
                new BigDecimal("5000"),
                statistics.totalIncome()
        );

        assertEquals(
                BigDecimal.ZERO,
                statistics.totalExpenses()
        );

        assertEquals(
                new BigDecimal("5000"),
                statistics.balance()
        );

        assertEquals(1, statistics.operationCount());
    }

    // ==================== СТАТИСТИКА ЗА ПЕРИОД ====================

    @Test
    void getStatisticsForPeriodShouldIncludeBoundaryDates() {

        addStandardOperations();

        FinancialStatistics statistics =
                statisticsService.getStatisticsForPeriod(
                        FIRST_USER_ID,
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 1, 31)
                );

        assertEquals(
                new BigDecimal("1200"),
                statistics.totalIncome()
        );

        assertEquals(
                new BigDecimal("150"),
                statistics.totalExpenses()
        );

        assertEquals(
                new BigDecimal("1050"),
                statistics.balance()
        );

        assertEquals(4, statistics.operationCount());
    }

    @Test
    void getStatisticsForPeriodShouldReturnZeroWhenNoOperationsExist() {

        FinancialStatistics statistics =
                statisticsService.getStatisticsForPeriod(
                        FIRST_USER_ID,
                        LocalDate.of(2024, 1, 1),
                        LocalDate.of(2024, 1, 31)
                );

        assertEquals(
                BigDecimal.ZERO,
                statistics.totalIncome()
        );

        assertEquals(
                BigDecimal.ZERO,
                statistics.totalExpenses()
        );

        assertEquals(0, statistics.operationCount());
    }

    @Test
    void getStatisticsForPeriodShouldRejectNullDates() {

        assertThrows(
                FinanceException.class,
                () -> statisticsService.getStatisticsForPeriod(
                        FIRST_USER_ID,
                        null,
                        LocalDate.of(2026, 1, 31)
                )
        );
    }

    @Test
    void getStatisticsForPeriodShouldRejectReversedDates() {

        assertThrows(
                FinanceException.class,
                () -> statisticsService.getStatisticsForPeriod(
                        FIRST_USER_ID,
                        LocalDate.of(2026, 2, 1),
                        LocalDate.of(2026, 1, 1)
                )
        );
    }

    // ==================== ДОХОДЫ ПО КАТЕГОРИЯМ ====================

    @Test
    void getIncomeStatisticsShouldReturnOnlyIncomeCategories() {

        addStandardOperations();

        List<CategoryStatistics> statistics =
                statisticsService.getCategoryStatistics(
                        FIRST_USER_ID,
                        OperationType.INCOME
                );

        assertEquals(2, statistics.size());

        assertEquals(
                "Зарплата",
                statistics.get(0).categoryName()
        );

        assertEquals(
                new BigDecimal("1000"),
                statistics.get(0).totalAmount()
        );

        assertEquals(
                "Премия",
                statistics.get(1).categoryName()
        );

        assertEquals(
                new BigDecimal("200"),
                statistics.get(1).totalAmount()
        );

        assertEquals(
                OperationType.INCOME,
                statistics.get(0).type()
        );
    }

    @Test
    void getIncomeStatisticsShouldCalculateCategoryPercentages() {

        addStandardOperations();

        List<CategoryStatistics> statistics =
                statisticsService.getCategoryStatistics(
                        FIRST_USER_ID,
                        OperationType.INCOME
                );

        assertEquals(
                new BigDecimal("83.3"),
                statistics.get(0).percentage()
        );

        assertEquals(
                new BigDecimal("16.7"),
                statistics.get(1).percentage()
        );
    }

    // ==================== РАСХОДЫ ПО КАТЕГОРИЯМ ====================

    @Test
    void getExpenseStatisticsShouldReturnOnlyExpenseCategories() {

        addStandardOperations();

        List<CategoryStatistics> statistics =
                statisticsService.getCategoryStatistics(
                        FIRST_USER_ID,
                        OperationType.EXPENSE
                );

        assertEquals(4, statistics.size());

        assertEquals(
                "Прочие расходы",
                statistics.get(0).categoryName()
        );

        assertEquals(
                new BigDecimal("999"),
                statistics.get(0).totalAmount()
        );

        assertEquals(
                OperationType.EXPENSE,
                statistics.get(0).type()
        );
    }

    @Test
    void getExpenseStatisticsShouldCalculatePercentages() {

        addStandardOperations();

        List<CategoryStatistics> statistics =
                statisticsService.getCategoryStatistics(
                        FIRST_USER_ID,
                        OperationType.EXPENSE,
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 1, 31)
                );

        assertEquals(2, statistics.size());

        assertEquals(
                new BigDecimal("66.7"),
                statistics.get(0).percentage()
        );

        assertEquals(
                new BigDecimal("33.3"),
                statistics.get(1).percentage()
        );
    }

    // ==================== ВЫБРАННЫЕ КАТЕГОРИИ ====================

    @Test
    void getSelectedCategoriesStatisticsShouldReturnOnlySelectedCategories() {

        addStandardOperations();

        List<CategoryStatistics> statistics =
                statisticsService.getCategoryStatisticsForCategories(
                        FIRST_USER_ID,
                        List.of(1L, 5L)
                );

        assertEquals(2, statistics.size());

        CategoryStatistics groceries = statistics.stream()
                .filter(category -> category.categoryId() == 1)
                .findFirst()
                .orElseThrow();

        CategoryStatistics salary = statistics.stream()
                .filter(category -> category.categoryId() == 5)
                .findFirst()
                .orElseThrow();

        assertEquals(
                new BigDecimal("100"),
                groceries.totalAmount()
        );

        assertEquals(
                new BigDecimal("1000"),
                salary.totalAmount()
        );
    }

    @Test
    void getSelectedCategoriesStatisticsShouldIncludeEmptyCategories() {

        addStandardOperations();

        List<CategoryStatistics> statistics =
                statisticsService.getCategoryStatisticsForCategories(
                        FIRST_USER_ID,
                        List.of(1L, 4L)
                );

        assertEquals(2, statistics.size());

        CategoryStatistics emptyCategory =
                statistics.stream()
                        .filter(category -> category.categoryId() == 4)
                        .findFirst()
                        .orElseThrow();

        assertEquals(
                BigDecimal.ZERO,
                emptyCategory.totalAmount()
        );

        assertEquals(0, emptyCategory.operationCount());
    }

    @Test
    void getSelectedCategoriesStatisticsShouldRejectEmptyList() {

        assertThrows(
                FinanceException.class,
                () -> statisticsService.getCategoryStatisticsForCategories(
                        FIRST_USER_ID,
                        List.of()
                )
        );
    }

    @Test
    void getSelectedCategoriesStatisticsShouldRejectDuplicateIds() {

        assertThrows(
                FinanceException.class,
                () -> statisticsService.getCategoryStatisticsForCategories(
                        FIRST_USER_ID,
                        List.of(1L, 1L)
                )
        );
    }

    @Test
    void getSelectedCategoriesStatisticsShouldRejectCategoryOfAnotherUser() {

        Category privateCategory =
                categoryService.createCategory(
                        FIRST_USER_ID,
                        "Личные доходы",
                        OperationType.INCOME
                );

        assertThrows(
                FinanceException.class,
                () -> statisticsService.getCategoryStatisticsForCategories(
                        SECOND_USER_ID,
                        List.of(privateCategory.getId())
                )
        );
    }

    // ==================== СРАВНЕНИЕ ПЕРИОДОВ ====================

    @Test
    void comparePeriodsShouldCalculateDifferences() {

        addStandardOperations();

        PeriodComparison comparison =
                statisticsService.comparePeriods(
                        FIRST_USER_ID,
                        LocalDate.of(2025, 12, 31),
                        LocalDate.of(2025, 12, 31),
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 1, 31)
                );

        assertEquals(
                new BigDecimal("1200"),
                comparison.incomeDifference()
        );

        assertEquals(
                new BigDecimal("-849"),
                comparison.expenseDifference()
        );

        assertEquals(
                new BigDecimal("2049"),
                comparison.balanceDifference()
        );
    }

    // ==================== ПРОВЕРКА ВХОДНЫХ ДАННЫХ ====================

    @Test
    void getStatisticsShouldRejectInvalidUserId() {

        assertThrows(
                FinanceException.class,
                () -> statisticsService.getStatistics(0)
        );
    }

    @Test
    void getStatisticsShouldRejectUserWithoutWallet() {

        assertThrows(
                FinanceException.class,
                () -> statisticsService.getStatistics(300)
        );
    }

    @Test
    void getCategoryStatisticsShouldRejectNullOperationType() {

        assertThrows(
                FinanceException.class,
                () -> statisticsService.getCategoryStatistics(
                        FIRST_USER_ID,
                        null
                )
        );
    }

    // ==================== ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ====================

    private void addStandardOperations() {

        // Доходы пользователя 100.
        addOperation(
                1,
                1,
                "2026-01-01",
                "1000",
                OperationType.INCOME,
                5
        );

        addOperation(
                2,
                1,
                "2026-01-15",
                "200",
                OperationType.INCOME,
                6
        );

        // Расходы пользователя 100.
        addOperation(
                3,
                1,
                "2026-01-10",
                "100",
                OperationType.EXPENSE,
                1
        );

        addOperation(
                4,
                1,
                "2026-01-20",
                "50",
                OperationType.EXPENSE,
                2
        );

        // Операция за пределами января.
        addOperation(
                5,
                1,
                "2025-12-31",
                "999",
                OperationType.EXPENSE,
                8
        );

        addOperation(
                6,
                1,
                "2026-02-01",
                "300",
                OperationType.EXPENSE,
                3
        );

        // Операция другого пользователя.
        addOperation(
                7,
                2,
                "2026-01-10",
                "5000",
                OperationType.INCOME,
                5
        );
    }

    private void addOperation(
            long id,
            long walletId,
            String date,
            String amount,
            OperationType type,
            long categoryId
    ) {
        operationRepository.save(
                new FinancialOperation(
                        id,
                        walletId,
                        LocalDate.parse(date).atTime(12, 0),
                        new BigDecimal(amount),
                        type,
                        categoryId
                )
        );
    }
}