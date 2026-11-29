package financehelper.model;

import java.math.BigDecimal;

public record PeriodComparison(
        FinancialStatistics firstPeriod,
        FinancialStatistics secondPeriod,
        BigDecimal incomeDifference,
        BigDecimal expenseDifference,
        BigDecimal balanceDifference
) {

    public PeriodComparison {
        if (firstPeriod == null || secondPeriod == null) {
            throw new IllegalArgumentException(
                    "Данные обоих периодов обязательны."
            );
        }

        if (incomeDifference == null
                || expenseDifference == null
                || balanceDifference == null) {
            throw new IllegalArgumentException(
                    "Разница финансовых показателей не может быть пустой."
            );
        }
    }
}