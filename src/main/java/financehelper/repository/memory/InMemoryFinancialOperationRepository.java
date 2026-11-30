package financehelper.repository.memory;

import financehelper.model.FinancialOperation;
import financehelper.model.OperationType;
import financehelper.repository.FinancialOperationRepository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class InMemoryFinancialOperationRepository
        implements FinancialOperationRepository {

    private final Map<Long, FinancialOperation> operations =
            new LinkedHashMap<>();

    @Override
    public synchronized void save(FinancialOperation operation) {
        if (operation == null) {
            throw new IllegalArgumentException(
                    "Финансовая операция не может быть пустой."
            );
        }

        if (operations.containsKey(operation.getId())) {
            throw new IllegalStateException(
                    "Операция с таким идентификатором уже существует."
            );
        }

        operations.put(operation.getId(), operation);
    }

    /**
     * Атомарное сохранение двух операций перевода.
     *
     * Перед изменением хранилища выполняются все проверки.
     * Поэтому ошибка валидации не оставляет частично сохранённую пару.
     */
    @Override
    public synchronized void saveTransferPair(
            FinancialOperation expense,
            FinancialOperation income
    ) {
        validateTransferPair(expense, income);

        // Проверяем оба идентификатора до первой записи.
        if (operations.containsKey(expense.getId())
                || operations.containsKey(income.getId())) {
            throw new IllegalStateException(
                    "Одна из операций перевода уже существует."
            );
        }

        // Обе записи добавляются под одной блокировкой.
        operations.put(expense.getId(), expense);
        operations.put(income.getId(), income);
    }

    private void validateTransferPair(
            FinancialOperation expense,
            FinancialOperation income
    ) {
        if (expense == null || income == null) {
            throw new IllegalArgumentException(
                    "Обе операции перевода должны быть заполнены."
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
                    "Первая операция перевода должна быть расходом."
            );
        }

        if (income.getType() != OperationType.INCOME) {
            throw new IllegalArgumentException(
                    "Вторая операция перевода должна быть доходом."
            );
        }

        if (expense.getAmount().compareTo(income.getAmount()) != 0) {
            throw new IllegalArgumentException(
                    "Суммы списания и зачисления должны совпадать."
            );
        }

        if (!expense.getCreatedAt().equals(income.getCreatedAt())) {
            throw new IllegalArgumentException(
                    "Операции перевода должны иметь одинаковое время создания."
            );
        }
    }

    @Override
    public synchronized void update(FinancialOperation operation) {
        if (operation == null) {
            throw new IllegalArgumentException(
                    "Финансовая операция не может быть пустой."
            );
        }

        FinancialOperation existing = operations.get(operation.getId());

        if (existing == null) {
            throw new IllegalStateException(
                    "Операция для обновления не найдена."
            );
        }

        if (existing.getWalletId() != operation.getWalletId()) {
            throw new IllegalStateException(
                    "Нельзя перенести операцию в другой кошелёк."
            );
        }

        operations.put(operation.getId(), operation);
    }

    @Override
    public synchronized boolean deleteById(long id) {
        if (id <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор операции должен быть положительным."
            );
        }

        return operations.remove(id) != null;
    }

    @Override
    public synchronized Optional<FinancialOperation> findById(long id) {
        if (id <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор операции должен быть положительным."
            );
        }

        return Optional.ofNullable(operations.get(id));
    }

    @Override
    public synchronized List<FinancialOperation> findByWalletId(
            long walletId
    ) {
        if (walletId <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор кошелька должен быть положительным."
            );
        }

        return operations.values()
                .stream()
                .filter(operation -> operation.getWalletId() == walletId)
                .toList();
    }

    @Override
    public synchronized boolean existsByCategoryId(long categoryId) {
        if (categoryId <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор категории должен быть положительным."
            );
        }

        return operations.values()
                .stream()
                .anyMatch(operation ->
                        operation.getCategoryId() == categoryId
                );
    }

    @Override
    public synchronized List<FinancialOperation> findAll() {
        return List.copyOf(operations.values());
    }
}