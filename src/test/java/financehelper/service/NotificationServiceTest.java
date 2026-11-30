package financehelper.service;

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
import static org.junit.jupiter.api.Assertions.assertTrue;

class NotificationServiceTest {

    private static final long FIRST_USER_ID = 100;
    private static final long SECOND_USER_ID = 200;

    private static final long FIRST_WALLET_ID = 1;
    private static final long SECOND_WALLET_ID = 2;

    private static final long EXPENSE_CATEGORY_ID = 1;
    private static final long INCOME_CATEGORY_ID = 5;

    private static final YearMonth NOVEMBER_2026 =
            YearMonth.of(2026, 11);

    private static final YearMonth DECEMBER_2026 =
            YearMonth.of(2026, 12);

    private InMemoryWalletRepository walletRepository;
    private InMemoryFinancialOperationRepository operationRepository;
    private InMemoryCategoryRepository categoryRepository;
    private InMemoryBudgetRepository budgetRepository;

    private FinanceService financeService;
    private BudgetService budgetService;
    private WalletService walletService;
    private NotificationService notificationService;

    @BeforeEach
    void setUp() {
        walletRepository = new InMemoryWalletRepository();
        operationRepository = new InMemoryFinancialOperationRepository();
        categoryRepository = new InMemoryCategoryRepository();
        budgetRepository = new InMemoryBudgetRepository();

        // Инициализация системных категорий.
        new CategoryService(
                categoryRepository,
                operationRepository,
                budgetRepository
        );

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

        walletService = new WalletService(walletRepository);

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

        notificationService = new NotificationService(
                walletService,
                financeService,
                budgetService
        );
    }

    // ==================== СОСТОЯНИЕ БЕЗ ПРЕДУПРЕЖДЕНИЙ ====================

    @Test
    void shouldReturnEmptyListWhenThereAreNoProblems() {
        List<NotificationService.Notification> notifications =
                notificationService.getNotifications(
                        FIRST_USER_ID,
                        NOVEMBER_2026
                );

        assertTrue(notifications.isEmpty());
    }

    // ==================== ОТРИЦАТЕЛЬНЫЙ БАЛАНС ====================

    @Test
    void shouldNotifyWhenBalanceBecomesNegative() {
        addExpense(
                FIRST_WALLET_ID,
                "100.00",
                NOVEMBER_2026
        );

        List<NotificationService.Notification> notifications =
                notificationService.getNotifications(
                        FIRST_USER_ID,
                        NOVEMBER_2026
                );

        assertEquals(1, notifications.size());

        assertEquals(
                NotificationService.Severity.CRITICAL,
                notifications.get(0).severity()
        );

        assertEquals(
                "Отрицательный баланс",
                notifications.get(0).title()
        );

        assertTrue(
                notifications.get(0).message().contains("-100.00 ₽")
        );
    }

    // ==================== ПОРОГ 80% ====================

    @Test
    void shouldWarnWhenBudgetUsageReaches80Percent() {
        createBudget(
                FIRST_USER_ID,
                "1000.00",
                NOVEMBER_2026
        );

        addIncome(FIRST_WALLET_ID, "1000.00", NOVEMBER_2026);
        addExpense(FIRST_WALLET_ID, "800.00", NOVEMBER_2026);

        List<NotificationService.Notification> notifications =
                notificationService.getNotifications(
                        FIRST_USER_ID,
                        NOVEMBER_2026
                );

        assertEquals(1, notifications.size());

        assertEquals(
                NotificationService.Severity.WARNING,
                notifications.get(0).severity()
        );

        assertEquals(
                "Приближение к лимиту бюджета",
                notifications.get(0).title()
        );

        assertTrue(
                notifications.get(0).message().contains("80.0%")
        );
    }

    @Test
    void shouldNotWarnWhenBudgetUsageIsBelow80Percent() {
        createBudget(
                FIRST_USER_ID,
                "1000.00",
                NOVEMBER_2026
        );

        addIncome(FIRST_WALLET_ID, "1000.00", NOVEMBER_2026);
        addExpense(FIRST_WALLET_ID, "799.00", NOVEMBER_2026);

        List<NotificationService.Notification> notifications =
                notificationService.getNotifications(
                        FIRST_USER_ID,
                        NOVEMBER_2026
                );

        assertTrue(notifications.isEmpty());
    }

