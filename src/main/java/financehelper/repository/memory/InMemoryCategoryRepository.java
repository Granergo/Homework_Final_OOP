
package financehelper.repository.memory;

import financehelper.model.Category;
import financehelper.model.OperationType;
import financehelper.repository.CategoryRepository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public class InMemoryCategoryRepository implements CategoryRepository {

    private final Map<Long, Category> categories = new LinkedHashMap<>();

    @Override
    public void save(Category category) {
        if (category == null) {
            throw new IllegalArgumentException(
                    "Категория не может быть пустой."
            );
        }

        if (categories.containsKey(category.getId())) {
            throw new IllegalStateException(
                    "Категория с таким идентификатором уже существует."
            );
        }

        validateUniqueName(category, null);

        categories.put(category.getId(), category);
    }

    @Override
    public void update(Category category) {
        if (category == null) {
            throw new IllegalArgumentException(
                    "Категория не может быть пустой."
            );
        }

        Category existing = categories.get(category.getId());

        if (existing == null) {
            throw new IllegalStateException(
                    "Категория для обновления не найдена."
            );
        }

        // Владелец и тип категории не меняются.
        if (existing.getOwnerUserId() != category.getOwnerUserId()
                || existing.getType() != category.getType()) {
            throw new IllegalStateException(
                    "Нельзя изменить владельца или тип категории."
            );
        }

        validateUniqueName(category, category.getId());

        categories.put(category.getId(), category);
    }

    @Override
    public Optional<Category> findById(long id) {
        if (id <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор категории должен быть положительным."
            );
        }

        return Optional.ofNullable(categories.get(id));
    }

    @Override
    public List<Category> findByType(OperationType type) {
        if (type == null) {
            throw new IllegalArgumentException(
                    "Тип категории не указан."
            );
        }

        return categories.values()
                .stream()
                .filter(category -> category.getType() == type)
                .toList();
    }

    @Override
    public List<Category> findByOwnerUserId(long ownerUserId) {
        validateUserId(ownerUserId);

        return categories.values()
                .stream()
                .filter(category ->
                        category.getOwnerUserId() == ownerUserId
                )
                .toList();
    }

    @Override
    public List<Category> findAvailableForUser(long userId) {
        validateUserId(userId);

        return categories.values()
                .stream()
                .filter(category -> category.isAvailableTo(userId))
                .toList();
    }

    @Override
    public List<Category> findAvailableForUserAndType(
            long userId,
            OperationType type
    ) {
        validateUserId(userId);

        if (type == null) {
            throw new IllegalArgumentException(
                    "Тип категории не указан."
            );
        }

        return categories.values()
                .stream()
                .filter(category -> category.isAvailableTo(userId))
                .filter(category -> category.getType() == type)
                .toList();
    }

    @Override
    public boolean deleteById(long id) {
        if (id <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор категории должен быть положительным."
            );
        }

        return categories.remove(id) != null;
    }

    @Override
    public List<Category> findAll() {
        return List.copyOf(categories.values());
    }

    // Проверка уникальности названия категории.
    private void validateUniqueName(
            Category category,
            Long excludedId
    ) {
        String normalizedName = normalize(category.getName());

        boolean duplicate = categories.values()
                .stream()
                .filter(existing ->
                        excludedId == null
                                || existing.getId() != excludedId
                )
                .filter(existing ->
                        existing.getType() == category.getType()
                )
                .filter(existing ->
                        existing.getOwnerUserId() == category.getOwnerUserId()
                                || existing.isSystemCategory()
                                || category.isSystemCategory()
                )
                .anyMatch(existing ->
                        normalize(existing.getName()).equals(normalizedName)
                );

        if (duplicate) {
            throw new IllegalArgumentException(
                    "Категория с таким названием уже доступна пользователю."
            );
        }
    }

    // Нормализация названия для сравнения.
    private String normalize(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }

    private void validateUserId(long userId) {
        if (userId <= 0) {
            throw new IllegalArgumentException(
                    "Идентификатор пользователя должен быть положительным."
            );
        }
    }
}
