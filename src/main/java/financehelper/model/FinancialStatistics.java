package financehelper.model;

import java.math.BigDecimal;
import java.time.LocalDate;

public record FinancialStatistics(
        LocalDate fromDate,
        LocalDate toDate,
        BigDecimal totalIncome,
        BigDecimal totalExpenses,
        BigDecimal balance,
        long incomeOperationCount,
        long expenseOperationCount
) {

    public FinancialStatistics {
        if ((fromDate == null) != (toDate == null)) {
            throw new IllegalArgumentException(
                    "Начальная и конечная даты должны быть указаны одновременно."
            );
        }

        if (fromDate != null && fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException(
                    "Начальная дата не может быть позже конечной."
            );
        }

        if (totalIncome == null
                || totalExpenses == null
                || balance == null) {
            throw new IllegalArgumentException(
                    "Финансовые показатели не могут быть пустыми."
            );
        }

        if (incomeOperationCount < 0 || expenseOperationCount < 0) {
            throw new IllegalArgumentException(
                    "Количество операций не может быть отрицательным."
            );
        }
    }

    public long operationCount() {
        return incomeOperationCount + expenseOperationCount;
    }
}