package financehelper.service;

import financehelper.exception.FinanceException;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FinanceServiceTest {

    private InMemoryWalletRepository walletRepository;
    private InMemoryFinancialOperationRepository operationRepository;
    private InMemoryCategoryRepository categoryRepository;
    private InMemoryBudgetRepository budgetRepository;

    private CategoryService categoryService;
    private FinanceService financeService;

    @BeforeEach
    void setUp() {
        walletRepository = new InMemoryWalletRepository();
        operationRepository = new InMemoryFinancialOperationRepository();
        categoryRepository = new InMemoryCategoryRepository();
        budgetRepository = new InMemoryBudgetRepository();

        categoryService = new CategoryService(
                categoryRepository,
                operationRepository,
                budgetRepository
        );

        walletRepository.save(
                new Wallet(1, 100, LocalDateTime.now())
        );

        walletRepository.save(
                new Wallet(2, 200, LocalDateTime.now())
        );

        financeService = new FinanceService(
                walletRepository,
                operationRepository,
                categoryRepository
        );
    }

    // ==================== ДОХОДЫ И РАСХОДЫ ====================

    @Test
    void addIncomeAndExpenseShouldCalculateBalance() {
        financeService.addIncome(1, new BigDecimal("1000.00"), 5);
        financeService.addExpense(1, new BigDecimal("250.50"), 1);

        assertEquals(
                new BigDecimal("1000.00"),
                financeService.getTotalIncome(1)
        );

        assertEquals(
                new BigDecimal("250.50"),
                financeService.getTotalExpenses(1)
        );

        assertEquals(
                new BigDecimal("749.50"),
                financeService.getBalance(1)
        );
    }

    @Test
    void balanceShouldBeZeroForWalletWithoutOperations() {
        assertEquals(
                BigDecimal.ZERO,
                financeService.getBalance(1)
        );
    }

    // ==================== ПРОВЕРКА СУММ ====================

    @Test
    void addOperationShouldRejectNullAmount() {
        assertThrows(
                FinanceException.class,
                () -> financeService.addIncome(1, null, 5)
        );
    }

    @Test
    void addOperationShouldRejectZeroAmount() {
        assertThrows(
                FinanceException.class,
                () -> financeService.addExpense(
                        1,
                        BigDecimal.ZERO,
                        1
                )
        );
    }

    @Test
    void addOperationShouldRejectAmountWithMoreThanTwoDecimalPlaces() {
        assertThrows(
                FinanceException.class,
                () -> financeService.addExpense(
                        1,
                        new BigDecimal("10.001"),
                        1
                )
        );
    }

    // ==================== ПРОВЕРКА КАТЕГОРИЙ ====================

    @Test
    void addOperationShouldRejectCategoryWithWrongType() {
        assertThrows(
                FinanceException.class,
                () -> financeService.addIncome(
                        1,
                        new BigDecimal("100"),
                        1
                )
        );
    }

    @Test
    void addOperationShouldRejectCategoryOwnedByAnotherUser() {
        long privateCategoryId = categoryService.createCategory(
                200,
                "Личные расходы",
                OperationType.EXPENSE
        ).getId();

        assertThrows(
                FinanceException.class,
                () -> financeService.addExpense(
                        1,
                        new BigDecimal("100"),
                        privateCategoryId
                )
        );
    }

    // ==================== ФИЛЬТРАЦИЯ ОПЕРАЦИЙ ====================

    @Test
    void getOperationsByCategoryShouldReturnOnlyMatchingOperations() {
        financeService.addExpense(1, new BigDecimal("15"), 1);
        financeService.addExpense(1, new BigDecimal("20"), 8);

        List<FinancialOperation> operations =
                financeService.getOperationsByCategory(1, 1);

        assertEquals(1, operations.size());
        assertEquals(1L, operations.get(0).getCategoryId());
    }

    @Test
    void getOperationsBetweenShouldIncludeOperationsInsideDateRange() {
        financeService.addIncome(1, new BigDecimal("500"), 5);

        List<FinancialOperation> operations =
                financeService.getOperationsBetween(
                        1,
                        LocalDate.now().minusDays(1),
                        LocalDate.now()
                );

        assertEquals(1, operations.size());
    }

    @Test
    void getOperationsBetweenShouldRejectReversedDateRange() {
        assertThrows(
                FinanceException.class,
                () -> financeService.getOperationsBetween(
                        1,
                        LocalDate.now(),
                        LocalDate.now().minusDays(1)
                )
        );
    }

    // ==================== РЕДАКТИРОВАНИЕ ОПЕРАЦИЙ ====================

    @Test
    void updateOperationShouldChangeAmountWithoutChangingOperationType() {
        FinancialOperation created = financeService.addExpense(
                1,
                new BigDecimal("30"),
                1
        );

        FinancialOperation updated = financeService.updateOperation(
                1,
                created.getId(),
                new BigDecimal("45.50"),
                1
        );

        assertEquals(
                new BigDecimal("45.50"),
                updated.getAmount()
        );

        assertEquals(
                OperationType.EXPENSE,
                updated.getType()
        );

        assertEquals(
                new BigDecimal("45.50"),
                financeService.getTotalExpenses(1)
        );
    }

    // ==================== УДАЛЕНИЕ ОПЕРАЦИЙ ====================

    @Test
    void deleteOperationShouldRemoveOperationAndRecalculateBalance() {
        FinancialOperation created = financeService.addIncome(
                1,
                new BigDecimal("100"),
                5
        );

        financeService.deleteOperation(1, created.getId());

        assertTrue(
                financeService.getOperations(1).isEmpty()
        );

        assertEquals(
                BigDecimal.ZERO,
                financeService.getBalance(1)
        );
    }

    // ==================== ПРОВЕРКА ДОСТУПА ====================

    @Test
    void getOperationShouldPreventAccessThroughAnotherWallet() {
        FinancialOperation created = financeService.addIncome(
                1,
                new BigDecimal("100"),
                5
        );

        assertThrows(
                FinanceException.class,
                () -> financeService.getOperation(
                        2,
                        created.getId()
                )
        );
    }
}