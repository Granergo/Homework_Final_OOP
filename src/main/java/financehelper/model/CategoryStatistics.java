package financehelper.model;

import java.math.BigDecimal;

public record CategoryStatistics(
        long categoryId,
        String categoryName,
        OperationType type,
        BigDecimal totalAmount,
        long operationCount,
        BigDecimal percentage
) {

    public CategoryStatistics {
        if (categoryId <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор категории должен быть положительным."
            );
        }

        if (categoryName == null || categoryName.isBlank()) {
            throw new IllegalArgumentException(
                    "Название категории не может быть пустым."
            );
        }

        if (type == null) {
            throw new IllegalArgumentException(
                    "Тип операции не указан."
            );
        }

        if (totalAmount == null
                || totalAmount.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(
                    "Сумма категории не может быть отрицательной."
            );
        }

        if (operationCount < 0) {
            throw new IllegalArgumentException(
                    "Количество операций не может быть отрицательным."
            );
        }

        if (percentage == null
                || percentage.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(
                    "Процент категории не может быть отрицательным."
            );
        }
    }
}