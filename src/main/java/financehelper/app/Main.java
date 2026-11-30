
package financehelper.app;

import financehelper.exception.FinanceException;
import financehelper.model.Category;
import financehelper.model.FinancialOperation;
import financehelper.model.OperationType;
import financehelper.model.User;
import financehelper.model.Wallet;
import financehelper.repository.BudgetRepository;
import financehelper.repository.CategoryRepository;
import financehelper.repository.FinancialOperationRepository;
import financehelper.repository.UserRepository;
import financehelper.repository.WalletRepository;
import financehelper.repository.memory.InMemoryBudgetRepository;
import financehelper.repository.memory.InMemoryCategoryRepository;
import financehelper.repository.memory.InMemoryFinancialOperationRepository;
import financehelper.repository.memory.InMemoryUserRepository;
import financehelper.repository.memory.InMemoryWalletRepository;
import financehelper.service.AuthService;
import financehelper.service.BudgetService;
import financehelper.service.CategoryService;
import financehelper.service.DataExportService;
import financehelper.service.DataImportService;
import financehelper.service.FinanceService;
import financehelper.service.NotificationService;
import financehelper.service.StatisticsService;
import financehelper.service.TransferService;
import financehelper.service.WalletService;
import financehelper.storage.JsonDataStorage;
import financehelper.ui.BudgetConsoleController;
import financehelper.ui.ConsoleMenu;
import financehelper.ui.DataExchangeConsoleController;
import financehelper.ui.NotificationConsoleController;
import financehelper.ui.StatisticsConsoleController;
import financehelper.ui.TransferConsoleController;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Scanner;

public final class Main {

    private Main() {
    }

