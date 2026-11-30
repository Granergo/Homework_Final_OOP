package financehelper.service;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import financehelper.exception.FinanceException;
import financehelper.model.Budget;
import financehelper.model.Category;
import financehelper.model.FinancialOperation;
import financehelper.model.OperationType;
import financehelper.model.Wallet;
import financehelper.repository.BudgetRepository;
import financehelper.repository.CategoryRepository;
import financehelper.repository.FinancialOperationRepository;
import financehelper.repository.WalletRepository;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class DataImportService {

    private static final String EXPECTED_FORMAT = "FinanceHelperBackup";
    private static final int SUPPORTED_VERSION = 1;

    private static final long MAX_FILE_SIZE =
            20L * 1024L * 1024L;

    private static final int MAX_RECORDS = 100_000;

    private final CategoryService categoryService;
    private final FinanceService financeService;
    private final BudgetService budgetService;

    private final CategoryRepository categoryRepository;
    private final FinancialOperationRepository operationRepository;
    private final WalletRepository walletRepository;
    private final BudgetRepository budgetRepository;

    private final Gson gson = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    public DataImportService(
            CategoryService categoryService,
            FinanceService financeService,
            BudgetService budgetService,
            CategoryRepository categoryRepository,
            FinancialOperationRepository operationRepository,
            WalletRepository walletRepository,
            BudgetRepository budgetRepository
    ) {
        if (categoryService == null
                || financeService == null
                || budgetService == null
                || categoryRepository == null
                || operationRepository == null
                || walletRepository == null
                || budgetRepository == null) {
            throw new IllegalArgumentException(
                    "Параметры сервиса импорта не должны быть пустыми."
            );
        }

        this.categoryService = categoryService;
        this.financeService = financeService;
        this.budgetService = budgetService;

        this.categoryRepository = categoryRepository;
        this.operationRepository = operationRepository;
        this.walletRepository = walletRepository;
        this.budgetRepository = budgetRepository;
    }

    // ==================== ПРЕДВАРИТЕЛЬНАЯ ПРОВЕРКА ====================

    public PreparedImport prepareImport(
            long userId,
            Path sourceFile
    ) throws IOException {

        validateUserId(userId);

        Path normalizedPath = validateSourcePath(sourceFile);

        byte[] fileBytes = readFileBytes(normalizedPath);

        String rawDigest = sha256(fileBytes);

        BackupData backup = parseBackup(fileBytes);

        validateBackupHeader(backup);

        Wallet wallet = findUserWallet(userId);

        ImportPlan plan = buildPlan(
                userId,
                wallet,
                backup
        );

        String fingerprint = calculateFingerprint(backup);

        ImportPreview preview = new ImportPreview(
                backup.exportedAt,
                plan.categories.stream()
                        .filter(category ->
                                category.targetCategoryId == null
                        )
                        .count(),
                plan.categories.stream()
                        .filter(category ->
                                category.targetCategoryId != null
                        )
                        .count(),
                plan.operations.stream()
                        .filter(operation ->
                                !operation.alreadyPresent
                        )
                        .count(),
                plan.operations.stream()
                        .filter(operation ->
                                operation.alreadyPresent
                        )
                        .count(),
                plan.budgets.stream()
                        .filter(budget ->
                                !budget.alreadyPresent
                        )
                        .count(),
                plan.budgets.stream()
                        .filter(budget ->
                                budget.alreadyPresent
                        )
                        .count()
        );

        return new PreparedImport(
                userId,
                wallet.getId(),
                normalizedPath,
                rawDigest,
                fingerprint,
                plan,
                preview
        );
    }

    // ==================== ВЫПОЛНЕНИЕ ИМПОРТА ====================

    public synchronized ImportResult importPrepared(
            PreparedImport preparedImport
    ) throws IOException {

        if (preparedImport == null) {
            throw new IllegalArgumentException(
                    "Подготовленный импорт не указан."
            );
        }

        // Повторно читаем и проверяем файл.
        // Это предотвращает изменение данных после предпросмотра.
        PreparedImport currentImport = prepareImport(
                preparedImport.userId,
                preparedImport.sourceFile
        );

        if (!currentImport.rawDigest.equals(
                preparedImport.rawDigest
        )) {
            throw new FinanceException(
                    "Файл изменился после предварительного просмотра. "
                            + "Повторите проверку импорта."
            );
        }

        if (!currentImport.fingerprint.equals(
                preparedImport.fingerprint
        )) {
            throw new FinanceException(
                    "Содержимое резервной копии изменилось. "
                            + "Повторите проверку импорта."
            );
        }

        Wallet wallet = findUserWallet(
                currentImport.userId
        );

        if (wallet.getId() != currentImport.walletId) {
            throw new FinanceException(
                    "Кошелёк пользователя изменился после подготовки импорта."
            );
        }

        List<Category> addedCategories = new ArrayList<>();
        List<FinancialOperation> addedOperations = new ArrayList<>();
        List<Budget> addedBudgets = new ArrayList<>();

        try {
            Map<Long, Long> categoryIdMapping =
                    createCategoryMapping(
                            currentImport.userId,
                            currentImport.plan.categories,
                            addedCategories
                    );

            // Импортируем операции.
            for (PlannedOperation plannedOperation
                    : currentImport.plan.operations) {

                if (plannedOperation.alreadyPresent) {
                    continue;
                }

                Long targetCategoryId = categoryIdMapping.get(
                        plannedOperation.sourceCategoryId
                );

                if (targetCategoryId == null) {
                    throw new FinanceException(
                            "Не удалось сопоставить категорию операции."
                    );
                }

                FinancialOperation operation =
                        financeService.importOperation(
                                wallet.getId(),
                                plannedOperation.amount,
                                targetCategoryId,
                                plannedOperation.type,
                                plannedOperation.createdAt
                        );

                addedOperations.add(operation);
            }

            // Импортируем бюджеты.
            for (PlannedBudget plannedBudget
                    : currentImport.plan.budgets) {

                if (plannedBudget.alreadyPresent) {
                    continue;
                }

                Long targetCategoryId = categoryIdMapping.get(
                        plannedBudget.sourceCategoryId
                );

                if (targetCategoryId == null) {
                    throw new FinanceException(
                            "Не удалось сопоставить категорию бюджета."
                    );
                }

                Budget budget = budgetService.createBudget(
                        currentImport.userId,
                        targetCategoryId,
                        plannedBudget.amount,
                        plannedBudget.period
                );

                addedBudgets.add(budget);
            }

            return new ImportResult(
                    addedCategories.size(),
                    addedOperations.size(),
                    currentImport.preview.operationsAlreadyPresent(),
                    addedBudgets.size(),
                    currentImport.preview.budgetsAlreadyPresent()
            );

        } catch (RuntimeException e) {

            // При любой ошибке удаляем записи,
            // которые были созданы в ходе текущего импорта.
            rollback(
                    e,
                    addedBudgets,
                    addedOperations,
                    addedCategories
            );

            throw e;
        }
    }

    // ==================== ПОСТРОЕНИЕ ПЛАНА ИМПОРТА ====================

    private ImportPlan buildPlan(
            long userId,
            Wallet wallet,
            BackupData backup
    ) {

        validateRecordLimits(backup);

        List<Category> availableCategories =
                categoryRepository.findAvailableForUser(userId);

        Map<CategoryKey, Category> availableCategoriesByKey =
                new HashMap<>();

        for (Category category : availableCategories) {
            CategoryKey key = new CategoryKey(
                    normalizeName(category.getName()),
                    category.getType()
            );

            availableCategoriesByKey.put(key, category);
        }

        // -------------------- КАТЕГОРИИ --------------------

        Map<Long, PlannedCategory> plannedCategoriesBySourceId =
                new HashMap<>();

        Set<CategoryKey> sourceCategoryKeys = new HashSet<>();

        for (CategoryData record : backup.categories) {

            if (record == null) {
                throw new FinanceException(
                        "В резервной копии обнаружена пустая категория."
                );
            }

            validatePositiveId(
                    record.sourceCategoryId,
                    "категории"
            );

            if (record.name == null
                    || record.name.isBlank()
                    || record.name.trim().length() > 50) {
                throw new FinanceException(
                        "В резервной копии обнаружено некорректное "
                                + "название категории."
                );
            }

            OperationType type = parseType(
                    record.type,
                    "категории"
            );

            CategoryKey key = new CategoryKey(
                    normalizeName(record.name),
                    type
            );

            if (!sourceCategoryKeys.add(key)) {
                throw new FinanceException(
                        "В резервной копии присутствуют категории "
                                + "с одинаковым названием и типом: "
                                + record.name
                );
            }

            if (plannedCategoriesBySourceId.containsKey(
                    record.sourceCategoryId
            )) {
                throw new FinanceException(
                        "В резервной копии повторяется ID категории: "
                                + record.sourceCategoryId
                );
            }

            Category existingCategory =
                    availableCategoriesByKey.get(key);

            Long targetCategoryId = existingCategory == null
                    ? null
                    : existingCategory.getId();

            PlannedCategory plannedCategory =
                    new PlannedCategory(
                            record.sourceCategoryId,
                            record.name.trim(),
                            type,
                            targetCategoryId
                    );

            plannedCategoriesBySourceId.put(
                    record.sourceCategoryId,
                    plannedCategory
            );
        }

        // -------------------- ОПЕРАЦИИ --------------------

        Map<OperationSignature, Integer> existingOperationCounts =
                buildExistingOperationCounts(
                        wallet.getId()
                );

        Set<Long> operationSourceIds = new HashSet<>();

        List<PlannedOperation> plannedOperations =
                new ArrayList<>();

        for (OperationData record : backup.operations) {

            if (record == null) {
                throw new FinanceException(
                        "В резервной копии обнаружена пустая операция."
                );
            }

            validatePositiveId(
                    record.sourceOperationId,
                    "операции"
            );

            if (!operationSourceIds.add(
                    record.sourceOperationId
            )) {
                throw new FinanceException(
                        "В резервной копии повторяется ID операции: "
                                + record.sourceOperationId
                );
            }

            LocalDateTime createdAt = parseDateTime(
                    record.createdAt
            );

            BigDecimal amount = parseAmount(
                    record.amount,
                    "операции"
            );

            OperationType type = parseType(
                    record.type,
                    "операции"
            );

            PlannedCategory category =
                    plannedCategoriesBySourceId.get(
                            record.sourceCategoryId
                    );

            if (category == null) {
                throw new FinanceException(
                        "Операция с ID "
                                + record.sourceOperationId
                                + " ссылается на отсутствующую категорию."
                );
            }

            if (category.type != type) {
                throw new FinanceException(
                        "Тип операции не соответствует типу категории. "
                                + "Операция №"
                                + record.sourceOperationId
                );
            }

            boolean alreadyPresent = false;

            if (category.targetCategoryId != null) {

                OperationSignature signature =
                        createSignature(
                                createdAt,
                                amount,
                                type,
                                category.targetCategoryId
                        );

                int existingCount = existingOperationCounts
                        .getOrDefault(signature, 0);

                if (existingCount > 0) {
                    alreadyPresent = true;

                    existingOperationCounts.put(
                            signature,
                            existingCount - 1
                    );
                }
            }

            plannedOperations.add(
                    new PlannedOperation(
                            record.sourceOperationId,
                            record.sourceCategoryId,
                            createdAt,
                            amount,
                            type,
                            alreadyPresent
                    )
            );
        }

        // -------------------- БЮДЖЕТЫ --------------------

        Set<Long> budgetSourceIds = new HashSet<>();
        Set<BudgetKey> sourceBudgetKeys = new HashSet<>();

        List<PlannedBudget> plannedBudgets =
                new ArrayList<>();

        for (BudgetData record : backup.budgets) {

            if (record == null) {
                throw new FinanceException(
                        "В резервной копии обнаружен пустой бюджет."
                );
            }

            validatePositiveId(
                    record.sourceBudgetId,
                    "бюджета"
            );

            if (!budgetSourceIds.add(record.sourceBudgetId)) {
                throw new FinanceException(
                        "В резервной копии повторяется ID бюджета: "
                                + record.sourceBudgetId
                );
            }

            BigDecimal amount = parseAmount(
                    record.amount,
                    "бюджета"
            );

            YearMonth period = parsePeriod(record.period);

            PlannedCategory category =
                    plannedCategoriesBySourceId.get(
                            record.sourceCategoryId
                    );

            if (category == null) {
                throw new FinanceException(
                        "Бюджет с ID "
                                + record.sourceBudgetId
                                + " ссылается на отсутствующую категорию."
                );
            }

            if (category.type != OperationType.EXPENSE) {
                throw new FinanceException(
                        "Бюджет может быть связан только с категорией расходов."
                );
            }

            BudgetKey key = new BudgetKey(
                    record.sourceCategoryId,
                    period
            );

            if (!sourceBudgetKeys.add(key)) {
                throw new FinanceException(
                        "В резервной копии несколько бюджетов "
                                + "для одной категории и одного месяца."
                );
            }

            boolean alreadyPresent = false;

            if (category.targetCategoryId != null) {

                var existingBudget =
                        budgetRepository
                                .findByOwnerUserIdAndCategoryIdAndPeriod(
                                        userId,
                                        category.targetCategoryId,
                                        period
                                );

                if (existingBudget.isPresent()) {

                    if (existingBudget.get()
                            .getAmount()
                            .compareTo(amount) != 0) {
                        throw new FinanceException(
                                "Конфликт бюджета для категории "
                                        + category.name
                                        + " за "
                                        + period
                                        + ". В текущем аккаунте уже "
                                        + "установлен другой лимит."
                        );
                    }

                    alreadyPresent = true;
                }
            }

            plannedBudgets.add(
                    new PlannedBudget(
                            record.sourceBudgetId,
                            record.sourceCategoryId,
                            amount,
                            period,
                            alreadyPresent
                    )
            );
        }

        return new ImportPlan(
                List.copyOf(plannedCategoriesBySourceId.values()),
                List.copyOf(plannedOperations),
                List.copyOf(plannedBudgets)
        );
    }

    // ==================== СОПОСТАВЛЕНИЕ КАТЕГОРИЙ ====================

    private Map<Long, Long> createCategoryMapping(
            long userId,
            List<PlannedCategory> plannedCategories,
            List<Category> addedCategories
    ) {
        Map<Long, Long> mapping = new HashMap<>();

        for (PlannedCategory plannedCategory : plannedCategories) {

            if (plannedCategory.targetCategoryId != null) {

                mapping.put(
                        plannedCategory.sourceCategoryId,
                        plannedCategory.targetCategoryId
                );

                continue;
            }

            Category createdCategory =
                    categoryService.createCategory(
                            userId,
                            plannedCategory.name,
                            plannedCategory.type
                    );

            addedCategories.add(createdCategory);

            mapping.put(
                    plannedCategory.sourceCategoryId,
                    createdCategory.getId()
            );
        }

        return mapping;
    }

    // ==================== ПОИСК СУЩЕСТВУЮЩИХ ОПЕРАЦИЙ ====================

    private Map<OperationSignature, Integer>
    buildExistingOperationCounts(long walletId) {

        Map<OperationSignature, Integer> counts =
                new HashMap<>();

        for (FinancialOperation operation
                : operationRepository.findByWalletId(walletId)) {

            OperationSignature signature =
                    createSignature(
                            operation.getCreatedAt(),
                            operation.getAmount(),
                            operation.getType(),
                            operation.getCategoryId()
                    );

            counts.merge(signature, 1, Integer::sum);
        }

        return counts;
    }

    private OperationSignature createSignature(
            LocalDateTime createdAt,
            BigDecimal amount,
            OperationType type,
            long categoryId
    ) {
        return new OperationSignature(
                createdAt,
                normalizeAmount(amount),
                type,
                categoryId
        );
    }

    // ==================== ОТКАТ ИЗМЕНЕНИЙ ====================

    private void rollback(
            Throwable originalError,
            List<Budget> addedBudgets,
            List<FinancialOperation> addedOperations,
            List<Category> addedCategories
    ) {
        // Сначала удаляем бюджеты.
        for (int i = addedBudgets.size() - 1; i >= 0; i--) {
            Budget budget = addedBudgets.get(i);

            try {
                if (!budgetRepository.deleteById(budget.getId())) {
                    throw new IllegalStateException(
                            "Не удалось откатить бюджет №" + budget.getId()
                    );
                }

            } catch (RuntimeException rollbackError) {
                originalError.addSuppressed(rollbackError);
            }
        }

        // Затем финансовые операции.
        for (int i = addedOperations.size() - 1; i >= 0; i--) {
            FinancialOperation operation = addedOperations.get(i);

            try {
                if (!operationRepository.deleteById(operation.getId())) {
                    throw new IllegalStateException(
                            "Не удалось откатить операцию №"
                                    + operation.getId()
                    );
                }

            } catch (RuntimeException rollbackError) {
                originalError.addSuppressed(rollbackError);
            }
        }

        // В последнюю очередь удаляем созданные категории.
        for (int i = addedCategories.size() - 1; i >= 0; i--) {
            Category category = addedCategories.get(i);

            try {
                if (!categoryRepository.deleteById(category.getId())) {
                    throw new IllegalStateException(
                            "Не удалось откатить категорию №"
                                    + category.getId()
                    );
                }

            } catch (RuntimeException rollbackError) {
                originalError.addSuppressed(rollbackError);
            }
        }
    }

    // ==================== ЧТЕНИЕ ФАЙЛА ====================

    private byte[] readFileBytes(Path sourceFile)
            throws IOException {

        if (!Files.exists(sourceFile)) {
            throw new IOException(
                    "Файл резервной копии не найден: " + sourceFile
            );
        }

        if (!Files.isRegularFile(sourceFile)) {
            throw new IOException(
                    "Указанный путь не является обычным файлом."
            );
        }

        long size = Files.size(sourceFile);

        if (size <= 0) {
            throw new IOException(
                    "Файл резервной копии пуст."
            );
        }

        if (size > MAX_FILE_SIZE) {
            throw new IOException(
                    "Размер резервной копии превышает 20 МБ."
            );
        }

        return Files.readAllBytes(sourceFile);
    }

    private BackupData parseBackup(byte[] fileBytes)
            throws IOException {

        String json = new String(
                fileBytes,
                StandardCharsets.UTF_8
        );

        if (json.startsWith("\uFEFF")) {
            json = json.substring(1);
        }

        try {
            BackupData backup = gson.fromJson(
                    json,
                    BackupData.class
            );

            if (backup == null) {
                throw new IOException(
                        "Файл не содержит JSON-объект."
                );
            }

            return backup;

        } catch (JsonParseException | IllegalStateException e) {
            throw new IOException(
                    "Не удалось разобрать JSON-файл резервной копии.",
                    e
            );
        }
    }

    private void validateBackupHeader(BackupData backup) {

        if (!EXPECTED_FORMAT.equals(backup.format)) {
            throw new FinanceException(
                    "Неверный формат файла. "
                            + "Ожидается резервная копия FinanceHelper."
            );
        }

        if (backup.version != SUPPORTED_VERSION) {
            throw new FinanceException(
                    "Версия резервной копии не поддерживается: "
                            + backup.version
            );
        }

        if (backup.categories == null
                || backup.operations == null
                || backup.budgets == null) {
            throw new FinanceException(
                    "В резервной копии отсутствуют обязательные разделы."
            );
        }

        if (backup.exportedAt == null) {
            throw new FinanceException(
                    "В резервной копии отсутствует дата экспорта."
            );
        }

        try {
            LocalDateTime.parse(backup.exportedAt);

        } catch (RuntimeException e) {
            throw new FinanceException(
                    "В резервной копии указана некорректная дата экспорта."
            );
        }
    }

    // ==================== ПРОВЕРКА РАЗМЕРОВ ====================

    private void validateRecordLimits(BackupData backup) {

        if (backup.categories.size() > MAX_RECORDS
                || backup.operations.size() > MAX_RECORDS
                || backup.budgets.size() > MAX_RECORDS) {
            throw new FinanceException(
                    "Резервная копия содержит слишком много записей."
            );
        }
    }

    // ==================== ПРОВЕРКА ПУТИ ====================

    private Path validateSourcePath(Path sourceFile)
            throws IOException {

        if (sourceFile == null) {
            throw new IllegalArgumentException(
                    "Путь к резервной копии не указан."
            );
        }

        Path normalized = sourceFile
                .toAbsolutePath()
                .normalize();

        Path mainStorage = Path.of(
                "data",
                "financehelper.json"
        ).toAbsolutePath().normalize();

        if (normalized.equals(mainStorage)) {
            throw new IOException(
                    "Основное хранилище приложения нельзя импортировать "
                            + "как пользовательскую резервную копию."
            );
        }

        return normalized;
    }

    // ==================== ПОЛУЧЕНИЕ КОШЕЛЬКА ====================

    private Wallet findUserWallet(long userId) {

        return walletRepository.findByOwnerUserId(userId)
                .orElseThrow(() -> new FinanceException(
                        "Кошелёк текущего пользователя не найден."
                ));
    }

    // ==================== ПРОВЕРКИ ДАННЫХ ====================

    private void validateUserId(long userId) {
        if (userId <= 0) {
            throw new FinanceException(
                    "Некорректный идентификатор пользователя."
            );
        }
    }

    private void validatePositiveId(long id, String entityName) {
        if (id <= 0) {
            throw new FinanceException(
                    "Некорректный идентификатор " + entityName + "."
            );
        }
    }

    private OperationType parseType(
            String value,
            String entityName
    ) {
        try {
            return OperationType.valueOf(value);

        } catch (RuntimeException e) {
            throw new FinanceException(
                    "Некорректный тип " + entityName + ": " + value
            );
        }
    }

    private BigDecimal parseAmount(
            String value,
            String entityName
    ) {
        try {
            BigDecimal amount = new BigDecimal(value);

            if (amount.compareTo(BigDecimal.ZERO) <= 0) {
                throw new FinanceException(
                        "Сумма " + entityName + " должна быть больше нуля."
                );
            }

            if (amount.stripTrailingZeros().scale() > 2) {
                throw new FinanceException(
                        "Сумма " + entityName
                                + " содержит более двух знаков после запятой."
                );
            }

            return amount;

        } catch (NumberFormatException | NullPointerException e) {
            throw new FinanceException(
                    "Некорректная сумма " + entityName + "."
            );
        }
    }

    private LocalDateTime parseDateTime(String value) {
        try {
            return LocalDateTime.parse(value);

        } catch (RuntimeException e) {
            throw new FinanceException(
                    "В резервной копии обнаружена некорректная дата операции."
            );
        }
    }

    private YearMonth parsePeriod(String value) {
        try {
            return YearMonth.parse(value);

        } catch (RuntimeException e) {
            throw new FinanceException(
                    "В резервной копии обнаружен некорректный период бюджета."
            );
        }
    }

    // ==================== ОТПЕЧАТОК ДЛЯ ПРОВЕРКИ ФАЙЛА ====================

    private String calculateFingerprint(BackupData backup) {

        CanonicalBackup canonical = new CanonicalBackup();

        canonical.format = backup.format;
        canonical.version = backup.version;

        canonical.categories = backup.categories.stream()
                .map(CanonicalCategory::new)
                .sorted(
                        Comparator.comparingLong(
                                category -> category.sourceCategoryId
                        )
                )
                .toList();

        canonical.operations = backup.operations.stream()
                .map(CanonicalOperation::new)
                .sorted(
                        Comparator.comparingLong(
                                operation -> operation.sourceOperationId
                        )
                )
                .toList();

        canonical.budgets = backup.budgets.stream()
                .map(CanonicalBudget::new)
                .sorted(
                        Comparator.comparingLong(
                                budget -> budget.sourceBudgetId
                        )
                )
                .toList();

        return sha256(
                gson.toJson(canonical).getBytes(StandardCharsets.UTF_8)
        );
    }

    private String sha256(byte[] data) {
        try {
            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(data);

            StringBuilder result = new StringBuilder();

            for (byte value : hash) {
                result.append(
                        String.format("%02x", value & 0xff)
                );
            }

            return result.toString();

        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(
                    "Алгоритм SHA-256 недоступен.",
                    e
            );
        }
    }

    private String normalizeName(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeAmount(BigDecimal amount) {
        return amount.stripTrailingZeros().toPlainString();
    }

    // ==================== РЕЗУЛЬТАТЫ ИМПОРТА ====================

    public record ImportPreview(
            String exportedAt,
            long categoriesToCreate,
            long categoriesToReuse,
            long operationsToImport,
            long operationsAlreadyPresent,
            long budgetsToImport,
            long budgetsAlreadyPresent
    ) {
    }

    public record ImportResult(
            int categoriesCreated,
            int operationsImported,
            long operationsSkipped,
            int budgetsImported,
            long budgetsSkipped
    ) {
    }

    public static final class PreparedImport {

        private final long userId;
        private final long walletId;
        private final Path sourceFile;
        private final String rawDigest;
        private final String fingerprint;
        private final ImportPlan plan;
        private final ImportPreview preview;

        private PreparedImport(
                long userId,
                long walletId,
                Path sourceFile,
                String rawDigest,
                String fingerprint,
                ImportPlan plan,
                ImportPreview preview
        ) {
            this.userId = userId;
            this.walletId = walletId;
            this.sourceFile = sourceFile;
            this.rawDigest = rawDigest;
            this.fingerprint = fingerprint;
            this.plan = plan;
            this.preview = preview;
        }

        public ImportPreview preview() {
            return preview;
        }
    }

    // ==================== ВНУТРЕННИЕ МОДЕЛИ ПЛАНА ====================

    private record CategoryKey(
            String normalizedName,
            OperationType type
    ) {
    }

    private record OperationSignature(
            LocalDateTime createdAt,
            String normalizedAmount,
            OperationType type,
            long categoryId
    ) {
    }

    private record BudgetKey(
            long sourceCategoryId,
            YearMonth period
    ) {
    }

    private static final class PlannedCategory {

        private final long sourceCategoryId;
        private final String name;
        private final OperationType type;
        private final Long targetCategoryId;

        private PlannedCategory(
                long sourceCategoryId,
                String name,
                OperationType type,
                Long targetCategoryId
        ) {
            this.sourceCategoryId = sourceCategoryId;
            this.name = name;
            this.type = type;
            this.targetCategoryId = targetCategoryId;
        }
    }

    private static final class PlannedOperation {

        private final long sourceOperationId;
        private final long sourceCategoryId;
        private final LocalDateTime createdAt;
        private final BigDecimal amount;
        private final OperationType type;
        private final boolean alreadyPresent;

        private PlannedOperation(
                long sourceOperationId,
                long sourceCategoryId,
                LocalDateTime createdAt,
                BigDecimal amount,
                OperationType type,
                boolean alreadyPresent
        ) {
            this.sourceOperationId = sourceOperationId;
            this.sourceCategoryId = sourceCategoryId;
            this.createdAt = createdAt;
            this.amount = amount;
            this.type = type;
            this.alreadyPresent = alreadyPresent;
        }
    }

    private static final class PlannedBudget {

        private final long sourceBudgetId;
        private final long sourceCategoryId;
        private final BigDecimal amount;
        private final YearMonth period;
        private final boolean alreadyPresent;

        private PlannedBudget(
                long sourceBudgetId,
                long sourceCategoryId,
                BigDecimal amount,
                YearMonth period,
                boolean alreadyPresent
        ) {
            this.sourceBudgetId = sourceBudgetId;
            this.sourceCategoryId = sourceCategoryId;
            this.amount = amount;
            this.period = period;
            this.alreadyPresent = alreadyPresent;
        }
    }

    private static final class ImportPlan {

        private final List<PlannedCategory> categories;
        private final List<PlannedOperation> operations;
        private final List<PlannedBudget> budgets;

        private ImportPlan(
                List<PlannedCategory> categories,
                List<PlannedOperation> operations,
                List<PlannedBudget> budgets
        ) {
            this.categories = categories;
            this.operations = operations;
            this.budgets = budgets;
        }
    }

    // ==================== DTO ВХОДНОГО JSON ====================

    private static final class BackupData {

        private String format;
        private int version;
        private String exportedAt;

        private List<CategoryData> categories;
        private List<OperationData> operations;
        private List<BudgetData> budgets;

        private BackupData() {
        }
    }

    private static final class CategoryData {

        private long sourceCategoryId;
        private String name;
        private String type;

        private CategoryData() {
        }
    }

    private static final class OperationData {

        private long sourceOperationId;
        private String createdAt;
        private String amount;
        private String type;
        private long sourceCategoryId;

        private OperationData() {
        }
    }

    private static final class BudgetData {

        private long sourceBudgetId;
        private long sourceCategoryId;
        private String amount;
        private String period;

        private BudgetData() {
        }
    }

    // ==================== DTO КАНОНИЧЕСКОГО ОТПЕЧАТКА ====================

    private static final class CanonicalBackup {

        private String format;
        private int version;

        private List<CanonicalCategory> categories;
        private List<CanonicalOperation> operations;
        private List<CanonicalBudget> budgets;
    }

    private static final class CanonicalCategory {

        private long sourceCategoryId;
        private String name;
        private String type;

        private CanonicalCategory(CategoryData source) {
            sourceCategoryId = source.sourceCategoryId;
            name = source.name.trim();
            type = source.type;
        }
    }

    private static final class CanonicalOperation {

        private long sourceOperationId;
        private String createdAt;
        private String amount;
        private String type;
        private long sourceCategoryId;

        private CanonicalOperation(OperationData source) {
            sourceOperationId = source.sourceOperationId;
            createdAt = LocalDateTime.parse(source.createdAt).toString();
            amount = new BigDecimal(source.amount)
                    .stripTrailingZeros()
                    .toPlainString();
            type = source.type;
            sourceCategoryId = source.sourceCategoryId;
        }
    }

    private static final class CanonicalBudget {

        private long sourceBudgetId;
        private long sourceCategoryId;
        private String amount;
        private String period;

        private CanonicalBudget(BudgetData source) {
            sourceBudgetId = source.sourceBudgetId;
            sourceCategoryId = source.sourceCategoryId;
            amount = new BigDecimal(source.amount)
                    .stripTrailingZeros()
                    .toPlainString();
            period = YearMonth.parse(source.period).toString();
        }
    }
}