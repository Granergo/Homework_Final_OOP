
package financehelper.service;

import financehelper.exception.FinanceException;
import financehelper.model.Category;
import financehelper.model.FinancialOperation;
import financehelper.model.OperationType;
import financehelper.model.TransferIntegrityValidator;
import financehelper.model.Wallet;
import financehelper.repository.CategoryRepository;
import financehelper.repository.FinancialOperationRepository;
import financehelper.repository.WalletRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

public class FinanceService {

    private final WalletRepository walletRepository;
    private final FinancialOperationRepository operationRepository;
    private final CategoryRepository categoryRepository;

    private long nextOperationId;
    private long nextTransferId;

    public FinanceService(
            WalletRepository walletRepository,
            FinancialOperationRepository operationRepository,
            CategoryRepository categoryRepository
    ) {
        if (walletRepository == null
                || operationRepository == null
                || categoryRepository == null) {
            throw new IllegalArgumentException(
                    "Репозитории не должны быть пустыми."
            );
        }

        this.walletRepository = walletRepository;
        this.operationRepository = operationRepository;
        this.categoryRepository = categoryRepository;

        List<FinancialOperation> existingOperations =
                operationRepository.findAll();

        // Не начинаем работу с повреждённой историей переводов.
        TransferIntegrityValidator.validateAll(existingOperations);

        long maxOperationId = existingOperations.stream()
                .mapToLong(FinancialOperation::getId)
                .max()
                .orElse(0);

        long maxTransferId = existingOperations.stream()
                .mapToLong(FinancialOperation::getTransferId)
                .max()
                .orElse(0);

        if (maxOperationId == Long.MAX_VALUE) {
            throw new IllegalStateException(
                    "Достигнут предел идентификаторов операций."
            );
        }

        if (maxTransferId == Long.MAX_VALUE) {
            throw new IllegalStateException(
                    "Достигнут предел идентификаторов переводов."
            );
        }

        nextOperationId = maxOperationId + 1;
        nextTransferId = maxTransferId + 1;
    }

    // ==================== СОЗДАНИЕ ДОХОДА ====================

    public synchronized FinancialOperation addIncome(
            long walletId,
            BigDecimal amount,
            long categoryId
    ) {
        return addOperation(
                walletId,
                amount,
                categoryId,
                OperationType.INCOME
        );
    }

    // ==================== СОЗДАНИЕ РАСХОДА ====================

    public synchronized FinancialOperation addExpense(
            long walletId,
            BigDecimal amount,
            long categoryId
    ) {
        return addOperation(
                walletId,
                amount,
                categoryId,
                OperationType.EXPENSE
        );
    }

    // ==================== АТОМАРНЫЙ ПЕРЕВОД ====================