    public static void main(String[] args) {

        String inputCharset = System.getProperty("stdin.encoding", "UTF-8");

        try (Scanner scanner = new Scanner(System.in, inputCharset)) {

            ConsoleMenu menu = new ConsoleMenu(scanner);

            // ==================== СОЗДАНИЕ РЕПОЗИТОРИЕВ ====================

            UserRepository userRepository =
                    new InMemoryUserRepository();

            WalletRepository walletRepository =
                    new InMemoryWalletRepository();

            FinancialOperationRepository operationRepository =
                    new InMemoryFinancialOperationRepository();

            CategoryRepository categoryRepository =
                    new InMemoryCategoryRepository();

            BudgetRepository budgetRepository =
                    new InMemoryBudgetRepository();

            // ==================== ЗАГРУЗКА СОХРАНЁННЫХ ДАННЫХ ====================

            JsonDataStorage dataStorage =
                    new JsonDataStorage(
                            Path.of("data", "financehelper.json")
                    );

            try {
                boolean loaded = dataStorage.load(
                        userRepository,
                        walletRepository,
                        categoryRepository,
                        operationRepository,
                        budgetRepository
                );

                if (loaded) {
                    menu.showInformation(
                            "Сохранённые данные успешно загружены."
                    );
                } else {
                    menu.showInformation(
                            "Файл сохранённых данных не найден. "
                                    + "Будет создано новое хранилище."
                    );
                }

            } catch (IOException e) {
                menu.showError(
                        "Не удалось загрузить сохранённые данные.\n"
                                + "Приложение не будет запущено, "
                                + "чтобы не перезаписать существующее хранилище.\n"
                                + "Причина: " + e.getMessage()
                );

                return;
            }

            // ==================== СОЗДАНИЕ СЕРВИСОВ ====================

            AuthService authService =
                    new AuthService(userRepository);

            WalletService walletService =
                    new WalletService(walletRepository);

            CategoryService categoryService =
                    new CategoryService(
                            categoryRepository,
                            operationRepository,
                            budgetRepository
                    );

            FinanceService financeService =
                    new FinanceService(
                            walletRepository,
                            operationRepository,
                            categoryRepository
                    );

            BudgetService budgetService =
                    new BudgetService(
                            budgetRepository,
                            categoryRepository,
                            operationRepository,
                            walletRepository
                    );

            NotificationService notificationService =
                    new NotificationService(
                            walletService,
                            financeService,
                            budgetService
                    );

            NotificationConsoleController notificationController =
                    new NotificationConsoleController(
                            menu,
                            notificationService
                    );

            StatisticsService statisticsService =
                    new StatisticsService(
                            operationRepository,
                            categoryRepository,
                            walletRepository
                    );

            DataExportService dataExportService =
                    new DataExportService(
                            operationRepository,
                            categoryRepository,
                            walletRepository,
                            budgetRepository
                    );

            DataImportService dataImportService =
                    new DataImportService(
                            categoryService,
                            financeService,
                            budgetService,
                            categoryRepository,
                            operationRepository,
                            walletRepository,
                            budgetRepository
                    );

            TransferService transferService =
                    new TransferService(
                            userRepository,
                            walletService,
                            financeService,
                            categoryRepository
                    );

            // ==================== СОЗДАНИЕ КОНТРОЛЛЕРОВ ====================

            BudgetConsoleController budgetController =
                    new BudgetConsoleController(
                            scanner,
                            menu,
                            categoryService,
                            budgetService
                    );

            StatisticsConsoleController statisticsController =
                    new StatisticsConsoleController(
                            scanner,
                            menu,
                            categoryService,
                            statisticsService
                    );

            DataExchangeConsoleController dataExchangeController =
                    new DataExchangeConsoleController(
                            scanner,
                            menu,
                            dataExportService,
                            dataImportService
                    );

            TransferConsoleController transferController =
                    new TransferConsoleController(
                            menu,
                            transferService,
                            notificationController
                    );

            // ==================== ГЛАВНЫЙ ЦИКЛ ====================

            try {

                boolean running = true;

                while (running) {

                    if (authService.isAuthenticated()) {

                        running = handleMainMenu(
                                menu,
                                authService,
                                walletService,
                                financeService,
                                categoryService,
                                budgetController,
                                statisticsController,
                                dataExchangeController,
                                transferController,
                                notificationController
                        );

                    } else {

                        running = handleAuthorizationMenu(
                                menu,
                                authService,
                                walletService,
                                notificationController
                        );
                    }
                }

            } finally {

                authService.logout();

                try {
                    dataStorage.save(
                            userRepository,
                            walletRepository,
                            categoryRepository,
                            operationRepository,
                            budgetRepository
                    );

                    menu.showInformation(
                            "Все данные приложения успешно сохранены."
                    );

                } catch (IOException e) {
                    menu.showError(
                            "Не удалось сохранить данные приложения.\n"
                                    + "Причина: " + e.getMessage()
                    );
                }
            }

            menu.showGoodbye();
        }
    }

    // ==================== АВТОРИЗАЦИЯ И РЕГИСТРАЦИЯ ====================

    private static boolean handleAuthorizationMenu(
            ConsoleMenu menu,
            AuthService authService,
            WalletService walletService,
            NotificationConsoleController notificationController
    ) {
        int choice = menu.showAuthorizationMenu();

        switch (choice) {

            case 1 -> handleLogin(
                    menu,
                    authService,
                    walletService,
                    notificationController
            );

            case 2 -> handleRegistration(
                    menu,
                    authService,
                    walletService
            );

            case 0 -> {
                return false;
            }
        }

        return true;
    }

    // ==================== РЕГИСТРАЦИЯ ====================

    private static void handleRegistration(
            ConsoleMenu menu,
            AuthService authService,
            WalletService walletService
    ) {
        menu.showInformation("Создание нового аккаунта");

        String login = menu.readLogin();
        char[] password = menu.readPassword("Введите пароль: ");

        try {
            User user = authService.register(login, password);

            try {
                Wallet wallet = walletService.createWallet(user.getId());

                menu.showRegistrationSuccess(user, wallet);

            } catch (RuntimeException e) {
                menu.showError(
                        "Аккаунт создан, но кошелёк создать не удалось. " +
                                "При следующем входе приложение повторит попытку. " +
                                "Причина: " + e.getMessage()
                );
            }

        } catch (FinanceException |
                 IllegalArgumentException |
                 IllegalStateException e) {

            menu.showError(e.getMessage());
        }
    }

