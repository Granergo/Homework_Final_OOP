package financehelper.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

public record BudgetSummary(
        Budget budget,
        String categoryName,
        BigDecimal spent
) {

    public BudgetSummary {
        if (budget == null) {
            throw new IllegalArgumentException(
                    "Бюджет не может быть пустым."
            );
        }

        if (categoryName == null || categoryName.isBlank()) {
            throw new IllegalArgumentException(
                    "Название категории не может быть пустым."
            );
        }

        if (spent == null || spent.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(
                    "Сумма расходов не может быть отрицательной."
            );
        }
    }

    // Остаток бюджета.
    public BigDecimal remaining() {
        return budget.getAmount().subtract(spent);
    }

    // Процент использования бюджета.
    public BigDecimal usagePercentage() {
        return spent
                .multiply(new BigDecimal("100"))
                .divide(
                        budget.getAmount(),
                        1,
                        RoundingMode.HALF_UP
                );
    }

    // Проверка превышения установленного лимита.
    public boolean isExceeded() {
        return spent.compareTo(budget.getAmount()) > 0;
    }

    // Проверка полного использования бюджета без превышения.
    public boolean isLimitReached() {
        return spent.compareTo(budget.getAmount()) == 0;
    }

    // Предупреждение при использовании от 80% до 100% бюджета.
    public boolean isWarning() {
        return usagePercentage().compareTo(
                new BigDecimal("80.0")
        ) >= 0 && !isExceeded() && !isLimitReached();
    }
}