package financehelper.repository;

import financehelper.model.FinancialOperation;

import java.util.List;
import java.util.Optional;

public interface FinancialOperationRepository {

    // Сохранение новой операции.
    void save(FinancialOperation operation);

    /**
     * Атомарное сохранение пары операций перевода.
     *
     * Обе операции должны иметь один и тот же положительный transferId.
     * Первая операция должна быть расходом отправителя,
     * вторая операция должна быть доходом получателя.
     *
     * Метод должен сохранить обе операции либо ни одной.
     */
    void saveTransferPair(
            FinancialOperation expense,
            FinancialOperation income
    );

    // Обновление существующей операции.
    void update(FinancialOperation operation);

    // Удаление операции по ID.
    boolean deleteById(long id);

    // Поиск операции по ID.
    Optional<FinancialOperation> findById(long id);

    // Получение операций конкретного кошелька.
    List<FinancialOperation> findByWalletId(long walletId);

    // Проверка, используется ли категория в финансовых операциях.
    boolean existsByCategoryId(long categoryId);

    // Получение всех операций.
    List<FinancialOperation> findAll();
}