    // ==================== АВТОРИЗАЦИЯ ====================

    private static void handleLogin(
            ConsoleMenu menu,
            AuthService authService,
            WalletService walletService,
            NotificationConsoleController notificationController
    ) {
        menu.showInformation("Вход в аккаунт");

        String login = menu.readLogin();
        char[] password = menu.readPassword("Введите пароль: ");

        try {
            User user = authService.login(login, password);

            Wallet wallet = walletService.getOrCreateWallet(user.getId());

            menu.showLoginSuccess(user, wallet);

            notificationController.showNotificationsIfAny(user.getId());

        } catch (FinanceException |
                 IllegalArgumentException |
                 IllegalStateException e) {

            authService.logout();
            menu.showError(e.getMessage());
        }
    }

    // ==================== ГЛАВНОЕ МЕНЮ ====================

    private static boolean handleMainMenu(
            ConsoleMenu menu,
            AuthService authService,
            WalletService walletService,
            FinanceService financeService,
            CategoryService categoryService,
            BudgetConsoleController budgetController,
            StatisticsConsoleController statisticsController,
            DataExchangeConsoleController dataExchangeController,
            TransferConsoleController transferController,
            NotificationConsoleController notificationController
    ) {
        User currentUser = authService.getCurrentUser().orElse(null);

        if (currentUser == null) {
            return true;
        }

        int choice = menu.showMainMenu(currentUser.getLogin());

        switch (choice) {

            case 1 -> {
                Wallet wallet = walletService.getOrCreateWallet(
                        currentUser.getId()
                );

                BigDecimal balance = financeService.getBalance(
                        wallet.getId()
                );

                menu.showWalletOverview(wallet, balance);

                notificationController.showNotificationsIfAny(
                        currentUser.getId()
                );
            }

            case 2 -> handleOperationsMenu(
                    menu,
                    currentUser,
                    walletService,
                    financeService,
                    notificationController
            );

            case 3 -> handleCategoriesMenu(
                    menu,
                    currentUser.getId(),
                    categoryService
            );

            case 4 -> {
                budgetController.run(currentUser.getId());

                notificationController.showNotificationsIfAny(
                        currentUser.getId()
                );
            }

            case 5 -> statisticsController.run(currentUser.getId());

            case 6 -> transferController.run(currentUser.getId());

            case 7 -> {
                dataExchangeController.run(currentUser.getId());

                notificationController.showNotificationsIfAny(
                        currentUser.getId()
                );
            }

            case 8 -> notificationController.showNotifications(
                    currentUser.getId()
            );

            case 9 -> menu.showHelp();

            case 10 -> {
                authService.logout();
                menu.showLogoutSuccess();
            }

            case 0 -> {
                return false;
            }
        }

        return true;
    }

    // ==================== УПРАВЛЕНИЕ ОПЕРАЦИЯМИ ====================

    private static void handleOperationsMenu(
            ConsoleMenu menu,
            User currentUser,
            WalletService walletService,
            FinanceService financeService,
            NotificationConsoleController notificationController
    ) {
        Wallet wallet = walletService.getOrCreateWallet(
                currentUser.getId()
        );

        long userId = currentUser.getId();
        long walletId = wallet.getId();

        int choice = menu.showOperationsMenu();

        switch (choice) {

            case 1 -> handleAddOperation(
                    menu,
                    userId,
                    walletId,
                    OperationType.INCOME,
                    financeService,
                    notificationController
            );

            case 2 -> handleAddOperation(
                    menu,
                    userId,
                    walletId,
                    OperationType.EXPENSE,
                    financeService,
                    notificationController
            );

            case 3 -> menu.showOperationHistory(
                    financeService.getOperations(walletId),
                    financeService.getAllCategories(userId)
            );

            case 4 -> handleFilterByCategory(
                    menu,
                    userId,
                    walletId,
                    financeService
            );

            case 5 -> handleFilterByPeriod(
                    menu,
                    userId,
                    walletId,
                    financeService
            );

            case 6 -> handleEditOperation(
                    menu,
                    userId,
                    walletId,
                    financeService,
                    notificationController
            );

            case 7 -> handleDeleteOperation(
                    menu,
                    userId,
                    walletId,
                    financeService,
                    notificationController
            );
        }
    }

