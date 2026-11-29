package financehelper.repository;

import financehelper.model.Budget;

import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

public interface BudgetRepository {

    // Сохранение нового бюджета.
    void save(Budget budget);

    // Обновление существующего бюджета.
    void update(Budget budget);

    // Поиск бюджета по идентификатору.
    Optional<Budget> findById(long id);

    // Поиск бюджета пользователя по категории и периоду.
    Optional<Budget> findByOwnerUserIdAndCategoryIdAndPeriod(
            long ownerUserId,
            long categoryId,
            YearMonth period
    );

    // Получение всех бюджетов пользователя за определённый период.
    List<Budget> findByOwnerUserIdAndPeriod(
            long ownerUserId,
            YearMonth period
    );

    // Проверка, используется ли категория хотя бы в одном бюджете.
    boolean existsByCategoryId(long categoryId);

    // Удаление бюджета по идентификатору.
    boolean deleteById(long id);

    // Получение всех бюджетов.
    List<Budget> findAll();
}