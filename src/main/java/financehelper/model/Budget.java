package financehelper.model;

import java.math.BigDecimal;
import java.time.YearMonth;

public class Budget {

    private final long id;
    private final long ownerUserId;
    private final long categoryId;
    private final BigDecimal amount;
    private final YearMonth period;

    public Budget(
            long id,
            long ownerUserId,
            long categoryId,
            BigDecimal amount,
            YearMonth period
    ) {
        if (id <= 0) {
            throw new IllegalArgumentException(
                    "Номер бюджета должен быть положительным."
            );
        }

        if (ownerUserId <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор владельца бюджета должен быть положительным."
            );
        }

        if (categoryId <= 0) {
            throw new IllegalArgumentException(
                    "Номер категории должен быть положительным."
            );
        }

        if (amount == null
                || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Сумма бюджета должна быть больше нуля."
            );
        }

        if (amount.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException(
                    "Сумма бюджета не может содержать более двух знаков после запятой."
            );
        }

        if (period == null) {
            throw new IllegalArgumentException(
                    "Период бюджета не указан."
            );
        }

        this.id = id;
        this.ownerUserId = ownerUserId;
        this.categoryId = categoryId;
        this.amount = amount;
        this.period = period;
    }

    public long getId() {
        return id;
    }

    public long getOwnerUserId() {
        return ownerUserId;
    }

    public long getCategoryId() {
        return categoryId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public YearMonth getPeriod() {
        return period;
    }
}