    /**
     * Создаёт две связанные финансовые операции:
     * расход отправителя и доход получателя.
     *
     * Обе операции получают общий transferId.
     *
     * Оба кошелька, обе категории и достаточность средств
     * проверяются до сохранения операций.
     */
    public synchronized TransferOperations createTransferOperations(
            long senderWalletId,
            long recipientWalletId,
            BigDecimal amount,
            long expenseCategoryId,
            long incomeCategoryId
    ) {
        validateAmount(amount);

        Wallet senderWallet = findWallet(senderWalletId);
        Wallet recipientWallet = findWallet(recipientWalletId);

        if (senderWallet.getId() == recipientWallet.getId()
                || senderWallet.getOwnerUserId()
                == recipientWallet.getOwnerUserId()) {
            throw new FinanceException(
                    "Перевод должен выполняться между разными пользователями."
            );
        }

        Category expenseCategory = findCategory(expenseCategoryId);
        Category incomeCategory = findCategory(incomeCategoryId);

        validateCategoryAccess(
                expenseCategory,
                senderWallet.getOwnerUserId()
        );

        validateCategoryAccess(
                incomeCategory,
                recipientWallet.getOwnerUserId()
        );

        validateCategoryType(
                expenseCategory,
                OperationType.EXPENSE
        );

        validateCategoryType(
                incomeCategory,
                OperationType.INCOME
        );

        BigDecimal senderBalance = getBalance(senderWalletId);

        if (senderBalance.compareTo(amount) < 0) {
            throw new FinanceException(
                    "Недостаточно средств для выполнения перевода. "
                            + "Доступно: " + senderBalance.toPlainString()
                            + ", требуется: " + amount.toPlainString()
            );
        }

        // Для двух операций нужны два последовательных ID.
        if (nextOperationId <= 0
                || nextOperationId > Long.MAX_VALUE - 2) {
            throw new IllegalStateException(
                    "Недостаточно свободных идентификаторов операций."
            );
        }

        if (nextTransferId <= 0
                || nextTransferId == Long.MAX_VALUE) {
            throw new IllegalStateException(
                    "Достигнут предел идентификаторов переводов."
            );
        }

        long expenseOperationId = nextOperationId;
        long incomeOperationId = nextOperationId + 1;

        long transferId = nextTransferId;

        // Время обеих операций должно совпадать.
        LocalDateTime transferTime = LocalDateTime.now();

        FinancialOperation expense = new FinancialOperation(
                expenseOperationId,
                senderWallet.getId(),
                transferTime,
                amount,
                OperationType.EXPENSE,
                expenseCategory.getId(),
                transferId
        );

        FinancialOperation income = new FinancialOperation(
                incomeOperationId,
                recipientWallet.getId(),
                transferTime,
                amount,
                OperationType.INCOME,
                incomeCategory.getId(),
                transferId
        );

        // Репозиторий обязан сохранить обе операции
        // либо не сохранить ни одной.
        operationRepository.saveTransferPair(expense, income);

        // Номера увеличиваются только после успешного сохранения.
        nextOperationId += 2;
        nextTransferId++;

        return new TransferOperations(expense, income);
    }

    // ==================== ИМПОРТ ФИНАНСОВОЙ ОПЕРАЦИИ ====================

    /**
     * Создаёт обычную операцию с сохранением исходной даты и времени.
     *
     * Используется при восстановлении истории из резервной копии.
     * Новая операция получает новый локальный идентификатор
     * и привязывается к кошельку текущего пользователя.
     *
     * Импортируемая операция не является частью перевода.
     */
    public synchronized FinancialOperation importOperation(
            long walletId,
            BigDecimal amount,
            long categoryId,
            OperationType type,
            LocalDateTime createdAt
    ) {
        validateAmount(amount);

        if (type == null) {
            throw new FinanceException(
                    "Тип импортируемой операции не указан."
            );
        }

        if (createdAt == null) {
            throw new FinanceException(
                    "Дата импортируемой операции не указана."
            );
        }

        Wallet wallet = findWallet(walletId);
        Category category = findCategory(categoryId);

        validateCategoryAccess(
                category,
                wallet.getOwnerUserId()
        );

        validateCategoryType(category, type);

        if (nextOperationId <= 0
                || nextOperationId == Long.MAX_VALUE) {
            throw new IllegalStateException(
                    "Достигнут предел идентификаторов операций."
            );
        }

        FinancialOperation operation = new FinancialOperation(
                nextOperationId,
                wallet.getId(),
                createdAt,
                amount,
                type,
                category.getId()
        );

        operationRepository.save(operation);
        nextOperationId++;

        return operation;
    }

    // ==================== ВНУТРЕННЕЕ СОЗДАНИЕ ОПЕРАЦИИ ====================

    private FinancialOperation addOperation(
            long walletId,
            BigDecimal amount,
            long categoryId,
            OperationType type
    ) {
        validateAmount(amount);

        Wallet wallet = findWallet(walletId);
        Category category = findCategory(categoryId);

        validateCategoryAccess(
                category,
                wallet.getOwnerUserId()
        );

        validateCategoryType(category, type);

        if (nextOperationId <= 0
                || nextOperationId == Long.MAX_VALUE) {
            throw new IllegalStateException(
                    "Достигнут предел идентификаторов операций."
            );
        }

        FinancialOperation operation = new FinancialOperation(
                nextOperationId,
                wallet.getId(),
                LocalDateTime.now(),
                amount,
                type,
                category.getId()
        );

        operationRepository.save(operation);
        nextOperationId++;

        return operation;
    }

