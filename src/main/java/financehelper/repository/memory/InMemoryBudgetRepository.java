package financehelper.repository.memory;

import financehelper.model.Budget;
import financehelper.repository.BudgetRepository;

import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class InMemoryBudgetRepository implements BudgetRepository {

    private final Map<Long, Budget> budgets = new LinkedHashMap<>();

    @Override
    public void save(Budget budget) {
        if (budget == null) {
            throw new IllegalArgumentException(
                    "Бюджет не может быть пустым."
            );
        }

        if (budgets.containsKey(budget.getId())) {
            throw new IllegalStateException(
                    "Бюджет с таким идентификатором уже существует."
            );
        }

        validateUniqueBudget(budget, null);

        budgets.put(budget.getId(), budget);
    }

    @Override
    public void update(Budget budget) {
        if (budget == null) {
            throw new IllegalArgumentException(
                    "Бюджет не может быть пустым."
            );
        }

        Budget existing = budgets.get(budget.getId());

        if (existing == null) {
            throw new IllegalStateException(
                    "Бюджет для обновления не найден."
            );
        }

        // Нельзя менять владельца существующего бюджета.
        if (existing.getOwnerUserId() != budget.getOwnerUserId()) {
            throw new IllegalStateException(
                    "Нельзя изменить владельца бюджета."
            );
        }

        validateUniqueBudget(budget, budget.getId());

        budgets.put(budget.getId(), budget);
    }

    @Override
    public Optional<Budget> findById(long id) {
        if (id <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор бюджета должен быть положительным."
            );
        }

        return Optional.ofNullable(budgets.get(id));
    }

    @Override
    public Optional<Budget> findByOwnerUserIdAndCategoryIdAndPeriod(
            long ownerUserId,
            long categoryId,
            YearMonth period
    ) {
        validateUserId(ownerUserId);
        validateCategoryId(categoryId);
        validatePeriod(period);

        return budgets.values()
                .stream()
                .filter(budget ->
                        budget.getOwnerUserId() == ownerUserId
                )
                .filter(budget ->
                        budget.getCategoryId() == categoryId
                )
                .filter(budget ->
                        budget.getPeriod().equals(period)
                )
                .findFirst();
    }

    @Override
    public List<Budget> findByOwnerUserIdAndPeriod(
            long ownerUserId,
            YearMonth period
    ) {
        validateUserId(ownerUserId);
        validatePeriod(period);

        return budgets.values()
                .stream()
                .filter(budget ->
                        budget.getOwnerUserId() == ownerUserId
                )
                .filter(budget ->
                        budget.getPeriod().equals(period)
                )
                .toList();
    }

    @Override
    public boolean existsByCategoryId(long categoryId) {
        validateCategoryId(categoryId);

        return budgets.values()
                .stream()
                .anyMatch(budget ->
                        budget.getCategoryId() == categoryId
                );
    }

    @Override
    public boolean deleteById(long id) {
        if (id <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор бюджета должен быть положительным."
            );
        }

        return budgets.remove(id) != null;
    }

    @Override
    public List<Budget> findAll() {
        return List.copyOf(budgets.values());
    }

    // ==================== ПРОВЕРКА УНИКАЛЬНОСТИ ====================

    private void validateUniqueBudget(
            Budget budget,
            Long excludedId
    ) {
        boolean duplicate = budgets.values()
                .stream()
                .filter(existing ->
                        excludedId == null
                                || existing.getId() != excludedId
                )
                .anyMatch(existing ->
                        existing.getOwnerUserId() == budget.getOwnerUserId()
                                && existing.getCategoryId() == budget.getCategoryId()
                                && existing.getPeriod().equals(budget.getPeriod())
                );

        if (duplicate) {
            throw new IllegalArgumentException(
                    "Для этой категории уже существует бюджет на выбранный месяц."
            );
        }
    }

    // ==================== ПРОВЕРКА ВХОДНЫХ ДАННЫХ ====================

    private void validateUserId(long userId) {
        if (userId <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор пользователя должен быть положительным."
            );
        }
    }

    private void validateCategoryId(long categoryId) {
        if (categoryId <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор категории должен быть положительным."
            );
        }
    }

    private void validatePeriod(YearMonth period) {
        if (period == null) {
            throw new IllegalArgumentException(
                    "Период бюджета не указан."
            );
        }
    }
}