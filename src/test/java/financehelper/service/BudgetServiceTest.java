package financehelper.service;

import financehelper.exception.FinanceException;
import financehelper.model.Budget;
import financehelper.model.BudgetSummary;
import financehelper.model.FinancialOperation;
import financehelper.model.OperationType;
import financehelper.model.Wallet;
import financehelper.repository.memory.InMemoryBudgetRepository;
import financehelper.repository.memory.InMemoryCategoryRepository;
import financehelper.repository.memory.InMemoryFinancialOperationRepository;
import financehelper.repository.memory.InMemoryWalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BudgetServiceTest {

    private static final long FIRST_USER_ID = 100;
    private static final long SECOND_USER_ID = 200;

    private static final long FIRST_WALLET_ID = 1;
    private static final long SECOND_WALLET_ID = 2;

    private static final YearMonth NOVEMBER_2026 =
            YearMonth.of(2026, 11);

    private static final YearMonth DECEMBER_2026 =
            YearMonth.of(2026, 12);

    private InMemoryBudgetRepository budgetRepository;
    private InMemoryCategoryRepository categoryRepository;
    private InMemoryFinancialOperationRepository operationRepository;
    private InMemoryWalletRepository walletRepository;

    private CategoryService categoryService;
    private BudgetService budgetService;

    @BeforeEach
    void setUp() {
        budgetRepository = new InMemoryBudgetRepository();
        categoryRepository = new InMemoryCategoryRepository();
        operationRepository = new InMemoryFinancialOperationRepository();
        walletRepository = new InMemoryWalletRepository();

        // Создаём системные категории.
        categoryService = new CategoryService(
                categoryRepository,
                operationRepository,
                budgetRepository
        );

        // Создаём кошельки двух независимых пользователей.
        walletRepository.save(
                new Wallet(
                        FIRST_WALLET_ID,
                        FIRST_USER_ID,
                        LocalDateTime.now()
                )
        );

        walletRepository.save(
                new Wallet(
                        SECOND_WALLET_ID,
                        SECOND_USER_ID,
                        LocalDateTime.now()
                )
        );

        budgetService = new BudgetService(
                budgetRepository,
                categoryRepository,
                operationRepository,
                walletRepository
        );
    }

    // ==================== СОЗДАНИЕ БЮДЖЕТА ====================

    @Test
    void createBudgetShouldStoreBudgetForOwner() {
        Budget budget = budgetService.createBudget(
                FIRST_USER_ID,
                1,
                new BigDecimal("4000.00"),
                NOVEMBER_2026
        );

        assertEquals(FIRST_USER_ID, budget.getOwnerUserId());
        assertEquals(1L, budget.getCategoryId());
        assertEquals(new BigDecimal("4000.00"), budget.getAmount());
        assertEquals(NOVEMBER_2026, budget.getPeriod());

        assertTrue(
                budgetRepository.findById(budget.getId()).isPresent()
        );
    }

    @Test
    void createBudgetShouldRejectDuplicateBudgetForSameCategoryAndPeriod() {
        budgetService.createBudget(
                FIRST_USER_ID,
                1,
                new BigDecimal("4000"),
                NOVEMBER_2026
        );

        assertThrows(
                FinanceException.class,
                () -> budgetService.createBudget(
                        FIRST_USER_ID,
                        1,
                        new BigDecimal("5000"),
                        NOVEMBER_2026
                )
        );
    }

    @Test
    void createBudgetShouldAllowDifferentOwnersToUseSameSystemCategory() {
        Budget firstBudget = budgetService.createBudget(
                FIRST_USER_ID,
                1,
                new BigDecimal("4000"),
                NOVEMBER_2026
        );

        Budget secondBudget = budgetService.createBudget(
                SECOND_USER_ID,
                1,
                new BigDecimal("6000"),
                NOVEMBER_2026
        );

        assertTrue(firstBudget.getId() != secondBudget.getId());

        assertEquals(
                FIRST_USER_ID,
                firstBudget.getOwnerUserId()
        );

        assertEquals(
                SECOND_USER_ID,
                secondBudget.getOwnerUserId()
        );
    }

    @Test
    void createBudgetShouldAllowDifferentPeriodsForSameCategory() {
        Budget novemberBudget = budgetService.createBudget(
                FIRST_USER_ID,
                1,
                new BigDecimal("4000"),
                NOVEMBER_2026
        );

        Budget decemberBudget = budgetService.createBudget(
                FIRST_USER_ID,
                1,
                new BigDecimal("5000"),
                DECEMBER_2026
        );

        assertEquals(
                NOVEMBER_2026,
                novemberBudget.getPeriod()
        );

        assertEquals(
                DECEMBER_2026,
                decemberBudget.getPeriod()
        );

        assertEquals(2, budgetRepository.findAll().size());
    }

    @Test
    void createBudgetShouldRejectIncomeCategory() {
        assertThrows(
                FinanceException.class,
                () -> budgetService.createBudget(
                        FIRST_USER_ID,
                        5,
                        new BigDecimal("1000"),
                        NOVEMBER_2026
                )
        );
    }

    @Test
    void createBudgetShouldRejectCategoryOwnedByAnotherUser() {
        long privateCategoryId = categoryService.createCategory(
                SECOND_USER_ID,
                "Личные расходы",
                OperationType.EXPENSE
        ).getId();

        assertThrows(
                FinanceException.class,
                () -> budgetService.createBudget(
                        FIRST_USER_ID,
                        privateCategoryId,
                        new BigDecimal("1000"),
                        NOVEMBER_2026
                )
        );
    }

    @Test
    void createBudgetShouldRejectZeroAmount() {
        assertThrows(
                FinanceException.class,
                () -> budgetService.createBudget(
                        FIRST_USER_ID,
                        1,
                        BigDecimal.ZERO,
                        NOVEMBER_2026
                )
        );
    }

    @Test
    void createBudgetShouldRejectAmountWithMoreThanTwoDecimalPlaces() {
        assertThrows(
                FinanceException.class,
                () -> budgetService.createBudget(
                        FIRST_USER_ID,
                        1,
                        new BigDecimal("1000.001"),
                        NOVEMBER_2026
                )
        );
    }

    // ==================== РАСЧЁТ РАСХОДОВ ====================

    @Test
    void getBudgetSummariesShouldCountOnlyOwnerCategoryAndSelectedMonth() {
        budgetService.createBudget(
                FIRST_USER_ID,
                1,
                new BigDecimal("1000"),
                NOVEMBER_2026
        );

        // Расход владельца по нужной категории и месяцу.
        addOperation(
                1,
                FIRST_WALLET_ID,
                LocalDateTime.of(2026, 11, 10, 12, 0),
                new BigDecimal("400"),
                OperationType.EXPENSE,
                1
        );

        // Расход владельца по другой категории.
        addOperation(
                2,
                FIRST_WALLET_ID,
                LocalDateTime.of(2026, 11, 11, 12, 0),
                new BigDecimal("200"),
                OperationType.EXPENSE,
                2
        );

        // Доход владельца не должен учитываться в бюджете расходов.
        addOperation(
                3,
                FIRST_WALLET_ID,
                LocalDateTime.of(2026, 11, 12, 12, 0),
                new BigDecimal("500"),
                OperationType.INCOME,
                5
        );

        // Расход владельца по нужной категории, но в другом месяце.
        addOperation(
                4,
                FIRST_WALLET_ID,
                LocalDateTime.of(2026, 12, 10, 12, 0),
                new BigDecimal("300"),
                OperationType.EXPENSE,
                1
        );

        // Расход другого пользователя по той же системной категории.
        addOperation(
                5,
                SECOND_WALLET_ID,
                LocalDateTime.of(2026, 11, 13, 12, 0),
                new BigDecimal("900"),
                OperationType.EXPENSE,
                1
        );

        List<BudgetSummary> summaries =
                budgetService.getBudgetSummaries(
                        FIRST_USER_ID,
                        NOVEMBER_2026
                );

        assertEquals(1, summaries.size());

        assertEquals(
                new BigDecimal("400"),
                summaries.get(0).spent()
        );
    }

    @Test
    void summaryShouldCalculateRemainingAndUsagePercentage() {
        budgetService.createBudget(
                FIRST_USER_ID,
                1,
                new BigDecimal("1000"),
                NOVEMBER_2026
        );

        addOperation(
                1,
                FIRST_WALLET_ID,
                LocalDateTime.of(2026, 11, 10, 12, 0),
                new BigDecimal("250"),
                OperationType.EXPENSE,
                1
        );

        BudgetSummary summary = budgetService
                .getBudgetSummaries(FIRST_USER_ID, NOVEMBER_2026)
                .get(0);

        assertEquals(
                new BigDecimal("750"),
                summary.remaining()
        );

        assertEquals(
                new BigDecimal("25.0"),
                summary.usagePercentage()
        );

        assertFalse(summary.isExceeded());
        assertFalse(summary.isWarning());
    }

    // ==================== ПРЕДУПРЕЖДЕНИЯ И ПРЕВЫШЕНИЯ ====================

    @Test
    void summaryShouldShowWarningWhenBudgetUsageReaches80Percent() {
        budgetService.createBudget(
                FIRST_USER_ID,
                1,
                new BigDecimal("1000"),
                NOVEMBER_2026
        );

        addOperation(
                1,
                FIRST_WALLET_ID,
                LocalDateTime.of(2026, 11, 10, 12, 0),
                new BigDecimal("800"),
                OperationType.EXPENSE,
                1
        );

        BudgetSummary summary = budgetService
                .getBudgetSummaries(FIRST_USER_ID, NOVEMBER_2026)
                .get(0);

        assertTrue(summary.isWarning());
        assertFalse(summary.isExceeded());
        assertEquals(
                new BigDecimal("200"),
                summary.remaining()
        );
    }

    @Test
    void summaryShouldMarkBudgetAsFullyUsedAt100Percent() {
        budgetService.createBudget(
                FIRST_USER_ID,
                1,
                new BigDecimal("1000"),
                NOVEMBER_2026
        );

        addOperation(
                1,
                FIRST_WALLET_ID,
                LocalDateTime.of(2026, 11, 10, 12, 0),
                new BigDecimal("1000"),
                OperationType.EXPENSE,
                1
        );

        BudgetSummary summary = budgetService
                .getBudgetSummaries(FIRST_USER_ID, NOVEMBER_2026)
                .get(0);

        assertTrue(summary.isLimitReached());
        assertFalse(summary.isExceeded());
        assertFalse(summary.isWarning());

        assertEquals(
                BigDecimal.ZERO,
                summary.remaining()
        );
    }

    @Test
    void summaryShouldMarkExceededBudgetAndNegativeRemaining() {
        budgetService.createBudget(
                FIRST_USER_ID,
                1,
                new BigDecimal("1000"),
                NOVEMBER_2026
        );

        addOperation(
                1,
                FIRST_WALLET_ID,
                LocalDateTime.of(2026, 11, 10, 12, 0),
                new BigDecimal("1250"),
                OperationType.EXPENSE,
                1
        );

        BudgetSummary summary = budgetService
                .getBudgetSummaries(FIRST_USER_ID, NOVEMBER_2026)
                .get(0);

        assertTrue(summary.isExceeded());

        assertEquals(
                new BigDecimal("-250"),
                summary.remaining()
        );
    }

    // ==================== ИЗМЕНЕНИЕ БЮДЖЕТА ====================

    @Test
    void updateBudgetShouldChangeOnlyAmount() {
        Budget createdBudget = budgetService.createBudget(
                FIRST_USER_ID,
                1,
                new BigDecimal("1000"),
                NOVEMBER_2026
        );

        Budget updatedBudget = budgetService.updateBudget(
                FIRST_USER_ID,
                createdBudget.getId(),
                new BigDecimal("2000")
        );

        assertEquals(
                new BigDecimal("2000"),
                updatedBudget.getAmount()
        );

        assertEquals(
                createdBudget.getId(),
                updatedBudget.getId()
        );

        assertEquals(
                createdBudget.getOwnerUserId(),
                updatedBudget.getOwnerUserId()
        );

        assertEquals(
                createdBudget.getCategoryId(),
                updatedBudget.getCategoryId()
        );

        assertEquals(
                createdBudget.getPeriod(),
                updatedBudget.getPeriod()
        );
    }

    @Test
    void updateBudgetShouldRejectAnotherUsersAccess() {
        Budget budget = budgetService.createBudget(
                FIRST_USER_ID,
                1,
                new BigDecimal("1000"),
                NOVEMBER_2026
        );

        assertThrows(
                FinanceException.class,
                () -> budgetService.updateBudget(
                        SECOND_USER_ID,
                        budget.getId(),
                        new BigDecimal("2000")
                )
        );
    }

    // ==================== УДАЛЕНИЕ БЮДЖЕТА ====================

    @Test
    void deleteBudgetShouldRemoveBudget() {
        Budget budget = budgetService.createBudget(
                FIRST_USER_ID,
                1,
                new BigDecimal("1000"),
                NOVEMBER_2026
        );

        budgetService.deleteBudget(
                FIRST_USER_ID,
                budget.getId()
        );

        assertTrue(
                budgetRepository.findById(budget.getId()).isEmpty()
        );

        assertTrue(
                budgetService.getBudgetSummaries(
                        FIRST_USER_ID,
                        NOVEMBER_2026
                ).isEmpty()
        );
    }

    @Test
    void deleteBudgetShouldRejectAnotherUsersAccess() {
        Budget budget = budgetService.createBudget(
                FIRST_USER_ID,
                1,
                new BigDecimal("1000"),
                NOVEMBER_2026
        );

        assertThrows(
                FinanceException.class,
                () -> budgetService.deleteBudget(
                        SECOND_USER_ID,
                        budget.getId()
                )
        );

        assertTrue(
                budgetRepository.findById(budget.getId()).isPresent()
        );
    }

    // ==================== ВСПОМОГАТЕЛЬНЫЙ МЕТОД ====================

    private void addOperation(
            long operationId,
            long walletId,
            LocalDateTime createdAt,
            BigDecimal amount,
            OperationType type,
            long categoryId
    ) {
        operationRepository.save(
                new FinancialOperation(
                        operationId,
                        walletId,
                        createdAt,
                        amount,
                        type,
                        categoryId
                )
        );
    }
}