    // ==================== ДОБАВЛЕНИЕ ДОХОДА ИЛИ РАСХОДА ====================

    private static void handleAddOperation(
            ConsoleMenu menu,
            long userId,
            long walletId,
            OperationType type,
            FinanceService financeService,
            NotificationConsoleController notificationController
    ) {
        List<Category> categories =
                financeService.getCategories(userId, type);

        if (categories.isEmpty()) {
            menu.showError(
                    "Нет доступных категорий для этой операции."
            );
            return;
        }

        menu.showCategoriesForSelection(categories, type);

        Long categoryId = menu.readCategoryId(categories);

        if (categoryId == null) {
            return;
        }

        BigDecimal amount = menu.readAmount();

        if (amount == null) {
            return;
        }

        try {
            FinancialOperation operation;

            if (type == OperationType.INCOME) {
                operation = financeService.addIncome(
                        walletId,
                        amount,
                        categoryId
                );
            } else {
                operation = financeService.addExpense(
                        walletId,
                        amount,
                        categoryId
                );
            }

            BigDecimal balance = financeService.getBalance(walletId);

            String categoryName =
                    financeService.getCategoryName(userId, categoryId);

            menu.showOperationCreated(
                    operation,
                    categoryName,
                    balance
            );

            notificationController.showNotificationsIfAny(userId);

        } catch (FinanceException |
                 IllegalArgumentException |
                 IllegalStateException e) {

            menu.showError(e.getMessage());
        }
    }

    // ==================== ФИЛЬТРАЦИЯ ПО КАТЕГОРИИ ====================

    private static void handleFilterByCategory(
            ConsoleMenu menu,
            long userId,
            long walletId,
            FinanceService financeService
    ) {
        List<Category> categories =
                financeService.getAllCategories(userId);

        if (categories.isEmpty()) {
            menu.showError("Категории отсутствуют.");
            return;
        }

        menu.showAllCategoriesForSelection(categories);

        Long categoryId = menu.readCategoryId(categories);

        if (categoryId == null) {
            return;
        }

        try {
            List<FinancialOperation> operations =
                    financeService.getOperationsByCategory(
                            walletId,
                            categoryId
                    );

            menu.showOperationHistory(
                    operations,
                    categories
            );

        } catch (FinanceException |
                 IllegalArgumentException |
                 IllegalStateException e) {

            menu.showError(e.getMessage());
        }
    }

    // ==================== ФИЛЬТРАЦИЯ ПО ПЕРИОДУ ====================

    private static void handleFilterByPeriod(
            ConsoleMenu menu,
            long userId,
            long walletId,
            FinanceService financeService
    ) {
        menu.showInformation(
                "Введите даты периода в формате ДД.ММ.ГГГГ. " +
                        "Для отмены введите 0."
        );

        LocalDate from = menu.readDate("Начальная дата: ");

        if (from == null) {
            return;
        }

        LocalDate to = menu.readDate("Конечная дата: ");

        if (to == null) {
            return;
        }

        try {
            List<FinancialOperation> operations =
                    financeService.getOperationsBetween(
                            walletId,
                            from,
                            to
                    );

            menu.showFilterPeriod(from, to);

            menu.showOperationHistory(
                    operations,
                    financeService.getAllCategories(userId)
            );

        } catch (FinanceException |
                 IllegalArgumentException |
                 IllegalStateException e) {

            menu.showError(e.getMessage());
        }
    }

    // ==================== РЕДАКТИРОВАНИЕ ОПЕРАЦИИ ====================

