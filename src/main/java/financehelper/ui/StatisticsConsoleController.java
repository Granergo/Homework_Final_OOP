package financehelper.ui;

import financehelper.model.Category;
import financehelper.model.CategoryStatistics;
import financehelper.model.FinancialStatistics;
import financehelper.model.OperationType;
import financehelper.model.PeriodComparison;
import financehelper.service.CategoryService;
import financehelper.service.StatisticsService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Scanner;
import java.util.Set;

public class StatisticsConsoleController {

    private final Scanner scanner;
    private final ConsoleMenu menu;
    private final CategoryService categoryService;
    private final StatisticsService statisticsService;

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd.MM.yyyy");

    public StatisticsConsoleController(
            Scanner scanner,
            ConsoleMenu menu,
            CategoryService categoryService,
            StatisticsService statisticsService
    ) {
        if (scanner == null
                || menu == null
                || categoryService == null
                || statisticsService == null) {
            throw new IllegalArgumentException(
                    "Параметры статистики не должны быть пустыми."
            );
        }

        this.scanner = scanner;
        this.menu = menu;
        this.categoryService = categoryService;
        this.statisticsService = statisticsService;
    }

    // ==================== ГЛАВНОЕ МЕНЮ ====================

    public void run(long userId) {

        while (true) {

            int choice = menu.showStatisticsMenu();

            try {
                switch (choice) {

                    // Общая статистика за всё время.
                    case 1 -> handleOverallStatistics(userId);

                    // Доходы по категориям.
                    case 2 -> handleCategoryStatistics(
                            userId,
                            OperationType.INCOME
                    );

                    // Расходы по категориям.
                    case 3 -> handleCategoryStatistics(
                            userId,
                            OperationType.EXPENSE
                    );

                    // Статистика по выбранным категориям.
                    case 4 -> handleSelectedCategories(userId);

                    // Статистика за выбранный период.
                    case 5 -> handlePeriodStatistics(userId);

                    // Сравнение двух периодов.
                    case 6 -> handlePeriodComparison(userId);

                    case 0 -> {
                        return;
                    }
                }

            } catch (RuntimeException e) {
                menu.showError(e.getMessage());
            }
        }
    }

    // ==================== ОБЩАЯ СТАТИСТИКА ====================

    private void handleOverallStatistics(long userId) {

        FinancialStatistics statistics =
                statisticsService.getStatistics(userId);

        showSummary(
                statistics,
                "ОБЩАЯ СТАТИСТИКА"
        );
    }

    // ==================== СТАТИСТИКА ПО ТИПУ КАТЕГОРИЙ ====================

    private void handleCategoryStatistics(
            long userId,
            OperationType type
    ) {
        List<CategoryStatistics> statistics =
                statisticsService.getCategoryStatistics(
                        userId,
                        type
                );

        String title = type == OperationType.INCOME
                ? "ДОХОДЫ ПО КАТЕГОРИЯМ"
                : "РАСХОДЫ ПО КАТЕГОРИЯМ";

        showCategoryStatistics(statistics, title);
    }

    // ==================== ВЫБРАННЫЕ КАТЕГОРИИ ====================

    private void handleSelectedCategories(long userId) {

        List<Category> categories =
                categoryService.getCategoriesForUser(userId);

        if (categories.isEmpty()) {
            menu.showInformation(
                    "Нет доступных категорий."
            );
            return;
        }

        menu.showAllCategoriesForSelection(categories);

        List<Long> selectedIds = readCategoryIds(categories);

        if (selectedIds == null) {
            return;
        }

        List<CategoryStatistics> statistics =
                statisticsService.getCategoryStatisticsForCategories(
                        userId,
                        selectedIds
                );

        showCategoryStatistics(
                statistics,
                "СТАТИСТИКА ВЫБРАННЫХ КАТЕГОРИЙ"
        );
    }

    // ==================== СТАТИСТИКА ЗА ПЕРИОД ====================

