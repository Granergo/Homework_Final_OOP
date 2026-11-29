package financehelper.service;

import financehelper.exception.FinanceException;
import financehelper.model.Budget;
import financehelper.model.BudgetSummary;
import financehelper.model.Category;
import financehelper.model.FinancialOperation;
import financehelper.model.OperationType;
import financehelper.model.Wallet;
import financehelper.repository.BudgetRepository;
import financehelper.repository.CategoryRepository;
import financehelper.repository.FinancialOperationRepository;
import financehelper.repository.WalletRepository;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class BudgetService {

    private final BudgetRepository budgetRepository;
    private final CategoryRepository categoryRepository;
    private final FinancialOperationRepository operationRepository;
    private final WalletRepository walletRepository;

    private long nextBudgetId;

    public BudgetService(
            BudgetRepository budgetRepository,
            CategoryRepository categoryRepository,
            FinancialOperationRepository operationRepository,
            WalletRepository walletRepository
    ) {
        if (budgetRepository == null
                || categoryRepository == null
                || operationRepository == null
                || walletRepository == null) {
            throw new IllegalArgumentException(
                    "Репозитории бюджетов, категорий, операций и кошельков не должны быть пустыми."
            );
        }

        this.budgetRepository = budgetRepository;
        this.categoryRepository = categoryRepository;
        this.operationRepository = operationRepository;
        this.walletRepository = walletRepository;

        // Продолжаем нумерацию с учётом уже существующих бюджетов.
        long maxBudgetId = budgetRepository.findAll()
                .stream()
                .mapToLong(Budget::getId)
                .max()
                .orElse(0);

        if (maxBudgetId == Long.MAX_VALUE) {
            throw new IllegalStateException(
                    "Достигнут предел идентификаторов бюджетов."
            );
        }

        nextBudgetId = maxBudgetId + 1;
    }

    // ==================== СОЗДАНИЕ БЮДЖЕТА ====================

    public synchronized Budget createBudget(
            long ownerUserId,
            long categoryId,
            BigDecimal amount,
            YearMonth period
    ) {
        validateUserId(ownerUserId);
        validateAmount(amount);
        validatePeriod(period);

        Category category = findCategory(categoryId);

        validateCategoryAccess(category, ownerUserId);
        validateExpenseCategory(category);

        // На одну категорию пользователя допускается только один
        // бюджет за конкретный месяц.
        boolean alreadyExists = budgetRepository
                .findByOwnerUserIdAndCategoryIdAndPeriod(
                        ownerUserId,
                        categoryId,
                        period
                )
                .isPresent();

        if (alreadyExists) {
            throw new FinanceException(
                    "Для этой категории уже установлен бюджет на выбранный месяц."
            );
        }

        if (nextBudgetId <= 0 || nextBudgetId == Long.MAX_VALUE) {
            throw new IllegalStateException(
                    "Достигнут предел идентификаторов бюджетов."
            );
        }

        Budget budget = new Budget(
                nextBudgetId,
                ownerUserId,
                categoryId,
                amount,
                period
        );

        budgetRepository.save(budget);

        nextBudgetId++;

        return budget;
    }

    // ==================== ИЗМЕНЕНИЕ БЮДЖЕТА ====================

    public synchronized Budget updateBudget(
            long ownerUserId,
            long budgetId,
            BigDecimal newAmount
    ) {
        validateUserId(ownerUserId);
        validateAmount(newAmount);

        Budget existingBudget = findBudget(budgetId);

        validateOwnership(existingBudget, ownerUserId);

        // Категория, владелец и период остаются неизменными.
        Budget updatedBudget = new Budget(
                existingBudget.getId(),
                existingBudget.getOwnerUserId(),
                existingBudget.getCategoryId(),
                newAmount,
                existingBudget.getPeriod()
        );

        budgetRepository.update(updatedBudget);

        return updatedBudget;
    }

    // ==================== УДАЛЕНИЕ БЮДЖЕТА ====================

    public synchronized void deleteBudget(
            long ownerUserId,
            long budgetId
    ) {
        validateUserId(ownerUserId);

        Budget budget = findBudget(budgetId);

        validateOwnership(budget, ownerUserId);

        boolean deleted = budgetRepository.deleteById(budgetId);

        if (!deleted) {
            throw new FinanceException(
                    "Не удалось удалить бюджет."
            );
        }
    }

    // ==================== ПОЛУЧЕНИЕ БЮДЖЕТОВ ====================

    public List<BudgetSummary> getBudgetSummaries(
            long ownerUserId,
            YearMonth period
    ) {
        validateUserId(ownerUserId);
        validatePeriod(period);

        List<Budget> budgets =
                budgetRepository.findByOwnerUserIdAndPeriod(
                        ownerUserId,
                        period
                );

        if (budgets.isEmpty()) {
            return List.of();
        }

        // Ищем кошелёк владельца бюджета.
        Wallet wallet = walletRepository
                .findByOwnerUserId(ownerUserId)
                .orElse(null);

        // Если у пользователя пока нет кошелька,
        // считаем, что расходы равны нулю.
        List<FinancialOperation> operations = wallet == null
                ? List.of()
                : operationRepository.findByWalletId(wallet.getId());

        // Суммируем расходы по каждой категории за выбранный месяц.
        Map<Long, BigDecimal> expensesByCategory = new HashMap<>();

        for (FinancialOperation operation : operations) {

            if (operation.getType() != OperationType.EXPENSE) {
                continue;
            }

            if (!YearMonth.from(operation.getCreatedAt()).equals(period)) {
                continue;
            }

            expensesByCategory.merge(
                    operation.getCategoryId(),
                    operation.getAmount(),
                    BigDecimal::add
            );
        }

        List<BudgetSummary> summaries = new ArrayList<>();

        for (Budget budget : budgets) {

            Category category = findCategory(budget.getCategoryId());

            BigDecimal spent = expensesByCategory.getOrDefault(
                    budget.getCategoryId(),
                    BigDecimal.ZERO
            );

            summaries.add(
                    new BudgetSummary(
                            budget,
                            category.getName(),
                            spent
                    )
            );
        }

        // Сортируем бюджеты по названию категорий.
        summaries.sort(
                Comparator.comparing(
                        BudgetSummary::categoryName,
                        String.CASE_INSENSITIVE_ORDER
                )
        );

        return List.copyOf(summaries);
    }

    // ==================== ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ====================

    private Budget findBudget(long budgetId) {
        if (budgetId <= 0) {
            throw new FinanceException(
                    "Некорректный идентификатор бюджета."
            );
        }

        return budgetRepository.findById(budgetId)
                .orElseThrow(() -> new FinanceException(
                        "Бюджет не найден."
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
                        "Категория не найдена."
                ));
    }

    private void validateOwnership(
            Budget budget,
            long ownerUserId
    ) {
        if (budget.getOwnerUserId() != ownerUserId) {
            throw new FinanceException(
                    "У вас нет прав на управление этим бюджетом."
            );
        }
    }

    private void validateCategoryAccess(
            Category category,
            long ownerUserId
    ) {
        if (!category.isAvailableTo(ownerUserId)) {
            throw new FinanceException(
                    "У вас нет доступа к выбранной категории."
            );
        }
    }

    private void validateExpenseCategory(Category category) {
        if (category.getType() != OperationType.EXPENSE) {
            throw new FinanceException(
                    "Бюджет можно установить только для категории расходов."
            );
        }
    }

    private void validateUserId(long userId) {
        if (userId <= 0) {
            throw new FinanceException(
                    "Некорректный идентификатор пользователя."
            );
        }
    }

    private void validateAmount(BigDecimal amount) {
        if (amount == null
                || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new FinanceException(
                    "Сумма бюджета должна быть больше нуля."
            );
        }

        if (amount.stripTrailingZeros().scale() > 2) {
            throw new FinanceException(
                    "Сумма бюджета не может содержать более двух знаков после запятой."
            );
        }
    }

    private void validatePeriod(YearMonth period) {
        if (period == null) {
            throw new FinanceException(
                    "Необходимо указать месяц бюджета."
            );
        }
    }
}