    // ==================== РЕДАКТИРОВАНИЕ ОПЕРАЦИЙ ====================

    public synchronized FinancialOperation updateOperation(
            long walletId,
            long operationId,
            BigDecimal newAmount,
            long newCategoryId
    ) {
        validateAmount(newAmount);

        FinancialOperation oldOperation =
                findWalletOperation(walletId, operationId);

        if (oldOperation.isTransfer()) {
            throw new FinanceException(
                    "Нельзя независимо редактировать операцию перевода №"
                            + oldOperation.getTransferId()
                            + ". Обе операции перевода должны оставаться связанными."
            );
        }

        Wallet wallet = findWallet(walletId);
        Category newCategory = findCategory(newCategoryId);

        validateCategoryAccess(
                newCategory,
                wallet.getOwnerUserId()
        );

        validateCategoryType(
                newCategory,
                oldOperation.getType()
        );

        FinancialOperation updatedOperation =
                new FinancialOperation(
                        oldOperation.getId(),
                        oldOperation.getWalletId(),
                        oldOperation.getCreatedAt(),
                        newAmount,
                        oldOperation.getType(),
                        newCategory.getId()
                );

        operationRepository.update(updatedOperation);

        return updatedOperation;
    }

    // ==================== УДАЛЕНИЕ ОПЕРАЦИЙ ====================

    public synchronized FinancialOperation deleteOperation(
            long walletId,
            long operationId
    ) {
        FinancialOperation operation =
                findWalletOperation(walletId, operationId);

        if (operation.isTransfer()) {
            throw new FinanceException(
                    "Нельзя независимо удалить операцию перевода №"
                            + operation.getTransferId()
                            + ". Обе операции перевода должны оставаться связанными."
            );
        }

        boolean deleted = operationRepository.deleteById(operationId);

        if (!deleted) {
            throw new IllegalStateException(
                    "Не удалось удалить финансовую операцию."
            );
        }

        return operation;
    }

    // ==================== ПОЛУЧЕНИЕ ОПЕРАЦИИ ====================

    public FinancialOperation getOperation(
            long walletId,
            long operationId
    ) {
        return findWalletOperation(walletId, operationId);
    }

    // ==================== БАЛАНС ====================

    public BigDecimal getBalance(long walletId) {
        return getTotalIncome(walletId)
                .subtract(getTotalExpenses(walletId));
    }

    public BigDecimal getTotalIncome(long walletId) {
        return getTotalByType(walletId, OperationType.INCOME);
    }

    public BigDecimal getTotalExpenses(long walletId) {
        return getTotalByType(walletId, OperationType.EXPENSE);
    }

