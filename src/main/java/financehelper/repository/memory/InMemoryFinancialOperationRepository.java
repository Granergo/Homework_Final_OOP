
package financehelper.repository.memory;

import financehelper.model.FinancialOperation;
import financehelper.model.TransferIntegrityValidator;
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

    // ==================== СОХРАНЕНИЕ ОБЫЧНОЙ ОПЕРАЦИИ ====================

    @Override
    public synchronized void save(FinancialOperation operation) {
        if (operation == null) {
            throw new IllegalArgumentException(
                    "Финансовая операция не может быть пустой."
            );
        }

        if (operation.isTransfer()) {
            throw new IllegalArgumentException(
                    "Операции перевода можно сохранять "
                            + "только парным методом saveTransferPair()."
            );
        }

        if (operations.containsKey(operation.getId())) {
            throw new IllegalStateException(
                    "Операция с таким идентификатором уже существует."
            );
        }

        operations.put(operation.getId(), operation);
    }

    // ==================== АТОМАРНОЕ СОХРАНЕНИЕ ПЕРЕВОДА ====================

    @Override
    public synchronized void saveTransferPair(
            FinancialOperation expense,
            FinancialOperation income
    ) {
        TransferIntegrityValidator.validatePair(expense, income);

        // Проверяем оба ID до первой записи.
        if (operations.containsKey(expense.getId())
                || operations.containsKey(income.getId())) {
            throw new IllegalStateException(
                    "Одна из операций перевода уже существует."
            );
        }

        // Один transferId нельзя использовать повторно.
        boolean transferAlreadyExists = operations.values()
                .stream()
                .anyMatch(operation ->
                        operation.getTransferId() == expense.getTransferId()
                );

        if (transferAlreadyExists) {
            throw new IllegalStateException(
                    "Перевод с таким идентификатором уже существует."
            );
        }

        // Обе записи добавляются под одной блокировкой.
        operations.put(expense.getId(), expense);
        operations.put(income.getId(), income);
    }

    // ==================== ОБНОВЛЕНИЕ ОПЕРАЦИИ ====================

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

        if (existing.isTransfer() || operation.isTransfer()) {
            throw new IllegalStateException(
                    "Нельзя независимо изменять операцию перевода."
            );
        }

        if (existing.getWalletId() != operation.getWalletId()) {
            throw new IllegalStateException(
                    "Нельзя перенести операцию в другой кошелёк."
            );
        }

        operations.put(operation.getId(), operation);
    }

    // ==================== УДАЛЕНИЕ ОПЕРАЦИИ ====================

    @Override
    public synchronized boolean deleteById(long id) {
        if (id <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор операции должен быть положительным."
            );
        }

        FinancialOperation existing = operations.get(id);

        if (existing == null) {
            return false;
        }

        if (existing.isTransfer()) {
            throw new IllegalStateException(
                    "Нельзя независимо удалять операцию перевода."
            );
        }

        operations.remove(id);
        return true;
    }

    // ==================== ПОИСК ПО ID ====================

    @Override
    public synchronized Optional<FinancialOperation> findById(long id) {
        if (id <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор операции должен быть положительным."
            );
        }

        return Optional.ofNullable(operations.get(id));
    }

    // ==================== ПОИСК ПО КОШЕЛЬКУ ====================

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
                .filter(operation ->
                        operation.getWalletId() == walletId
                )
                .toList();
    }

    // ==================== ПРОВЕРКА КАТЕГОРИИ ====================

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

    // ==================== ПОЛУЧЕНИЕ ВСЕХ ОПЕРАЦИЙ ====================

    @Override
    public synchronized List<FinancialOperation> findAll() {
        return List.copyOf(operations.values());
    }
}
