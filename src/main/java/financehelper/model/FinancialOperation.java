
package financehelper.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class FinancialOperation {

    private final long id;
    private final long walletId;
    private final LocalDateTime createdAt;
    private final BigDecimal amount;
    private final OperationType type;
    private final long categoryId;

    /**
     * Номер связанного перевода.
     *
     * 0 означает обычную финансовую операцию.
     * Положительное значение означает, что операция
     * является частью перевода между пользователями.
     */
    private final long transferId;

    /**
     * Конструктор обычной финансовой операции.
     *
     * Сохранён для совместимости с существующим кодом.
     */
    public FinancialOperation(
            long id,
            long walletId,
            LocalDateTime createdAt,
            BigDecimal amount,
            OperationType type,
            long categoryId
    ) {
        this(
                id,
                walletId,
                createdAt,
                amount,
                type,
                categoryId,
                0
        );
    }

    /**
     * Конструктор финансовой операции
     * с возможностью указать идентификатор перевода.
     */
    public FinancialOperation(
            long id,
            long walletId,
            LocalDateTime createdAt,
            BigDecimal amount,
            OperationType type,
            long categoryId,
            long transferId
    ) {
        if (id <= 0) {
            throw new IllegalArgumentException(
                    "Номер операции должен быть положительным."
            );
        }

        if (walletId <= 0) {
            throw new IllegalArgumentException(
                    "Номер кошелька должен быть положительным."
            );
        }

        if (createdAt == null) {
            throw new IllegalArgumentException(
                    "Дата операции не указана."
            );
        }

        if (amount == null
                || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Сумма операции должна быть больше нуля."
            );
        }

        if (type == null) {
            throw new IllegalArgumentException(
                    "Тип операции не указан."
            );
        }

        if (categoryId <= 0) {
            throw new IllegalArgumentException(
                    "Номер категории должен быть положительным."
            );
        }

        if (transferId < 0) {
            throw new IllegalArgumentException(
                    "Идентификатор перевода не может быть отрицательным."
            );
        }

        this.id = id;
        this.walletId = walletId;
        this.createdAt = createdAt;
        this.amount = amount;
        this.type = type;
        this.categoryId = categoryId;
        this.transferId = transferId;
    }

    public long getId() {
        return id;
    }

    public long getWalletId() {
        return walletId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public OperationType getType() {
        return type;
    }

    public long getCategoryId() {
        return categoryId;
    }

    public long getTransferId() {
        return transferId;
    }

    /**
     * Проверяет, является ли операция частью перевода.
     */
    public boolean isTransfer() {
        return transferId > 0;
    }
}