    private BigDecimal getTotalByType(
            long walletId,
            OperationType type
    ) {
        validateWallet(walletId);

        return operationRepository.findByWalletId(walletId)
                .stream()
                .filter(operation -> operation.getType() == type)
                .map(FinancialOperation::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ==================== ПОЛНАЯ ИСТОРИЯ ====================

    public List<FinancialOperation> getOperations(long walletId) {
        validateWallet(walletId);

        return sortOperations(
                operationRepository.findByWalletId(walletId)
        );
    }

    // ==================== ПОИСК ПО КАТЕГОРИИ ====================

    public List<FinancialOperation> getOperationsByCategory(
            long walletId,
            long categoryId
    ) {
        Wallet wallet = findWallet(walletId);
        Category category = findCategory(categoryId);

        validateCategoryAccess(
                category,
                wallet.getOwnerUserId()
        );

        List<FinancialOperation> operations =
                operationRepository.findByWalletId(walletId);

        return sortOperations(
                operations.stream()
                        .filter(operation ->
                                operation.getCategoryId() == categoryId
                        )
                        .toList()
        );
    }

    // ==================== ФИЛЬТРАЦИЯ ПО ПЕРИОДУ ====================

    public List<FinancialOperation> getOperationsBetween(
            long walletId,
            LocalDate from,
            LocalDate to
    ) {
        validateWallet(walletId);

        if (from == null || to == null) {
            throw new FinanceException(
                    "Необходимо указать начальную и конечную даты."
            );
        }

        if (from.isAfter(to)) {
            throw new FinanceException(
                    "Начальная дата не может быть позже конечной."
            );
        }

        List<FinancialOperation> operations =
                operationRepository.findByWalletId(walletId);

        return sortOperations(
                operations.stream()
                        .filter(operation -> {
                            LocalDate operationDate =
                                    operation.getCreatedAt().toLocalDate();

                            return !operationDate.isBefore(from)
                                    && !operationDate.isAfter(to);
                        })
                        .toList()
        );
    }

    // ==================== КАТЕГОРИИ ====================

    public List<Category> getCategories(
            long userId,
            OperationType type
    ) {
        validateUserId(userId);

        if (type == null) {
            throw new FinanceException(
                    "Тип категории не указан."
            );
        }

        return categoryRepository.findAvailableForUserAndType(
                userId,
                type
        );
    }

    public List<Category> getAllCategories(long userId) {
        validateUserId(userId);

        return categoryRepository.findAvailableForUser(userId);
    }

    public String getCategoryName(
            long userId,
            long categoryId
    ) {
        Category category = findCategory(categoryId);

        validateCategoryAccess(category, userId);

        return category.getName();
    }

    // ==================== ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ====================

    private List<FinancialOperation> sortOperations(
            List<FinancialOperation> operations
    ) {
        return operations.stream()
                .sorted(
                        Comparator.comparing(
                                FinancialOperation::getCreatedAt
                        ).reversed()
                )
                .toList();
    }

    private void validateWallet(long walletId) {
        findWallet(walletId);
    }

    private Wallet findWallet(long walletId) {
        if (walletId <= 0) {
            throw new FinanceException(
                    "Некорректный идентификатор кошелька."
            );
        }

        return walletRepository.findById(walletId)
                .orElseThrow(() -> new FinanceException(
                        "Кошелёк не найден."
                ));
    }

    private Category findCategory(long categoryId) {
        if (categoryId <= 0) {
            throw new FinanceException(
                    "Некорректный идентификатор категории."
            );
        }

        return categoryRepository.findById(categoryId)
                .orElseThrow(() -> new FinanceException(
                        "Указанная категория не найдена."
                ));
    }

    private FinancialOperation findWalletOperation(
            long walletId,
            long operationId
    ) {
        findWallet(walletId);

        if (operationId <= 0) {
            throw new FinanceException(
                    "Некорректный идентификатор операции."
            );
        }

        FinancialOperation operation =
                operationRepository.findById(operationId)
                        .orElseThrow(() -> new FinanceException(
                                "Операция не найдена."
                        ));

        if (operation.getWalletId() != walletId) {
            throw new FinanceException(
                    "Операция не принадлежит текущему кошельку."
            );
        }

        return operation;
    }

    private void validateUserId(long userId) {
        if (userId <= 0) {
            throw new FinanceException(
                    "Некорректный идентификатор пользователя."
            );
        }
    }

    private void validateCategoryAccess(
            Category category,
            long userId
    ) {
        validateUserId(userId);

        if (!category.isAvailableTo(userId)) {
            throw new FinanceException(
                    "У вас нет доступа к выбранной категории."
            );
        }
    }

    private void validateCategoryType(
            Category category,
            OperationType expectedType
    ) {
        if (category.getType() != expectedType) {
            throw new FinanceException(
                    "Тип операции не соответствует выбранной категории."
            );
        }
    }

    private void validateAmount(BigDecimal amount) {
        if (amount == null
                || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new FinanceException(
                    "Сумма должна быть больше нуля."
            );
        }

        if (amount.stripTrailingZeros().scale() > 2) {
            throw new FinanceException(
                    "Сумма не может содержать более двух знаков после запятой."
            );
        }
    }

    // ==================== РЕЗУЛЬТАТ ПЕРЕВОДА ====================

    public record TransferOperations(
            FinancialOperation expense,
            FinancialOperation income
    ) {
    }
}
