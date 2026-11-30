package financehelper.service;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import financehelper.exception.FinanceException;
import financehelper.model.Budget;
import financehelper.model.Category;
import financehelper.model.FinancialOperation;
import financehelper.model.Wallet;
import financehelper.repository.BudgetRepository;
import financehelper.repository.CategoryRepository;
import financehelper.repository.FinancialOperationRepository;
import financehelper.repository.WalletRepository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

public class DataExportService {

    private static final String FORMAT_NAME = "FinanceHelperBackup";
    private static final int FORMAT_VERSION = 1;

    private final FinancialOperationRepository operationRepository;
    private final CategoryRepository categoryRepository;
    private final WalletRepository walletRepository;
    private final BudgetRepository budgetRepository;

    private final Gson gson = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    public DataExportService(
            FinancialOperationRepository operationRepository,
            CategoryRepository categoryRepository,
            WalletRepository walletRepository,
            BudgetRepository budgetRepository
    ) {
        if (operationRepository == null
                || categoryRepository == null
                || walletRepository == null
                || budgetRepository == null) {
            throw new IllegalArgumentException(
                    "Репозитории экспорта не должны быть пустыми."
            );
        }

        this.operationRepository = operationRepository;
        this.categoryRepository = categoryRepository;
        this.walletRepository = walletRepository;
        this.budgetRepository = budgetRepository;
    }

    // ==================== ЭКСПОРТ ОПЕРАЦИЙ В CSV ====================

    public int exportOperationsToCsv(
            long userId,
            Path outputPath
    ) throws IOException {

        Wallet wallet = findUserWallet(userId);
        validateOutputPath(outputPath);

        List<Category> categories =
                categoryRepository.findAvailableForUser(userId);

        List<FinancialOperation> operations =
                getSortedOperations(wallet.getId());

        StringBuilder csv = new StringBuilder();

        // BOM помогает Excel корректно определить UTF-8.
        csv.append('\uFEFF');

        csv.append(
                "operation_id,created_at,type,amount,category_id,category_name\r\n"
        );

        for (FinancialOperation operation : operations) {

            String categoryName = categories.stream()
                    .filter(category ->
                            category.getId() == operation.getCategoryId()
                    )
                    .map(Category::getName)
                    .findFirst()
                    .orElse(
                            "Категория #" + operation.getCategoryId()
                    );

            csv.append(csvField(operation.getId()))
                    .append(',')
                    .append(csvField(operation.getCreatedAt().toString()))
                    .append(',')
                    .append(csvField(operation.getType().name()))
                    .append(',')
                    .append(csvField(operation.getAmount().toPlainString()))
                    .append(',')
                    .append(csvField(operation.getCategoryId()))
                    .append(',')
                    .append(csvField(categoryName))
                    .append("\r\n");
        }

        writeAtomically(outputPath, csv.toString());

        return operations.size();
    }

    // ==================== ЭКСПОРТ ДАННЫХ В JSON ====================

    public ExportSummary exportUserDataToJson(
            long userId,
            Path outputPath
    ) throws IOException {

        Wallet wallet = findUserWallet(userId);
        validateOutputPath(outputPath);

        List<Category> categories =
                categoryRepository.findAvailableForUser(userId);

        List<FinancialOperation> operations =
                getSortedOperations(wallet.getId());

        List<Budget> budgets = budgetRepository.findAll()
                .stream()
                .filter(budget ->
                        budget.getOwnerUserId() == userId
                )
                .sorted(
                        Comparator.comparing(Budget::getPeriod)
                                .thenComparing(Budget::getCategoryId)
                )
                .toList();

        BackupData backup = new BackupData();

        backup.format = FORMAT_NAME;
        backup.version = FORMAT_VERSION;
        backup.exportedAt = LocalDateTime.now().toString();

        backup.categories = categories.stream()
                .map(CategoryData::new)
                .toList();

        backup.operations = operations.stream()
                .map(OperationData::new)
                .toList();

        backup.budgets = budgets.stream()
                .map(BudgetData::new)
                .toList();

        String json = gson.toJson(backup);

        writeAtomically(outputPath, json);

        return new ExportSummary(
                categories.size(),
                operations.size(),
                budgets.size()
        );
    }

    // ==================== ПОЛУЧЕНИЕ ДАННЫХ ПОЛЬЗОВАТЕЛЯ ====================

