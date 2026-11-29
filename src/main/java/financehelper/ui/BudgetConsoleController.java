package financehelper.ui;

import financehelper.exception.FinanceException;
import financehelper.model.Budget;
import financehelper.model.BudgetSummary;
import financehelper.model.Category;
import financehelper.model.OperationType;
import financehelper.service.BudgetService;
import financehelper.service.CategoryService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Scanner;

public class BudgetConsoleController {

    private final Scanner scanner;
    private final ConsoleMenu menu;
    private final CategoryService categoryService;
    private final BudgetService budgetService;

    private static final DateTimeFormatter PERIOD_FORMAT =
            DateTimeFormatter.ofPattern("MM.uuuu");

    public BudgetConsoleController(
            Scanner scanner,
            ConsoleMenu menu,
            CategoryService categoryService,
            BudgetService budgetService
    ) {
        if (scanner == null
                || menu == null
                || categoryService == null
                || budgetService == null) {
            throw new IllegalArgumentException(
                    "Параметры управления бюджетами не должны быть пустыми."
            );
        }

        this.scanner = scanner;
        this.menu = menu;
        this.categoryService = categoryService;
        this.budgetService = budgetService;
    }

    // ==================== ГЛАВНОЕ МЕНЮ БЮДЖЕТОВ ====================

    public void run(long userId) {

        while (true) {

            int choice = menu.showBudgetsMenu();

            try {
                switch (choice) {

                    case 1 -> handleShowBudgets(userId);

                    case 2 -> handleCreateBudget(userId);

                    case 3 -> handleUpdateBudget(userId);

                    case 4 -> handleDeleteBudget(userId);

                    case 0 -> {
                        return;
                    }
                }

            } catch (RuntimeException e) {
                menu.showError(e.getMessage());
            }
        }
    }

    // ==================== ПРОСМОТР БЮДЖЕТОВ ====================

    private void handleShowBudgets(long userId) {
        YearMonth period = readPeriod();

        if (period == null) {
            return;
        }

        List<BudgetSummary> summaries =
                budgetService.getBudgetSummaries(userId, period);

        showBudgetSummaries(summaries, period);
    }

    // ==================== СОЗДАНИЕ БЮДЖЕТА ====================

    private void handleCreateBudget(long userId) {

        menu.showInformation("Создание бюджета");

        YearMonth period = readPeriod();

        if (period == null) {
            return;
        }

        List<Category> categories =
                categoryService.getCategoriesForUser(
                        userId,
                        OperationType.EXPENSE
                );

        if (categories.isEmpty()) {
            menu.showInformation(
                    "Нет доступных категорий расходов."
            );
            return;
        }

        showExpenseCategories(categories);

        Long categoryId = readCategoryId(categories);

        if (categoryId == null) {
            return;
        }

        BigDecimal amount = readAmount();

        if (amount == null) {
            return;
        }

        Budget budget = budgetService.createBudget(
                userId,
                categoryId,
                amount,
                period
        );

        menu.showInformation(
                "Бюджет успешно создан.\n"
                        + "Номер бюджета: " + budget.getId() + "\n"
                        + "Месяц: " + formatPeriod(period) + "\n"
                        + "Лимит: " + formatAmount(budget.getAmount())
        );
    }

    // ==================== ИЗМЕНЕНИЕ БЮДЖЕТА ====================

    private void handleUpdateBudget(long userId) {

        menu.showInformation("Изменение бюджета");

        YearMonth period = readPeriod();

        if (period == null) {
            return;
        }

        List<BudgetSummary> summaries =
                budgetService.getBudgetSummaries(userId, period);

        if (summaries.isEmpty()) {
            menu.showInformation(
                    "На выбранный месяц бюджеты отсутствуют."
            );
            return;
        }

        showBudgetSummaries(summaries, period);

        Long budgetId = readBudgetId(summaries);

        if (budgetId == null) {
            return;
        }

        BigDecimal newAmount = readAmount();

        if (newAmount == null) {
            return;
        }

        Budget updatedBudget = budgetService.updateBudget(
                userId,
                budgetId,
                newAmount
        );

        menu.showInformation(
                "Бюджет успешно изменён.\n"
                        + "Новый лимит: "
                        + formatAmount(updatedBudget.getAmount())
        );
    }