    private void handlePeriodStatistics(long userId) {

        DateRange period = readDateRange(
                "Введите даты периода для формирования статистики."
        );

        if (period == null) {
            return;
        }

        FinancialStatistics summary =
                statisticsService.getStatisticsForPeriod(
                        userId,
                        period.from(),
                        period.to()
                );

        showSummary(
                summary,
                "ОБЩАЯ СТАТИСТИКА ЗА ПЕРИОД"
        );

        List<CategoryStatistics> incomeStatistics =
                statisticsService.getCategoryStatistics(
                        userId,
                        OperationType.INCOME,
                        period.from(),
                        period.to()
                );

        showCategoryStatistics(
                incomeStatistics,
                "ДОХОДЫ ПО КАТЕГОРИЯМ ЗА ПЕРИОД"
        );

        List<CategoryStatistics> expenseStatistics =
                statisticsService.getCategoryStatistics(
                        userId,
                        OperationType.EXPENSE,
                        period.from(),
                        period.to()
                );

        showCategoryStatistics(
                expenseStatistics,
                "РАСХОДЫ ПО КАТЕГОРИЯМ ЗА ПЕРИОД"
        );
    }

    // ==================== СРАВНЕНИЕ ПЕРИОДОВ ====================

    private void handlePeriodComparison(long userId) {

        DateRange firstPeriod = readDateRange(
                "Укажите первый период для сравнения."
        );

        if (firstPeriod == null) {
            return;
        }

        DateRange secondPeriod = readDateRange(
                "Укажите второй период для сравнения."
        );

        if (secondPeriod == null) {
            return;
        }

        PeriodComparison comparison =
                statisticsService.comparePeriods(
                        userId,
                        firstPeriod.from(),
                        firstPeriod.to(),
                        secondPeriod.from(),
                        secondPeriod.to()
                );

        showPeriodComparison(comparison);
    }

    // ==================== ОТОБРАЖЕНИЕ СВОДКИ ====================

    private void showSummary(
            FinancialStatistics statistics,
            String title
    ) {
        printHeader(title);

        if (statistics.fromDate() == null) {
            System.out.println("Период: всё время");
        } else {
            System.out.println(
                    "Период: "
                            + formatDate(statistics.fromDate())
                            + " - "
                            + formatDate(statistics.toDate())
            );
        }

        System.out.println("----------------------------------------");

        System.out.println(
                "Общий доход: "
                        + formatAmount(statistics.totalIncome())
        );

        System.out.println(
                "Общие расходы: "
                        + formatAmount(statistics.totalExpenses())
        );

        System.out.println("----------------------------------------");

        System.out.println(
                "Баланс: "
                        + formatAmount(statistics.balance())
        );

        System.out.println();

        System.out.println(
                "Количество операций: "
                        + statistics.operationCount()
        );

        System.out.println(
                "Операций дохода: "
                        + statistics.incomeOperationCount()
        );

        System.out.println(
                "Операций расхода: "
                        + statistics.expenseOperationCount()
        );

        System.out.println();
    }

    // ==================== ОТОБРАЖЕНИЕ КАТЕГОРИЙ ====================

    private void showCategoryStatistics(
            List<CategoryStatistics> statistics,
            String title
    ) {
        printHeader(title);

        if (statistics.isEmpty()) {
            System.out.println(
                    "За рассматриваемый период операций не найдено."
            );
            System.out.println();
            return;
        }

        for (CategoryStatistics category : statistics) {

            String type = category.type() == OperationType.INCOME
                    ? "Доход"
                    : "Расход";

            System.out.println("----------------------------------------");

            System.out.println(
                    "Категория: " + category.categoryName()
            );

            System.out.println(
                    "Тип: " + type
            );

            System.out.println(
                    "Сумма: " + formatAmount(category.totalAmount())
            );

            System.out.println(
                    "Количество операций: " + category.operationCount()
            );

            System.out.println(
                    "Доля: "
                            + formatPercentage(category.percentage())
                            + "%"
            );
        }

        System.out.println("----------------------------------------");
        System.out.println();
    }

    // ==================== ОТОБРАЖЕНИЕ СРАВНЕНИЯ ====================

