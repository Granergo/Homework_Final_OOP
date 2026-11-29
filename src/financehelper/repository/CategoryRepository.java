
package financehelper.repository;

import financehelper.model.Category;
import financehelper.model.OperationType;

import java.util.List;
import java.util.Optional;

public interface CategoryRepository {

    // Сохранение новой категории.
    void save(Category category);

    // Обновление существующей категории.
    void update(Category category);

    // Поиск категории по идентификатору.
    Optional<Category> findById(long id);

    // Получение всех категорий определённого типа.
    List<Category> findByType(OperationType type);

    // Получение категорий конкретного владельца.
    List<Category> findByOwnerUserId(long ownerUserId);

    // Получение системных и собственных категорий пользователя.
    List<Category> findAvailableForUser(long userId);

    // Получение доступных пользователю категорий определённого типа.
    List<Category> findAvailableForUserAndType(
            long userId,
            OperationType type
    );

    // Удаление категории по идентификатору.
    boolean deleteById(long id);

    // Получение всех категорий.
    List<Category> findAll();
}
