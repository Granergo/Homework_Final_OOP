package financehelper.service;

import financehelper.exception.FinanceException;
import financehelper.model.Budget;
import financehelper.model.Category;
import financehelper.model.FinancialOperation;
import financehelper.model.OperationType;
import financehelper.repository.memory.InMemoryBudgetRepository;
import financehelper.repository.memory.InMemoryCategoryRepository;
import financehelper.repository.memory.InMemoryFinancialOperationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CategoryServiceTest {

    private InMemoryCategoryRepository categoryRepository;
    private InMemoryFinancialOperationRepository operationRepository;
    private InMemoryBudgetRepository budgetRepository;
    private CategoryService categoryService;

    @BeforeEach
    void setUp() {
        categoryRepository = new InMemoryCategoryRepository();
        operationRepository = new InMemoryFinancialOperationRepository();
        budgetRepository = new InMemoryBudgetRepository();

        categoryService = new CategoryService(
                categoryRepository,
                operationRepository,
                budgetRepository
        );
    }

    @Test
    void constructorShouldInitializeSystemCategories() {
        List<Category> categories = categoryService.getCategoriesForUser(100);

        assertEquals(8, categories.size());
        assertTrue(categories.stream().allMatch(Category::isSystemCategory));
    }

    @Test
    void constructorShouldNotDuplicateExistingSystemCategories() {
        new CategoryService(
                categoryRepository,
                operationRepository,
                budgetRepository
        );

        assertEquals(8, categoryRepository.findAll().size());
    }

    @Test
    void createCategoryShouldAssignOwnerAndOperationType() {
        Category category = categoryService.createCategory(
                100,
                "Путешествия",
                OperationType.EXPENSE
        );

        assertEquals(100L, category.getOwnerUserId());
        assertEquals(OperationType.EXPENSE, category.getType());
        assertTrue(categoryService.getCategoriesForUser(100)
                .contains(category));
    }

    @Test
    void createCategoryShouldRejectDuplicateNameForSameOwnerAndType() {
        categoryService.createCategory(
                100,
                "Путешествия",
                OperationType.EXPENSE
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> categoryService.createCategory(
                        100,
                        " путешествия ",
                        OperationType.EXPENSE
                )
        );
    }

    @Test
    void createCategoryShouldAllowSameNameForDifferentOwners() {
        Category first = categoryService.createCategory(
                100,
                "Путешествия",
                OperationType.EXPENSE
        );

        Category second = categoryService.createCategory(
                200,
                "Путешествия",
                OperationType.EXPENSE
        );

        assertTrue(first.getId() != second.getId());
        assertEquals(100L, first.getOwnerUserId());
        assertEquals(200L, second.getOwnerUserId());
    }

    @Test
    void renameCategoryShouldChangeNameForOwner() {
        Category created = categoryService.createCategory(
                100,
                "Старое название",
                OperationType.EXPENSE
        );

        Category updated = categoryService.renameCategory(
                100,
                created.getId(),
                "Новое название"
        );

        assertEquals("Новое название", updated.getName());
        assertEquals(
                "Новое название",
                categoryRepository.findById(created.getId())
                        .orElseThrow()
                        .getName()
        );
    }

    @Test
    void renameCategoryShouldRejectSystemCategory() {
        assertThrows(
                FinanceException.class,
                () -> categoryService.renameCategory(
                        100,
                        1,
                        "Новое название"
                )
        );
    }

    @Test
    void deleteCategoryShouldRejectSystemCategory() {
        assertThrows(
                FinanceException.class,
                () -> categoryService.deleteCategory(100, 1)
        );
    }

    @Test
    void deleteCategoryShouldRejectCategoryUsedByOperation() {
        Category category = categoryService.createCategory(
                100,
                "Покупки",
                OperationType.EXPENSE
        );

        operationRepository.save(
                new FinancialOperation(
                        1,
                        1,
                        LocalDateTime.now(),
                        new BigDecimal("25"),
                        OperationType.EXPENSE,
                        category.getId()
                )
        );

        assertThrows(
                FinanceException.class,
                () -> categoryService.deleteCategory(
                        100,
                        category.getId()
                )
        );
    }

    @Test
    void deleteCategoryShouldRejectCategoryWithBudget() {
        Category category = categoryService.createCategory(
                100,
                "Плановые покупки",
                OperationType.EXPENSE
        );

        budgetRepository.save(
                new Budget(
                        1,
                        100,
                        category.getId(),
                        new BigDecimal("1000"),
                        YearMonth.now()
                )
        );

        assertThrows(
                FinanceException.class,
                () -> categoryService.deleteCategory(
                        100,
                        category.getId()
                )
        );
    }

    @Test
    void deleteCategoryShouldRemoveUnusedOwnedCategory() {
        Category category = categoryService.createCategory(
                100,
                "Временная категория",
                OperationType.EXPENSE
        );

        categoryService.deleteCategory(100, category.getId());

        assertTrue(categoryRepository.findById(category.getId()).isEmpty());
    }
}