
package financehelper.model;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class TransferIntegrityValidator {

    private TransferIntegrityValidator() {
    }

    /**
     * Проверяет целостность одной пары перевода.
     */
    public static void validatePair(
            FinancialOperation expense,
            FinancialOperation income
    ) {
        if (expense == null || income == null) {
            throw new IllegalArgumentException(
                    "Обе операции перевода должны быть заполнены."
            );
        }

        if (!expense.isTransfer() || !income.isTransfer()) {
            throw new IllegalArgumentException(
                    "Обе операции должны иметь идентификатор перевода."
            );
        }

        if (expense.getTransferId() != income.getTransferId()) {
            throw new IllegalArgumentException(
                    "Идентификаторы операций перевода не совпадают."
            );
        }

        if (expense.getId() == income.getId()) {
            throw new IllegalArgumentException(
                    "Операции перевода должны иметь разные идентификаторы."
            );
        }

        if (expense.getWalletId() == income.getWalletId()) {
            throw new IllegalArgumentException(
                    "Перевод должен выполняться между разными кошельками."
            );
        }

        if (expense.getType() != OperationType.EXPENSE) {
            throw new IllegalArgumentException(
                    "Списываемая операция должна быть расходом."
            );
        }

        if (income.getType() != OperationType.INCOME) {
            throw new IllegalArgumentException(
                    "Зачисляемая операция должна быть доходом."
            );
        }

        if (expense.getAmount().compareTo(income.getAmount()) != 0) {
            throw new IllegalArgumentException(
                    "Суммы списания и зачисления должны совпадать."
            );
        }

        if (!expense.getCreatedAt().equals(income.getCreatedAt())) {
            throw new IllegalArgumentException(
                    "Время операций перевода должно совпадать."
            );
        }
    }

    /**
     * Проверяет весь список финансовых операций.
     *
     * Каждому положительному transferId должны соответствовать
     * ровно две операции: расход и доход.
     */
    public static void validateAll(
            Collection<FinancialOperation> operations
    ) {
        if (operations == null) {
            throw new IllegalArgumentException(
                    "Список финансовых операций не указан."
            );
        }

        Map<Long, List<FinancialOperation>> transferGroups =
                new HashMap<>();

        Map<Long, java.util.ArrayList<FinancialOperation>> mutableGroups =
                new HashMap<>();

        for (FinancialOperation operation : operations) {

            if (operation == null) {
                throw new IllegalArgumentException(
                        "Финансовая операция не может быть пустой."
                );
            }

            if (!operation.isTransfer()) {
                continue;
            }

            mutableGroups
                    .computeIfAbsent(
                            operation.getTransferId(),
                            ignored -> new java.util.ArrayList<>()
                    )
                    .add(operation);
        }

        for (Map.Entry<Long, java.util.ArrayList<FinancialOperation>> entry
                : mutableGroups.entrySet()) {

            List<FinancialOperation> pair = entry.getValue();

            if (pair.size() != 2) {
                throw new IllegalArgumentException(
                        "Перевод №" + entry.getKey()
                                + " содержит " + pair.size()
                                + " операций вместо двух."
                );
            }

            FinancialOperation expense = pair.stream()
                    .filter(operation ->
                            operation.getType() == OperationType.EXPENSE
                    )
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "В переводе №" + entry.getKey()
                                    + " отсутствует операция списания."
                    ));

            FinancialOperation income = pair.stream()
                    .filter(operation ->
                            operation.getType() == OperationType.INCOME
                    )
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "В переводе №" + entry.getKey()
                                    + " отсутствует операция зачисления."
                    ));

            validatePair(expense, income);
        }
    }
}