    private static void handleEditOperation(
            ConsoleMenu menu,
            long userId,
            long walletId,
            FinanceService financeService,
            NotificationConsoleController notificationController
    ) {
        List<FinancialOperation> operations =
                financeService.getOperations(walletId);

        if (operations.isEmpty()) {
            menu.showInformation(
                    "Нет операций для редактирования."
            );
            return;
        }

        menu.showOperationHistory(
                operations,
                financeService.getAllCategories(userId)
        );

        Long operationId = menu.readPositiveLong(
                "Введите номер операции для редактирования (0 - отмена): "
        );

        if (operationId == null) {
            return;
        }

        try {
            FinancialOperation oldOperation =
                    financeService.getOperation(
                            walletId,
                            operationId
                    );

            menu.showOperationDetails(
                    oldOperation,
                    financeService.getCategoryName(
                            userId,
                            oldOperation.getCategoryId()
                    )
            );

            int editChoice = menu.showEditOperationMenu();

            if (editChoice == 0) {
                return;
            }

            BigDecimal newAmount = oldOperation.getAmount();
            long newCategoryId = oldOperation.getCategoryId();

            // Изменение суммы.
            if (editChoice == 1 || editChoice == 3) {
                BigDecimal amount = menu.readAmount();

                if (amount == null) {
                    return;
                }

                newAmount = amount;
            }

            // Изменение категории.
            if (editChoice == 2 || editChoice == 3) {

                List<Category> categories =
                        financeService.getCategories(
                                userId,
                                oldOperation.getType()
                        );

                menu.showCategoriesForSelection(
                        categories,
                        oldOperation.getType()
                );

                Long categoryId = menu.readCategoryId(categories);

                if (categoryId == null) {
                    return;
                }

                newCategoryId = categoryId;
            }

            FinancialOperation updatedOperation =
                    financeService.updateOperation(
                            walletId,
                            operationId,
                            newAmount,
                            newCategoryId
                    );

            BigDecimal balance = financeService.getBalance(walletId);

            menu.showOperationUpdated(
                    updatedOperation,
                    financeService.getCategoryName(
                            userId,
                            newCategoryId
                    ),
                    balance
            );

            notificationController.showNotificationsIfAny(userId);

        } catch (FinanceException |
                 IllegalArgumentException |
                 IllegalStateException e) {

            menu.showError(e.getMessage());
        }
    }

    // ==================== УДАЛЕНИЕ ОПЕРАЦИИ ====================

    private static void handleDeleteOperation(
            ConsoleMenu menu,
            long userId,
            long walletId,
            FinanceService financeService,
            NotificationConsoleController notificationController
    ) {
        List<FinancialOperation> operations =
                financeService.getOperations(walletId);

        if (operations.isEmpty()) {
            menu.showInformation(
                    "Нет операций для удаления."
            );
            return;
        }

        menu.showOperationHistory(
                operations,
                financeService.getAllCategories(userId)
        );

        Long operationId = menu.readPositiveLong(
                "Введите номер операции для удаления (0 - отмена): "
        );

        if (operationId == null) {
            return;
        }

        try {
            FinancialOperation operation =
                    financeService.getOperation(
                            walletId,
                            operationId
                    );

            menu.showOperationDetails(
                    operation,
                    financeService.getCategoryName(
                            userId,
                            operation.getCategoryId()
                    )
            );

            boolean confirmed = menu.readConfirmation(
                    "Вы действительно хотите удалить эту операцию? (да/нет): "
            );

            if (!confirmed) {
                menu.showInformation("Удаление отменено.");
                return;
            }

            FinancialOperation deletedOperation =
                    financeService.deleteOperation(
                            walletId,
                            operationId
                    );

            BigDecimal balance = financeService.getBalance(walletId);

            menu.showOperationDeleted(
                    deletedOperation,
                    balance
            );

            notificationController.showNotificationsIfAny(userId);

        } catch (FinanceException |
                 IllegalArgumentException |
                 IllegalStateException e) {

            menu.showError(e.getMessage());
        }
    }

