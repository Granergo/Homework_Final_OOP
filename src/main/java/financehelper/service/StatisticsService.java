package financehelper.service;

import financehelper.exception.FinanceException;
import financehelper.model.Category;
import financehelper.model.CategoryStatistics;
import financehelper.model.FinancialOperation;
import financehelper.model.FinancialStatistics;
import financehelper.model.OperationType;
import financehelper.model.PeriodComparison;
import financehelper.model.Wallet;
import financehelper.repository.CategoryRepository;
import financehelper.repository.FinancialOperationRepository;
import financehelper.repository.WalletRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public class StatisticsService {

    private final FinancialOperationRepository operationRepository;
    private final CategoryRepository categoryRepository;
    private final WalletRepository walletRepository;

    public StatisticsService(
            FinancialOperationRepository operationRepository,
            CategoryRepository categoryRepository,
            WalletRepository walletRepository
    ) {
        if (operationRepository == null
                || categoryRepository == null
                || walletRepository == null) {
            throw new IllegalArgumentException(
                    "Репозитории статистики не должны быть пустыми."
            );
        }

        this.operationRepository = operationRepository;
        this.categoryRepository = categoryRepository;
        this.walletRepository = walletRepository;
    }

    // ==================== ОБЩАЯ СТАТИСТИКА ====================

    // Получение общей статистики за всё время.
    public FinancialStatistics getStatistics(long userId) {
        List<FinancialOperation> operations =
                getUserOperations(userId, null, null);

        return calculateStatistics(
                operations,
                null,
                null
        );
    }

    // Получение статистики за выбранный период.
    public FinancialStatistics getStatisticsForPeriod(
            long userId,
            LocalDate from,
            LocalDate to
    ) {
        validateDateRange(from, to);

        List<FinancialOperation> operations =
                getUserOperations(userId, from, to);

        return calculateStatistics(
                operations,
                from,
                to
        );
    }

    // ==================== СТАТИСТИКА ПО КАТЕГОРИЯМ ====================

    // Доходы или расходы по всем доступным категориям.
    public List<CategoryStatistics> getCategoryStatistics(
            long userId,
            OperationType type
    ) {
        return getCategoryStatistics(
                userId,
                type,
                null,
                null
        );
    }

    // Доходы или расходы по категориям за период.
    public List<CategoryStatistics> getCategoryStatistics(
            long userId,
            OperationType type,
            LocalDate from,
            LocalDate to
    ) {
        validateUserId(userId);
        validateOptionalDateRange(from, to);

        if (type == null) {
            throw new FinanceException(
                    "Необходимо указать тип операции."
            );
        }

        List<Category> categories =
                categoryRepository.findAvailableForUserAndType(
                        userId,
                        type
                );

        List<FinancialOperation> operations =
                getUserOperations(userId, from, to)
                        .stream()
                        .filter(operation ->
                                operation.getType() == type
                        )
                        .toList();

        return buildCategoryStatistics(
                categories,
                operations,
                false
        );
    }

    // ==================== ВЫБРАННЫЕ КАТЕГОРИИ ====================

    // Статистика по нескольким выбранным категориям.
    public List<CategoryStatistics> getCategoryStatisticsForCategories(
            long userId,
            List<Long> categoryIds
    ) {
        return getCategoryStatisticsForCategories(
                userId,
                categoryIds,
                null,
                null
        );
    }

    // Статистика по выбранным категориям за период.
    public List<CategoryStatistics> getCategoryStatisticsForCategories(
            long userId,
            List<Long> categoryIds,
            LocalDate from,
            LocalDate to
    ) {
        validateUserId(userId);
        validateOptionalDateRange(from, to);

        if (categoryIds == null || categoryIds.isEmpty()) {
            throw new FinanceException(
                    "Необходимо выбрать хотя бы одну категорию."
            );
        }

        List<Category> availableCategories =
                categoryRepository.findAvailableForUser(userId);

        Map<Long, Category> categoriesById =
                availableCategories.stream()
                        .collect(Collectors.toMap(
                                Category::getId,
                                category -> category
                        ));

        List<Category> selectedCategories = new ArrayList<>();
        Set<Long> selectedIds = new HashSet<>();

        for (Long categoryId : categoryIds) {

            if (categoryId == null || categoryId <= 0) {
                throw new FinanceException(
                        "Некорректный идентификатор категории."
                );
            }

            if (!selectedIds.add(categoryId)) {
                throw new FinanceException(
                        "Одна и та же категория выбрана несколько раз."
                );
            }

            Category category = categoriesById.get(categoryId);

            if (category == null) {
                throw new FinanceException(
                        "Категория не найдена или недоступна."
                );
            }

            selectedCategories.add(category);
        }

        List<FinancialOperation> operations =
                getUserOperations(userId, from, to)
                        .stream()
                        .filter(operation ->
                                selectedIds.contains(
                                        operation.getCategoryId()
                                )
                        )
                        .toList();

        // В режиме выбора категорий показываем и категории
        // без операций за рассматриваемый период.
        return buildCategoryStatistics(
                selectedCategories,
                operations,
                true
        );
    }

    // ==================== СРАВНЕНИЕ ПЕРИОДОВ ====================

    public PeriodComparison comparePeriods(
            long userId,
            LocalDate firstFrom,
            LocalDate firstTo,
            LocalDate secondFrom,
            LocalDate secondTo
    ) {
        validateUserId(userId);

        validateDateRange(firstFrom, firstTo);
        validateDateRange(secondFrom, secondTo);

        FinancialStatistics firstPeriod =
                getStatisticsForPeriod(
                        userId,
                        firstFrom,
                        firstTo
                );

        FinancialStatistics secondPeriod =
                getStatisticsForPeriod(
                        userId,
                        secondFrom,
                        secondTo
                );

        return new PeriodComparison(
                firstPeriod,
                secondPeriod,
                secondPeriod.totalIncome()
                        .subtract(firstPeriod.totalIncome()),
                secondPeriod.totalExpenses()
                        .subtract(firstPeriod.totalExpenses()),
                secondPeriod.balance()
                        .subtract(firstPeriod.balance())
        );
    }

    // ==================== РАСЧЁТ ОБЩИХ ПОКАЗАТЕЛЕЙ ====================

    private FinancialStatistics calculateStatistics(
            List<FinancialOperation> operations,
            LocalDate from,
            LocalDate to
    ) {
        BigDecimal totalIncome = sumByType(
                operations,
                OperationType.INCOME
        );

        BigDecimal totalExpenses = sumByType(
                operations,
                OperationType.EXPENSE
        );

        long incomeCount = countByType(
                operations,
                OperationType.INCOME
        );

        long expenseCount = countByType(
                operations,
                OperationType.EXPENSE
        );

        return new FinancialStatistics(
                from,
                to,
                totalIncome,
                totalExpenses,
                totalIncome.subtract(totalExpenses),
                incomeCount,
                expenseCount
        );
    }

    private BigDecimal sumByType(
            List<FinancialOperation> operations,
            OperationType type
    ) {
        return operations.stream()
                .filter(operation -> operation.getType() == type)
                .map(FinancialOperation::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private long countByType(
            List<FinancialOperation> operations,
            OperationType type
    ) {
        return operations.stream()
                .filter(operation -> operation.getType() == type)
                .count();
    }

    // ==================== РАСЧЁТ СТАТИСТИКИ КАТЕГОРИЙ ====================

    private List<CategoryStatistics> buildCategoryStatistics(
            List<Category> categories,
            List<FinancialOperation> operations,
            boolean includeEmptyCategories
    ) {
        BigDecimal totalIncome = sumByType(
                operations,
                OperationType.INCOME
        );

        BigDecimal totalExpenses = sumByType(
                operations,
                OperationType.EXPENSE
        );

        List<CategoryStatistics> result = new ArrayList<>();

        for (Category category : categories) {

            List<FinancialOperation> categoryOperations =
                    operations.stream()
                            .filter(operation ->
                                    operation.getCategoryId()
                                            == category.getId()
                            )
                            .filter(operation ->
                                    operation.getType() == category.getType()
                            )
                            .toList();

            if (categoryOperations.isEmpty()
                    && !includeEmptyCategories) {
                continue;
            }

            BigDecimal totalAmount = categoryOperations.stream()
                    .map(FinancialOperation::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal typeTotal =
                    category.getType() == OperationType.INCOME
                            ? totalIncome
                            : totalExpenses;

            BigDecimal percentage = calculatePercentage(
                    totalAmount,
                    typeTotal
            );

            result.add(
                    new CategoryStatistics(
                            category.getId(),
                            category.getName(),
                            category.getType(),
                            totalAmount,
                            categoryOperations.size(),
                            percentage
                    )
            );
        }

        result.sort(
                Comparator.comparing(
                                CategoryStatistics::totalAmount
                        ).reversed()
                        .thenComparing(
                                CategoryStatistics::categoryName,
                                String.CASE_INSENSITIVE_ORDER
                        )
        );

        return List.copyOf(result);
    }

    private BigDecimal calculatePercentage(
            BigDecimal amount,
            BigDecimal total
    ) {
        if (total.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO.setScale(1);
        }

        return amount
                .multiply(new BigDecimal("100"))
                .divide(
                        total,
                        1,
                        RoundingMode.HALF_UP
                );
    }

    // ==================== ПОЛУЧЕНИЕ ОПЕРАЦИЙ ПОЛЬЗОВАТЕЛЯ ====================

    private List<FinancialOperation> getUserOperations(
            long userId,
            LocalDate from,
            LocalDate to
    ) {
        validateUserId(userId);
        validateOptionalDateRange(from, to);

        Wallet wallet = walletRepository.findByOwnerUserId(userId)
                .orElseThrow(() -> new FinanceException(
                        "Кошелёк пользователя не найден."
                ));

        return operationRepository.findByWalletId(wallet.getId())
                .stream()
                .filter(operation -> {
                    if (from == null) {
                        return true;
                    }

                    LocalDate operationDate =
                            operation.getCreatedAt().toLocalDate();

                    return !operationDate.isBefore(from)
                            && !operationDate.isAfter(to);
                })
                .toList();
    }

    // ==================== ПРОВЕРКИ ====================

    private void validateUserId(long userId) {
        if (userId <= 0) {
            throw new FinanceException(
                    "Некорректный идентификатор пользователя."
            );
        }
    }

    private void validateDateRange(
            LocalDate from,
            LocalDate to
    ) {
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
    }

    private void validateOptionalDateRange(
            LocalDate from,
            LocalDate to
    ) {
        if (from == null && to == null) {
            return;
        }

        validateDateRange(from, to);
    }
}