    private void showPeriodComparison(
            PeriodComparison comparison
    ) {
        printHeader("СРАВНЕНИЕ ПЕРИОДОВ");

        System.out.println("ПЕРВЫЙ ПЕРИОД");

        showPeriodValues(comparison.firstPeriod());

        System.out.println("ВТОРОЙ ПЕРИОД");

        showPeriodValues(comparison.secondPeriod());

        System.out.println("----------------------------------------");
        System.out.println("ИЗМЕНЕНИЕ ВО ВТОРОМ ПЕРИОДЕ");
        System.out.println();

        showDifference(
                "Доходы",
                comparison.incomeDifference()
        );

        showDifference(
                "Расходы",
                comparison.expenseDifference()
        );

        showDifference(
                "Баланс",
                comparison.balanceDifference()
        );

        System.out.println();
    }

    private void showPeriodValues(
            FinancialStatistics statistics
    ) {
        System.out.println(
                formatDate(statistics.fromDate())
                        + " - "
                        + formatDate(statistics.toDate())
        );

        System.out.println(
                "Доходы: " + formatAmount(statistics.totalIncome())
        );

        System.out.println(
                "Расходы: " + formatAmount(statistics.totalExpenses())
        );

        System.out.println(
                "Баланс: " + formatAmount(statistics.balance())
        );

        System.out.println(
                "Количество операций: " + statistics.operationCount()
        );

        System.out.println();
    }

    private void showDifference(
            String label,
            BigDecimal difference
    ) {
        String sign = difference.compareTo(BigDecimal.ZERO) > 0
                ? "+"
                : "";

        System.out.println(
                label + ": "
                        + sign
                        + formatAmount(difference)
        );
    }

    // ==================== ВВОД ПЕРИОДА ====================

    private DateRange readDateRange(String message) {

        menu.showInformation(
                message
                        + "\nФормат даты: ДД.ММ.ГГГГ."
                        + "\nДля отмены введите 0."
        );

        LocalDate from = menu.readDate("Начальная дата: ");

        if (from == null) {
            return null;
        }

        LocalDate to = menu.readDate("Конечная дата: ");

        if (to == null) {
            return null;
        }

        return new DateRange(from, to);
    }

    // ==================== ВЫБОР НЕСКОЛЬКИХ КАТЕГОРИЙ ====================

    private List<Long> readCategoryIds(
            List<Category> categories
    ) {
        Set<Long> availableIds = new LinkedHashSet<>();

        for (Category category : categories) {
            availableIds.add(category.getId());
        }

        while (true) {

            System.out.println(
                    "Введите номера категорий через запятую."
            );

            System.out.println(
                    "Например: 1, 2, 5. Для отмены введите 0."
            );

            System.out.print("Категории: ");

            if (!scanner.hasNextLine()) {
                return null;
            }

            String input = scanner.nextLine().trim();

            if (input.equals("0")) {
                return null;
            }

            if (input.isBlank()) {
                System.out.println(
                        "Ошибка: необходимо выбрать хотя бы одну категорию."
                );
                continue;
            }

            String[] tokens = input.split("[,;\\s]+");

            Set<Long> selectedIds = new LinkedHashSet<>();
            boolean valid = true;

            for (String token : tokens) {

                try {
                    long categoryId = Long.parseLong(token);

                    if (!availableIds.contains(categoryId)) {
                        valid = false;
                        break;
                    }

                    selectedIds.add(categoryId);

                } catch (NumberFormatException e) {
                    valid = false;
                    break;
                }
            }

            if (valid && !selectedIds.isEmpty()) {
                return new ArrayList<>(selectedIds);
            }

            System.out.println(
                    "Ошибка: выберите только категории из списка."
            );
        }
    }

    // ==================== ФОРМАТИРОВАНИЕ ====================

    private String formatAmount(BigDecimal amount) {
        return amount
                .setScale(2, RoundingMode.HALF_UP)
                .toPlainString() + " ₽";
    }

    private String formatPercentage(BigDecimal percentage) {
        return percentage
                .setScale(1, RoundingMode.HALF_UP)
                .toPlainString();
    }

    private String formatDate(LocalDate date) {
        return date.format(DATE_FORMAT);
    }

    private void printHeader(String title) {
        System.out.println();
        System.out.println("========================================");
        System.out.println("          " + title);
        System.out.println("========================================");
        System.out.println();
    }

    // ==================== ВНУТРЕННЯЯ МОДЕЛЬ ПЕРИОДА ====================

    private record DateRange(
            LocalDate from,
            LocalDate to
    ) {
    }
}