    // ==================== УДАЛЕНИЕ БЮДЖЕТА ====================

    private void handleDeleteBudget(long userId) {

        menu.showInformation("Удаление бюджета");

        YearMonth period = readPeriod();

        if (period == null) {
            return;
        }

        List<BudgetSummary> summaries =
                budgetService.getBudgetSummaries(userId, period);

        if (summaries.isEmpty()) {
            menu.showInformation(
                    "На выбранный месяц бюджеты отсутствуют."
            );
            return;
        }

        showBudgetSummaries(summaries, period);

        Long budgetId = readBudgetId(summaries);

        if (budgetId == null) {
            return;
        }

        boolean confirmed = readConfirmation(
                "Вы действительно хотите удалить бюджет? (да/нет): "
        );

        if (!confirmed) {
            menu.showInformation("Удаление бюджета отменено.");
            return;
        }

        budgetService.deleteBudget(userId, budgetId);

        menu.showInformation("Бюджет успешно удалён.");
    }

    // ==================== ОТОБРАЖЕНИЕ БЮДЖЕТОВ ====================

    private void showBudgetSummaries(
            List<BudgetSummary> summaries,
            YearMonth period
    ) {
        printHeader("БЮДЖЕТЫ ЗА " + formatPeriod(period));

        if (summaries.isEmpty()) {
            System.out.println(
                    "На выбранный месяц бюджеты не установлены."
            );
            System.out.println();
            return;
        }

        for (BudgetSummary summary : summaries) {

            Budget budget = summary.budget();

            System.out.println("----------------------------------------");
            System.out.println("Бюджет №" + budget.getId());
            System.out.println("Категория: " + summary.categoryName());

            System.out.println(
                    "Лимит: " + formatAmount(budget.getAmount())
            );

            System.out.println(
                    "Потрачено: " + formatAmount(summary.spent())
            );

            System.out.println(
                    "Использовано: "
                            + summary.usagePercentage().toPlainString()
                            + "%"
            );

            System.out.println(
                    "Остаток: " + formatAmount(summary.remaining())
            );

            if (summary.isExceeded()) {

                BigDecimal exceededAmount = summary.spent()
                        .subtract(budget.getAmount());

                System.out.println(
                        "СТАТУС: ПРЕВЫШЕНИЕ ЛИМИТА НА "
                                + formatAmount(exceededAmount)
                );

            } else if (summary.isLimitReached()) {

                System.out.println(
                        "СТАТУС: ЛИМИТ ПОЛНОСТЬЮ ИСЧЕРПАН."
                );

            } else if (summary.isWarning()) {

                System.out.println(
                        "СТАТУС: ВНИМАНИЕ! Использовано не менее 80% бюджета."
                );

            } else {

                System.out.println(
                        "СТАТУС: В пределах установленного бюджета."
                );
            }
        }

        System.out.println("----------------------------------------");
        System.out.println();
    }

    // ==================== ВЫВОД КАТЕГОРИЙ ====================

    private void showExpenseCategories(List<Category> categories) {
        printHeader("ВЫБОР КАТЕГОРИИ РАСХОДОВ");

        for (Category category : categories) {
            System.out.printf(
                    "%d. %s%n",
                    category.getId(),
                    category.getName()
            );
        }

        System.out.println();
    }

    // ==================== ВВОД КАТЕГОРИИ ====================

    private Long readCategoryId(List<Category> categories) {

        while (true) {
            System.out.print(
                    "Введите номер категории (0 - отмена): "
            );

            if (!scanner.hasNextLine()) {
                return null;
            }

            String input = scanner.nextLine().trim();

            try {
                long categoryId = Long.parseLong(input);

                if (categoryId == 0) {
                    return null;
                }

                boolean exists = categories.stream()
                        .anyMatch(category ->
                                category.getId() == categoryId
                        );

                if (exists) {
                    return categoryId;
                }

                System.out.println(
                        "Ошибка: выберите категорию из списка."
                );

            } catch (NumberFormatException e) {
                System.out.println(
                        "Ошибка: необходимо ввести целое число."
                );
            }
        }
    }