    private Wallet findUserWallet(long userId) {

        if (userId <= 0) {
            throw new FinanceException(
                    "Некорректный идентификатор пользователя."
            );
        }

        return walletRepository.findByOwnerUserId(userId)
                .orElseThrow(() -> new FinanceException(
                        "Кошелёк пользователя не найден."
                ));
    }

    private List<FinancialOperation> getSortedOperations(
            long walletId
    ) {
        return operationRepository.findByWalletId(walletId)
                .stream()
                .sorted(
                        Comparator.comparing(
                                FinancialOperation::getCreatedAt
                        ).thenComparing(
                                FinancialOperation::getId
                        )
                )
                .toList();
    }

    // ==================== ФОРМАТИРОВАНИЕ CSV ====================

    private String csvField(Object value) {
        String text = String.valueOf(value);

        return "\""
                + text.replace("\"", "\"\"")
                + "\"";
    }

    // ==================== ПРОВЕРКА ПУТИ ====================

    private void validateOutputPath(Path outputPath)
            throws IOException {

        if (outputPath == null) {
            throw new IllegalArgumentException(
                    "Путь для экспорта не указан."
            );
        }

        Path normalizedPath = outputPath
                .toAbsolutePath()
                .normalize();

        Path mainStoragePath = Path.of(
                "data",
                "financehelper.json"
        ).toAbsolutePath().normalize();

        if (normalizedPath.equals(mainStoragePath)) {
            throw new IOException(
                    "Нельзя перезаписать основное хранилище приложения."
            );
        }

        if (Files.exists(normalizedPath)
                && Files.isDirectory(normalizedPath)) {
            throw new IOException(
                    "Вместо файла указан каталог."
            );
        }
    }

    // ==================== БЕЗОПАСНАЯ ЗАПИСЬ ФАЙЛА ====================

    private void writeAtomically(
            Path outputPath,
            String content
    ) throws IOException {

        Path normalizedPath = outputPath
                .toAbsolutePath()
                .normalize();

        Path parent = normalizedPath.getParent();

        if (parent == null) {
            throw new IOException(
                    "Не удалось определить каталог для сохранения."
            );
        }

        Files.createDirectories(parent);

        Path temporaryFile = Files.createTempFile(
                parent,
                "financehelper-export-",
                ".tmp"
        );

        boolean moved = false;

        try {
            Files.writeString(
                    temporaryFile,
                    content,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING
            );

            try {
                Files.move(
                        temporaryFile,
                        normalizedPath,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING
                );

            } catch (AtomicMoveNotSupportedException e) {
                Files.move(
                        temporaryFile,
                        normalizedPath,
                        StandardCopyOption.REPLACE_EXISTING
                );
            }

            moved = true;

        } finally {
            if (!moved) {
                Files.deleteIfExists(temporaryFile);
            }
        }
    }

    // ==================== РЕЗУЛЬТАТ ЭКСПОРТА ====================

    public record ExportSummary(
            int categoryCount,
            int operationCount,
            int budgetCount
    ) {
    }

    // ==================== DTO ДЛЯ JSON ====================

    private static final class BackupData {

        private String format;
        private int version;
        private String exportedAt;

        private List<CategoryData> categories;
        private List<OperationData> operations;
        private List<BudgetData> budgets;
    }

    private static final class CategoryData {

        private long sourceCategoryId;
        private String name;
        private String type;

        private CategoryData(Category category) {
            sourceCategoryId = category.getId();
            name = category.getName();
            type = category.getType().name();
        }
    }

    private static final class OperationData {

        private long sourceOperationId;
        private String createdAt;
        private String amount;
        private String type;
        private long sourceCategoryId;

        private OperationData(FinancialOperation operation) {
            sourceOperationId = operation.getId();
            createdAt = operation.getCreatedAt().toString();
            amount = operation.getAmount().toPlainString();
            type = operation.getType().name();
            sourceCategoryId = operation.getCategoryId();
        }
    }

    private static final class BudgetData {

        private long sourceBudgetId;
        private long sourceCategoryId;
        private String amount;
        private String period;

        private BudgetData(Budget budget) {
            sourceBudgetId = budget.getId();
            sourceCategoryId = budget.getCategoryId();
            amount = budget.getAmount().toPlainString();
            period = budget.getPeriod().toString();
        }
    }
}