    // ==================== ПОЛНОЕ ИСПОЛЬЗОВАНИЕ БЮДЖЕТА ====================

    @Test
    void shouldWarnWhenBudgetIsFullyUsed() {
        createBudget(
                FIRST_USER_ID,
                "1000.00",
                NOVEMBER_2026
        );

        addIncome(FIRST_WALLET_ID, "1000.00", NOVEMBER_2026);
        addExpense(FIRST_WALLET_ID, "1000.00", NOVEMBER_2026);

        List<NotificationService.Notification> notifications =
                notificationService.getNotifications(
                        FIRST_USER_ID,
                        NOVEMBER_2026
                );

        assertEquals(1, notifications.size());

        assertEquals(
                NotificationService.Severity.WARNING,
                notifications.get(0).severity()
        );

        assertEquals(
                "Бюджет исчерпан",
                notifications.get(0).title()
        );
    }

    // ==================== ПРЕВЫШЕНИЕ БЮДЖЕТА ====================

    @Test
    void shouldGenerateCriticalNotificationWhenBudgetIsExceeded() {
        createBudget(
                FIRST_USER_ID,
                "1000.00",
                NOVEMBER_2026
        );

        addIncome(FIRST_WALLET_ID, "1500.00", NOVEMBER_2026);
        addExpense(FIRST_WALLET_ID, "1100.00", NOVEMBER_2026);

        List<NotificationService.Notification> notifications =
                notificationService.getNotifications(
                        FIRST_USER_ID,
                        NOVEMBER_2026
                );

        assertEquals(1, notifications.size());

        assertEquals(
                NotificationService.Severity.CRITICAL,
                notifications.get(0).severity()
        );

        assertEquals(
                "Превышен бюджет",
                notifications.get(0).title()
        );

        assertTrue(
                notifications.get(0).message().contains("100.00 ₽")
        );
    }

    // ==================== ИЗОЛЯЦИЯ ПОЛЬЗОВАТЕЛЕЙ ====================

    @Test
    void shouldNotShowAnotherUsersBudgetNotifications() {
        createBudget(
                SECOND_USER_ID,
                "1000.00",
                NOVEMBER_2026
        );

        addIncome(SECOND_WALLET_ID, "1000.00", NOVEMBER_2026);
        addExpense(SECOND_WALLET_ID, "800.00", NOVEMBER_2026);

        List<NotificationService.Notification> firstUserNotifications =
                notificationService.getNotifications(
                        FIRST_USER_ID,
                        NOVEMBER_2026
                );

        List<NotificationService.Notification> secondUserNotifications =
                notificationService.getNotifications(
                        SECOND_USER_ID,
                        NOVEMBER_2026
                );

        assertTrue(firstUserNotifications.isEmpty());
        assertEquals(1, secondUserNotifications.size());
    }

    // ==================== ПРОВЕРКА ПЕРИОДА ====================

    @Test
    void shouldIgnoreBudgetsFromAnotherPeriod() {
        createBudget(
                FIRST_USER_ID,
                "1000.00",
                DECEMBER_2026
        );

        addIncome(FIRST_WALLET_ID, "1000.00", DECEMBER_2026);
        addExpense(FIRST_WALLET_ID, "900.00", DECEMBER_2026);

        List<NotificationService.Notification> notifications =
                notificationService.getNotifications(
                        FIRST_USER_ID,
                        NOVEMBER_2026
                );

        assertFalse(notifications.stream().anyMatch(notification ->
                notification.title().equals("Превышен бюджет")
        ));

        assertTrue(notifications.isEmpty());
    }

    // ==================== ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ====================

    private void createBudget(
            long userId,
            String amount,
            YearMonth period
    ) {
        budgetService.createBudget(
                userId,
                EXPENSE_CATEGORY_ID,
                new BigDecimal(amount),
                period
        );
    }

    private void addIncome(
            long walletId,
            String amount,
            YearMonth period
    ) {
        financeService.importOperation(
                walletId,
                new BigDecimal(amount),
                INCOME_CATEGORY_ID,
                OperationType.INCOME,
                period.atDay(10).atTime(12, 0)
        );
    }

    private void addExpense(
            long walletId,
            String amount,
            YearMonth period
    ) {
        financeService.importOperation(
                walletId,
                new BigDecimal(amount),
                EXPENSE_CATEGORY_ID,
                OperationType.EXPENSE,
                period.atDay(15).atTime(12, 0)
        );
    }
}