    // ==================== ВВОД БЮДЖЕТА ====================

    private Long readBudgetId(List<BudgetSummary> summaries) {

        while (true) {
            System.out.print(
                    "Введите номер бюджета (0 - отмена): "
            );

            if (!scanner.hasNextLine()) {
                return null;
            }

            String input = scanner.nextLine().trim();

            try {
                long budgetId = Long.parseLong(input);

                if (budgetId == 0) {
                    return null;
                }

                boolean exists = summaries.stream()
                        .anyMatch(summary ->
                                summary.budget().getId() == budgetId
                        );

                if (exists) {
                    return budgetId;
                }

                System.out.println(
                        "Ошибка: выберите бюджет из списка."
                );

            } catch (NumberFormatException e) {
                System.out.println(
                        "Ошибка: необходимо ввести целое число."
                );
            }
        }
    }

    // ==================== ВВОД ДЕНЕЖНОЙ СУММЫ ====================

    private BigDecimal readAmount() {

        while (true) {
            System.out.print(
                    "Введите сумму бюджета (0 - отмена): "
            );

            if (!scanner.hasNextLine()) {
                return null;
            }

            String input = scanner.nextLine()
                    .trim()
                    .replace(',', '.');

            if (input.equals("0")) {
                return null;
            }

            try {
                BigDecimal amount = new BigDecimal(input);

                if (amount.compareTo(BigDecimal.ZERO) <= 0) {
                    System.out.println(
                            "Ошибка: бюджет должен быть больше нуля."
                    );
                    continue;
                }

                if (amount.stripTrailingZeros().scale() > 2) {
                    System.out.println(
                            "Ошибка: допускается не более двух знаков после запятой."
                    );
                    continue;
                }

                return amount;

            } catch (NumberFormatException e) {
                System.out.println(
                        "Ошибка: введите корректную денежную сумму."
                );
            }
        }
    }

    // ==================== ВВОД ПЕРИОДА ====================

    private YearMonth readPeriod() {

        while (true) {
            System.out.print(
                    "Введите месяц бюджета в формате ММ.ГГГГ (0 - отмена): "
            );

            if (!scanner.hasNextLine()) {
                return null;
            }

            String input = scanner.nextLine().trim();

            if (input.equals("0")) {
                return null;
            }

            try {
                return YearMonth.parse(input, PERIOD_FORMAT);

            } catch (DateTimeParseException e) {
                System.out.println(
                        "Ошибка: укажите месяц в формате ММ.ГГГГ, например 11.2026."
                );
            }
        }
    }

    // ==================== ПОДТВЕРЖДЕНИЕ ====================

    private boolean readConfirmation(String message) {

        while (true) {
            System.out.print(message);

            if (!scanner.hasNextLine()) {
                return false;
            }

            String input = scanner.nextLine()
                    .trim()
                    .toLowerCase();

            if (input.equals("д")
                    || input.equals("да")
                    || input.equals("y")
                    || input.equals("yes")) {
                return true;
            }

            if (input.equals("н")
                    || input.equals("нет")
                    || input.equals("n")
                    || input.equals("no")) {
                return false;
            }

            System.out.println(
                    "Введите «да» или «нет»."
            );
        }
    }

    // ==================== ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ====================

    private String formatAmount(BigDecimal amount) {
        return amount
                .setScale(2, RoundingMode.HALF_UP)
                .toPlainString() + " ₽";
    }

    private String formatPeriod(YearMonth period) {
        return period.format(PERIOD_FORMAT);
    }

    private void printHeader(String title) {
        System.out.println();
        System.out.println("========================================");
        System.out.println("          " + title);
        System.out.println("========================================");
        System.out.println();
    }
}