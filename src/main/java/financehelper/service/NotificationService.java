package financehelper.service;

import financehelper.exception.FinanceException;
import financehelper.model.BudgetSummary;
import financehelper.model.Wallet;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class NotificationService {

    private final WalletService walletService;
    private final FinanceService financeService;
    private final BudgetService budgetService;

    public NotificationService(
            WalletService walletService,
            FinanceService financeService,
            BudgetService budgetService
    ) {
        if (walletService == null
                || financeService == null
                || budgetService == null) {
            throw new IllegalArgumentException(
                    "Сервисы уведомлений не должны быть пустыми."
            );
        }

        this.walletService = walletService;
        this.financeService = financeService;
        this.budgetService = budgetService;
    }

    // ==================== ТЕКУЩИЕ УВЕДОМЛЕНИЯ ====================

    public List<Notification> getCurrentNotifications(long userId) {
        return getNotifications(userId, YearMonth.now());
    }

    /**
     * Формирует список активных уведомлений за выбранный месяц.
     *
     * Уведомления не сохраняются отдельно:
     * их состояние определяется текущим балансом
     * и фактическим использованием бюджетов.
     */
    public List<Notification> getNotifications(
            long userId,
            YearMonth period
    ) {
        validateUserId(userId);

        if (period == null) {
            throw new FinanceException(
                    "Период проверки уведомлений не указан."
            );
        }

        Wallet wallet = walletService.findByOwnerUserId(userId)
                .orElseThrow(() -> new FinanceException(
                        "У пользователя отсутствует кошелёк."
                ));

        List<Notification> notifications = new ArrayList<>();

        checkNegativeBalance(
                wallet.getId(),
                notifications
        );

        checkBudgets(
                userId,
                period,
                notifications
        );

        // Критические уведомления отображаются первыми.
        notifications.sort(
                Comparator.comparingInt(notification ->
                        notification.severity() == Severity.CRITICAL
                                ? 0
                                : 1
                )
        );

        return List.copyOf(notifications);
    }

    // ==================== ПРОВЕРКА БАЛАНСА ====================

    private void checkNegativeBalance(
            long walletId,
            List<Notification> notifications
    ) {
        BigDecimal balance = financeService.getBalance(walletId);

        if (balance.compareTo(BigDecimal.ZERO) < 0) {
            notifications.add(
                    new Notification(
                            Severity.CRITICAL,
                            "Отрицательный баланс",
                            "Баланс кошелька составляет "
                                    + formatAmount(balance)
                                    + ". Расходы превышают доходы."
                    )
            );
        }
    }

    // ==================== ПРОВЕРКА БЮДЖЕТОВ ====================

    private void checkBudgets(
            long userId,
            YearMonth period,
            List<Notification> notifications
    ) {
        List<BudgetSummary> summaries =
                budgetService.getBudgetSummaries(userId, period);

        for (BudgetSummary summary : summaries) {

            if (summary.isExceeded()) {
                addExceededNotification(
                        summary,
                        notifications
                );

            } else if (summary.isLimitReached()) {
                addLimitReachedNotification(
                        summary,
                        notifications
                );

            } else if (summary.isWarning()) {
                addBudgetWarning(
                        summary,
                        notifications
                );
            }
        }
    }

    private void addExceededNotification(
            BudgetSummary summary,
            List<Notification> notifications
    ) {
        BigDecimal exceededAmount = summary.spent()
                .subtract(summary.budget().getAmount());

        notifications.add(
                new Notification(
                        Severity.CRITICAL,
                        "Превышен бюджет",
                        "Категория: \"" + summary.categoryName() + "\". "
                                + "Потрачено: " + formatAmount(summary.spent())
                                + ", лимит: "
                                + formatAmount(summary.budget().getAmount())
                                + ". Превышение: "
                                + formatAmount(exceededAmount) + "."
                )
        );
    }

    private void addLimitReachedNotification(
            BudgetSummary summary,
            List<Notification> notifications
    ) {
        notifications.add(
                new Notification(
                        Severity.WARNING,
                        "Бюджет исчерпан",
                        "Лимит категории \"" + summary.categoryName()
                                + "\" использован полностью: "
                                + formatAmount(summary.spent()) + "."
                )
        );
    }

    private void addBudgetWarning(
            BudgetSummary summary,
            List<Notification> notifications
    ) {
        notifications.add(
                new Notification(
                        Severity.WARNING,
                        "Приближение к лимиту бюджета",
                        "Категория: \"" + summary.categoryName() + "\". "
                                + "Использовано "
                                + summary.usagePercentage().toPlainString()
                                + "% бюджета. Потрачено: "
                                + formatAmount(summary.spent())
                                + ", лимит: "
                                + formatAmount(summary.budget().getAmount())
                                + ", остаток: "
                                + formatAmount(summary.remaining()) + "."
                )
        );
    }

    // ==================== ПРОВЕРКА ДАННЫХ ====================

    private void validateUserId(long userId) {
        if (userId <= 0) {
            throw new FinanceException(
                    "Некорректный идентификатор пользователя."
            );
        }
    }

    // ==================== ФОРМАТИРОВАНИЕ ====================

    private String formatAmount(BigDecimal amount) {
        return amount
                .setScale(2, RoundingMode.HALF_UP)
                .toPlainString() + " ₽";
    }

    // ==================== МОДЕЛЬ УВЕДОМЛЕНИЯ ====================

    public enum Severity {

        WARNING("ВНИМАНИЕ"),
        CRITICAL("КРИТИЧЕСКИ");

        private final String displayName;

        Severity(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }

    public record Notification(
            Severity severity,
            String title,
            String message
    ) {

        public Notification {
            if (severity == null) {
                throw new IllegalArgumentException(
                        "Уровень уведомления не указан."
                );
            }

            if (title == null || title.isBlank()) {
                throw new IllegalArgumentException(
                        "Заголовок уведомления не указан."
                );
            }

            if (message == null || message.isBlank()) {
                throw new IllegalArgumentException(
                        "Текст уведомления не указан."
                );
            }
        }
    }
}