
package financehelper.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import financehelper.model.Budget;
import financehelper.model.Category;
import financehelper.model.FinancialOperation;
import financehelper.model.OperationType;
import financehelper.model.TransferIntegrityValidator;
import financehelper.model.User;
import financehelper.model.Wallet;
import financehelper.repository.BudgetRepository;
import financehelper.repository.CategoryRepository;
import financehelper.repository.FinancialOperationRepository;
import financehelper.repository.UserRepository;
import financehelper.repository.WalletRepository;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class JsonDataStorage {

    private static final int FORMAT_VERSION = 1;

    private final Path filePath;
    private final Gson gson;

    public JsonDataStorage(Path filePath) {

        if (filePath == null) {
            throw new IllegalArgumentException(
                    "Путь к файлу хранилища не указан."
            );
        }

        this.filePath = filePath.toAbsolutePath().normalize();

        this.gson = new GsonBuilder()
                .setPrettyPrinting()
                .disableHtmlEscaping()
                .create();
    }

    // ==================== ЗАГРУЗКА ДАННЫХ ====================

    /**
     * Загружает данные из JSON в переданные репозитории.
     *
     * @return true, если файл существовал и данные были загружены;
     *         false, если файл ещё не создан.
     */
    public boolean load(
            UserRepository userRepository,
            WalletRepository walletRepository,
            CategoryRepository categoryRepository,
            FinancialOperationRepository operationRepository,
            BudgetRepository budgetRepository
    ) throws IOException {

        validateRepositories(
                userRepository,
                walletRepository,
                categoryRepository,
                operationRepository,
                budgetRepository
        );

        if (!Files.exists(filePath)) {
            return false;
        }

        if (!Files.isRegularFile(filePath)) {
            throw new IOException(
                    "Путь хранилища не является обычным файлом: "
                            + filePath
            );
        }

        String json = Files.readString(
                filePath,
                StandardCharsets.UTF_8
        );

        if (json.isBlank()) {
            throw new IOException(
                    "Файл хранилища пуст: " + filePath
            );
        }

        StorageData data;

        List<User> users;
        List<Wallet> wallets;
        List<Category> categories;
        List<FinancialOperation> operations;
        List<Budget> budgets;

        try {
            data = gson.fromJson(json, StorageData.class);

            if (data == null) {
                throw new IOException(
                        "Файл хранилища не содержит JSON-объект."
                );
            }

            if (data.version != FORMAT_VERSION) {
                throw new IOException(
                        "Неподдерживаемая версия файла данных: "
                                + data.version
                );
            }

            // Сначала преобразуем все записи в модели.
            // Репозитории пока не изменяются.

            users = convertUsers(data.users);
            wallets = convertWallets(data.wallets);
            categories = convertCategories(data.categories);
            operations = convertOperations(data.operations);

            // Проверяем целостность пар до изменения репозиториев.
            TransferIntegrityValidator.validateAll(operations);

            budgets = convertBudgets(data.budgets);

        } catch (JsonParseException | IllegalArgumentException e) {
            throw new IOException(
                    "Не удалось прочитать данные из файла: "
                            + filePath,
                    e
            );
        }

        try {
            // Порядок загрузки учитывает связи между сущностями.

            for (User user : users) {
                userRepository.save(user);
            }

            for (Wallet wallet : wallets) {
                walletRepository.save(wallet);
            }

            for (Category category : categories) {
                categoryRepository.save(category);
            }

            // Обычные операции загружаются по одной,
            // переводы восстанавливаются только целыми парами.
            restoreOperations(
                    operations,
                    operationRepository
            );

            for (Budget budget : budgets) {
                budgetRepository.save(budget);
            }

        } catch (RuntimeException e) {
            throw new IOException(
                    "Не удалось восстановить данные в репозиториях. "
                            + "Проверьте целостность JSON-файла.",
                    e
            );
        }

        return true;
    }

    // ==================== СОХРАНЕНИЕ ДАННЫХ ====================

    public void save(
            UserRepository userRepository,
            WalletRepository walletRepository,
            CategoryRepository categoryRepository,
            FinancialOperationRepository operationRepository,
            BudgetRepository budgetRepository
    ) throws IOException {

        validateRepositories(
                userRepository,
                walletRepository,
                categoryRepository,
                operationRepository,
                budgetRepository
        );

        StorageData data = new StorageData();

        data.version = FORMAT_VERSION;

        data.users = userRepository.findAll()
                .stream()
                .map(UserData::new)
                .toList();

        data.wallets = walletRepository.findAll()
                .stream()
                .map(WalletData::new)
                .toList();

        data.categories = categoryRepository.findAll()
                .stream()
                .map(CategoryData::new)
                .toList();

        List<FinancialOperation> allOperations =
                operationRepository.findAll();

        try {
            TransferIntegrityValidator.validateAll(allOperations);
        } catch (IllegalArgumentException e) {
            throw new IOException(
                    "Нельзя сохранить хранилище: "
                            + "обнаружена повреждённая пара переводов.",
                    e
            );
        }

        data.operations = allOperations.stream()
                .map(OperationData::new)
                .toList();

        data.budgets = budgetRepository.findAll()
                .stream()
                .map(BudgetData::new)
                .toList();

        String json = gson.toJson(data);

        Path parent = filePath.getParent();

        Files.createDirectories(parent);

        Path temporaryFile = Files.createTempFile(
                parent,
                "financehelper-",
                ".tmp"
        );

        boolean moved = false;

        try {
            Files.writeString(
                    temporaryFile,
                    json,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING
            );

            try {
                Files.move(
                        temporaryFile,
                        filePath,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING
                );

            } catch (AtomicMoveNotSupportedException e) {
                Files.move(
                        temporaryFile,
                        filePath,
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

    // ==================== ПРЕОБРАЗОВАНИЕ ПОЛЬЗОВАТЕЛЕЙ ====================

    private List<User> convertUsers(List<UserData> records) {

        List<User> result = new ArrayList<>();

        for (UserData record : safeList(records)) {

            if (record == null) {
                throw new IllegalArgumentException(
                        "Запись пользователя не может быть пустой."
                );
            }

            byte[] passwordHash = Base64.getDecoder()
                    .decode(record.passwordHash);

            byte[] passwordSalt = Base64.getDecoder()
                    .decode(record.passwordSalt);

            result.add(
                    new User(
                            record.id,
                            record.login,
                            passwordHash,
                            passwordSalt
                    )
            );
        }

        return result;
    }

    // ==================== ПРЕОБРАЗОВАНИЕ КОШЕЛЬКОВ ====================

    private List<Wallet> convertWallets(List<WalletData> records) {

        List<Wallet> result = new ArrayList<>();

        for (WalletData record : safeList(records)) {

            if (record == null) {
                throw new IllegalArgumentException(
                        "Запись кошелька не может быть пустой."
                );
            }

            result.add(
                    new Wallet(
                            record.id,
                            record.ownerUserId,
                            LocalDateTime.parse(record.createdAt)
                    )
            );
        }

        return result;
    }

    // ==================== ПРЕОБРАЗОВАНИЕ КАТЕГОРИЙ ====================

    private List<Category> convertCategories(
            List<CategoryData> records
    ) {
        List<Category> result = new ArrayList<>();

        for (CategoryData record : safeList(records)) {

            if (record == null) {
                throw new IllegalArgumentException(
                        "Запись категории не может быть пустой."
                );
            }

            result.add(
                    new Category(
                            record.id,
                            record.name,
                            OperationType.valueOf(record.type),
                            record.ownerUserId
                    )
            );
        }

        return result;
    }

    // ==================== ПРЕОБРАЗОВАНИЕ ОПЕРАЦИЙ ====================

    private List<FinancialOperation> convertOperations(
            List<OperationData> records
    ) {
        List<FinancialOperation> result = new ArrayList<>();

        for (OperationData record : safeList(records)) {

            if (record == null) {
                throw new IllegalArgumentException(
                        "Запись операции не может быть пустой."
                );
            }

            result.add(
                    new FinancialOperation(
                            record.id,
                            record.walletId,
                            LocalDateTime.parse(record.createdAt),
                            new BigDecimal(record.amount),
                            OperationType.valueOf(record.type),
                            record.categoryId,
                            record.transferId
                    )
            );
        }

        return result;
    }

    // ==================== ВОССТАНОВЛЕНИЕ ОПЕРАЦИЙ ====================

    /**
     * Восстанавливает обычные операции и парные переводы.
     *
     * Обычные операции сохраняются по одной.
     * Переводы восстанавливаются только целыми парами.
     *
     * До вызова метода список уже должен пройти
     * TransferIntegrityValidator.validateAll().
     */
    private void restoreOperations(
            List<FinancialOperation> operations,
            FinancialOperationRepository operationRepository
    ) {
        Map<Long, List<FinancialOperation>> transferGroups =
                new LinkedHashMap<>();

        for (FinancialOperation operation : operations) {

            if (operation.isTransfer()) {
                transferGroups
                        .computeIfAbsent(
                                operation.getTransferId(),
                                ignored -> new ArrayList<>()
                        )
                        .add(operation);

            } else {
                operationRepository.save(operation);
            }
        }

        for (Map.Entry<Long, List<FinancialOperation>> entry
                : transferGroups.entrySet()) {

            List<FinancialOperation> pair = entry.getValue();

            FinancialOperation expense = pair.stream()
                    .filter(operation ->
                            operation.getType() == OperationType.EXPENSE
                    )
                    .findFirst()
                    .orElseThrow();

            FinancialOperation income = pair.stream()
                    .filter(operation ->
                            operation.getType() == OperationType.INCOME
                    )
                    .findFirst()
                    .orElseThrow();

            operationRepository.saveTransferPair(
                    expense,
                    income
            );
        }
    }

    // ==================== ПРЕОБРАЗОВАНИЕ БЮДЖЕТОВ ====================

    private List<Budget> convertBudgets(List<BudgetData> records) {

        List<Budget> result = new ArrayList<>();

        for (BudgetData record : safeList(records)) {

            if (record == null) {
                throw new IllegalArgumentException(
                        "Запись бюджета не может быть пустой."
                );
            }

            result.add(
                    new Budget(
                            record.id,
                            record.ownerUserId,
                            record.categoryId,
                            new BigDecimal(record.amount),
                            YearMonth.parse(record.period)
                    )
            );
        }

        return result;
    }

    // ==================== ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ====================

    private <T> List<T> safeList(List<T> records) {
        return records == null
                ? List.of()
                : records;
    }

    private void validateRepositories(
            UserRepository userRepository,
            WalletRepository walletRepository,
            CategoryRepository categoryRepository,
            FinancialOperationRepository operationRepository,
            BudgetRepository budgetRepository
    ) {
        if (userRepository == null
                || walletRepository == null
                || categoryRepository == null
                || operationRepository == null
                || budgetRepository == null) {
            throw new IllegalArgumentException(
                    "Репозитории хранилища не должны быть пустыми."
            );
        }
    }

    // ==================== DTO ДЛЯ JSON ====================

    private static final class StorageData {

        private int version = FORMAT_VERSION;

        private List<UserData> users = new ArrayList<>();
        private List<WalletData> wallets = new ArrayList<>();
        private List<CategoryData> categories = new ArrayList<>();
        private List<OperationData> operations = new ArrayList<>();
        private List<BudgetData> budgets = new ArrayList<>();
    }

    private static final class UserData {

        private long id;
        private String login;
        private String passwordHash;
        private String passwordSalt;

        private UserData() {
        }

        private UserData(User user) {
            id = user.getId();
            login = user.getLogin();

            passwordHash = Base64.getEncoder()
                    .encodeToString(user.getPasswordHash());

            passwordSalt = Base64.getEncoder()
                    .encodeToString(user.getPasswordSalt());
        }
    }

    private static final class WalletData {

        private long id;
        private long ownerUserId;
        private String createdAt;

        private WalletData() {
        }

        private WalletData(Wallet wallet) {
            id = wallet.getId();
            ownerUserId = wallet.getOwnerUserId();
            createdAt = wallet.getCreatedAt().toString();
        }
    }

    private static final class CategoryData {

        private long id;
        private String name;
        private String type;
        private long ownerUserId;

        private CategoryData() {
        }

        private CategoryData(Category category) {
            id = category.getId();
            name = category.getName();
            type = category.getType().name();
            ownerUserId = category.getOwnerUserId();
        }
    }

    private static final class OperationData {

        private long id;
        private long walletId;
        private String createdAt;
        private String amount;
        private String type;
        private long categoryId;
        private long transferId;

        private OperationData() {
        }

        private OperationData(FinancialOperation operation) {
            id = operation.getId();
            walletId = operation.getWalletId();
            createdAt = operation.getCreatedAt().toString();
            amount = operation.getAmount().toPlainString();
            type = operation.getType().name();
            categoryId = operation.getCategoryId();
            transferId = operation.getTransferId();
        }
    }

    private static final class BudgetData {

        private long id;
        private long ownerUserId;
        private long categoryId;
        private String amount;
        private String period;

        private BudgetData() {
        }

        private BudgetData(Budget budget) {
            id = budget.getId();
            ownerUserId = budget.getOwnerUserId();
            categoryId = budget.getCategoryId();
            amount = budget.getAmount().toPlainString();
            period = budget.getPeriod().toString();
        }
    }
}
