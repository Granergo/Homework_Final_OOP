package financehelper.service;

import financehelper.exception.FinanceException;
import financehelper.model.Category;
import financehelper.model.OperationType;
import financehelper.repository.BudgetRepository;
import financehelper.repository.CategoryRepository;
import financehelper.repository.FinancialOperationRepository;

import java.util.List;

public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final FinancialOperationRepository operationRepository;
    private final BudgetRepository budgetRepository;

    private long nextCategoryId;

    public CategoryService(
            CategoryRepository categoryRepository,
            FinancialOperationRepository operationRepository,
            BudgetRepository budgetRepository
    ) {
        if (categoryRepository == null
                || operationRepository == null
                || budgetRepository == null) {
            throw new IllegalArgumentException(
                    "Репозитории категорий, операций и бюджетов не должны быть пустыми."
            );
        }

        this.categoryRepository = categoryRepository;
        this.operationRepository = operationRepository;
        this.budgetRepository = budgetRepository;

        initializeSystemCategories();

        long maxId = categoryRepository.findAll()
                .stream()
                .mapToLong(Category::getId)
                .max()
                .orElse(0);

        if (maxId == Long.MAX_VALUE) {
            throw new IllegalStateException(
                    "Достигнут предел идентификаторов категорий."
            );
        }

        nextCategoryId = maxId + 1;
    }

    // ==================== ПОЛУЧЕНИЕ КАТЕГОРИЙ ====================

    // Получение всех системных и собственных категорий пользователя.
    public List<Category> getCategoriesForUser(long userId) {
        validateUserId(userId);

        return categoryRepository.findAvailableForUser(userId);
    }

    // Получение доступных категорий определённого типа.
    public List<Category> getCategoriesForUser(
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

    // Получение только собственных категорий пользователя.
    // Системные категории сюда не попадают.
    public List<Category> getOwnedCategories(long userId) {
        validateUserId(userId);

        return categoryRepository.findByOwnerUserId(userId)
                .stream()
                .filter(category -> !category.isSystemCategory())
                .toList();
    }

    // ==================== СОЗДАНИЕ КАТЕГОРИИ ====================

    public synchronized Category createCategory(
            long ownerUserId,
            String name,
            OperationType type
    ) {
        validateUserId(ownerUserId);
        validateName(name);

        if (type == null) {
            throw new FinanceException(
                    "Необходимо указать тип категории."
            );
        }

        if (nextCategoryId <= 0 || nextCategoryId == Long.MAX_VALUE) {
            throw new IllegalStateException(
                    "Достигнут предел идентификаторов категорий."
            );
        }

        Category category = new Category(
                nextCategoryId,
                name,
                type,
                ownerUserId
        );

        categoryRepository.save(category);
        nextCategoryId++;

        return category;
    }

    // ==================== ПЕРЕИМЕНОВАНИЕ КАТЕГОРИИ ====================

    public synchronized Category renameCategory(
            long ownerUserId,
            long categoryId,
            String newName
    ) {
        validateUserId(ownerUserId);
        validateName(newName);

        Category category = findCategory(categoryId);

        validateOwnership(category, ownerUserId);

        Category updatedCategory = new Category(
                category.getId(),
                newName,
                category.getType(),
                category.getOwnerUserId()
        );

        categoryRepository.update(updatedCategory);

        return updatedCategory;
    }

    // ==================== УДАЛЕНИЕ КАТЕГОРИИ ====================

    public synchronized void deleteCategory(
            long ownerUserId,
            long categoryId
    ) {
        validateUserId(ownerUserId);

        Category category = findCategory(categoryId);

        validateOwnership(category, ownerUserId);

        // Нельзя удалить категорию, используемую в операциях.
        if (operationRepository.existsByCategoryId(categoryId)) {
            throw new FinanceException(
                    "Невозможно удалить категорию: она используется " +
                            "в одной или нескольких финансовых операциях."
            );
        }

        // Нельзя удалить категорию, для которой создан бюджет.
        if (budgetRepository.existsByCategoryId(categoryId)) {
            throw new FinanceException(
                    "Невозможно удалить категорию: для неё существует бюджет."
            );
        }

        boolean deleted = categoryRepository.deleteById(categoryId);

        if (!deleted) {
            throw new FinanceException(
                    "Не удалось удалить категорию."
            );
        }
    }

    // ==================== ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ====================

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
            Category category,
            long ownerUserId
    ) {
        if (category.isSystemCategory()) {
            throw new FinanceException(
                    "Системные категории нельзя изменять или удалять."
            );
        }

        if (category.getOwnerUserId() != ownerUserId) {
            throw new FinanceException(
                    "У вас нет прав на изменение этой категории."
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

    private void validateName(String name) {
        if (name == null || name.isBlank()) {
            throw new FinanceException(
                    "Название категории не может быть пустым."
            );
        }

        if (name.trim().length() > 50) {
            throw new FinanceException(
                    "Название категории не должно превышать 50 символов."
            );
        }
    }

    // ==================== СИСТЕМНЫЕ КАТЕГОРИИ ====================

    private void initializeSystemCategories() {
        if (!categoryRepository.findAll().isEmpty()) {
            return;
        }

        categoryRepository.save(
                new Category(1, "Продукты", OperationType.EXPENSE)
        );

        categoryRepository.save(
                new Category(2, "Транспорт", OperationType.EXPENSE)
        );

        categoryRepository.save(
                new Category(3, "Развлечения", OperationType.EXPENSE)
        );

        categoryRepository.save(
                new Category(4, "Коммунальные услуги", OperationType.EXPENSE)
        );

        categoryRepository.save(
                new Category(5, "Зарплата", OperationType.INCOME)
        );

        categoryRepository.save(
                new Category(6, "Премия", OperationType.INCOME)
        );

        categoryRepository.save(
                new Category(7, "Прочие доходы", OperationType.INCOME)
        );

        categoryRepository.save(
                new Category(8, "Прочие расходы", OperationType.EXPENSE)
        );
    }
}