    // ==================== УПРАВЛЕНИЕ КАТЕГОРИЯМИ ====================

    private static void handleCategoriesMenu(
            ConsoleMenu menu,
            long userId,
            CategoryService categoryService
    ) {
        int choice = menu.showCategoriesMenu();

        switch (choice) {

            case 1 -> menu.showCategoryList(
                    categoryService.getCategoriesForUser(
                            userId,
                            OperationType.INCOME
                    ),
                    "КАТЕГОРИИ ДОХОДОВ"
            );

            case 2 -> menu.showCategoryList(
                    categoryService.getCategoriesForUser(
                            userId,
                            OperationType.EXPENSE
                    ),
                    "КАТЕГОРИИ РАСХОДОВ"
            );

            case 3 -> handleCreateCategory(
                    menu,
                    userId,
                    categoryService
            );

            case 4 -> handleRenameCategory(
                    menu,
                    userId,
                    categoryService
            );

            case 5 -> handleDeleteCategory(
                    menu,
                    userId,
                    categoryService
            );
        }
    }

    // ==================== СОЗДАНИЕ КАТЕГОРИИ ====================

    private static void handleCreateCategory(
            ConsoleMenu menu,
            long userId,
            CategoryService categoryService
    ) {
        menu.showInformation("Создание пользовательской категории");

        OperationType type = menu.readOperationType();

        if (type == null) {
            return;
        }

        String name = menu.readCategoryName();

        if (name == null) {
            return;
        }

        try {
            Category category = categoryService.createCategory(
                    userId,
                    name,
                    type
            );

            menu.showCategoryCreated(category);

        } catch (FinanceException |
                 IllegalArgumentException |
                 IllegalStateException e) {

            menu.showError(e.getMessage());
        }
    }

    // ==================== ПЕРЕИМЕНОВАНИЕ КАТЕГОРИИ ====================

    private static void handleRenameCategory(
            ConsoleMenu menu,
            long userId,
            CategoryService categoryService
    ) {
        List<Category> categories =
                categoryService.getOwnedCategories(userId);

        if (categories.isEmpty()) {
            menu.showInformation(
                    "У вас пока нет пользовательских категорий."
            );
            return;
        }

        menu.showCategoryList(
                categories,
                "МОИ КАТЕГОРИИ"
        );

        Long categoryId = menu.readCategoryId(categories);

        if (categoryId == null) {
            return;
        }

        String newName = menu.readCategoryName();

        if (newName == null) {
            return;
        }

        try {
            Category updatedCategory =
                    categoryService.renameCategory(
                            userId,
                            categoryId,
                            newName
                    );

            menu.showCategoryUpdated(updatedCategory);

        } catch (FinanceException |
                 IllegalArgumentException |
                 IllegalStateException e) {

            menu.showError(e.getMessage());
        }
    }

    // ==================== УДАЛЕНИЕ КАТЕГОРИИ ====================

    private static void handleDeleteCategory(
            ConsoleMenu menu,
            long userId,
            CategoryService categoryService
    ) {
        List<Category> categories =
                categoryService.getOwnedCategories(userId);

        if (categories.isEmpty()) {
            menu.showInformation(
                    "У вас пока нет пользовательских категорий."
            );
            return;
        }

        menu.showCategoryList(
                categories,
                "МОИ КАТЕГОРИИ"
        );

        Long categoryId = menu.readCategoryId(categories);

        if (categoryId == null) {
            return;
        }

        boolean confirmed = menu.readConfirmation(
                "Вы действительно хотите удалить категорию? (да/нет): "
        );

        if (!confirmed) {
            menu.showInformation("Удаление категории отменено.");
            return;
        }

        try {
            categoryService.deleteCategory(
                    userId,
                    categoryId
            );

            menu.showCategoryDeleted();

        } catch (FinanceException |
                 IllegalArgumentException |
                 IllegalStateException e) {

            menu.showError(e.getMessage());
        }
    }
}
