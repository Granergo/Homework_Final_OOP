package financehelper.service;

import financehelper.exception.FinanceException;
import financehelper.model.Category;
import financehelper.model.OperationType;
import financehelper.model.User;
import financehelper.model.Wallet;
import financehelper.repository.CategoryRepository;
import financehelper.repository.UserRepository;

import java.math.BigDecimal;
import java.util.Objects;

public class TransferService {

    private static final String EXPENSE_CATEGORY_NAME =
            "Прочие расходы";

    private static final String INCOME_CATEGORY_NAME =
            "Прочие доходы";

    private final UserRepository userRepository;
    private final WalletService walletService;
    private final FinanceService financeService;
    private final CategoryRepository categoryRepository;

    public TransferService(
            UserRepository userRepository,
            WalletService walletService,
            FinanceService financeService,
            CategoryRepository categoryRepository
    ) {
        if (userRepository == null
                || walletService == null
                || financeService == null
                || categoryRepository == null) {
            throw new IllegalArgumentException(
                    "Сервисы и репозитории переводов не должны быть пустыми."
            );
        }

        this.userRepository = userRepository;
        this.walletService = walletService;
        this.financeService = financeService;
        this.categoryRepository = categoryRepository;
    }

    // ==================== ПОДГОТОВКА ПЕРЕВОДА ====================

    /**
     * Проверяет возможность перевода и формирует предварительный просмотр.
     *
     * На этом этапе финансовые операции не создаются.
     */
    public synchronized PreparedTransfer prepareTransfer(
            long senderUserId,
            String recipientLogin,
            BigDecimal amount
    ) {
        validateUserId(senderUserId);
        validateAmount(amount);

        if (recipientLogin == null || recipientLogin.isBlank()) {
            throw new FinanceException(
                    "Введите логин получателя."
            );
        }

        User sender = findUserById(senderUserId);

        User recipient = userRepository.findByLogin(
                        recipientLogin.trim()
                )
                .orElseThrow(() -> new FinanceException(
                        "Пользователь с указанным логином не найден."
                ));

        if (sender.getId() == recipient.getId()) {
            throw new FinanceException(
                    "Нельзя выполнить перевод самому себе."
            );
        }

        Wallet senderWallet = findWallet(sender.getId());
        Wallet recipientWallet = findWallet(recipient.getId());

        Category expenseCategory = findSystemCategory(
                OperationType.EXPENSE,
                EXPENSE_CATEGORY_NAME
        );

        Category incomeCategory = findSystemCategory(
                OperationType.INCOME,
                INCOME_CATEGORY_NAME
        );

        BigDecimal senderBalance =
                financeService.getBalance(senderWallet.getId());

        BigDecimal recipientBalance =
                financeService.getBalance(recipientWallet.getId());

        if (senderBalance.compareTo(amount) < 0) {
            throw new FinanceException(
                    "Недостаточно средств для выполнения перевода. "
                            + "Доступно: " + senderBalance.toPlainString()
                            + ", требуется: " + amount.toPlainString()
            );
        }

        TransferPreview preview = new TransferPreview(
                sender.getLogin(),
                recipient.getLogin(),
                amount,
                senderBalance,
                recipientBalance
        );

        return new PreparedTransfer(
                sender.getId(),
                recipient.getId(),
                senderWallet.getId(),
                recipientWallet.getId(),
                expenseCategory.getId(),
                incomeCategory.getId(),
                amount,
                preview
        );
    }

    // ==================== ВЫПОЛНЕНИЕ ПЕРЕВОДА ====================

    /**
     * Выполняет ранее подготовленный перевод.
     *
     * Повторно проверяет существование пользователей и кошельков.
     * Достаточность средств проверяется внутри FinanceService
     * непосредственно перед атомарным сохранением операций.
     */
    public synchronized TransferResult executeTransfer(
            PreparedTransfer preparedTransfer
    ) {
        if (preparedTransfer == null) {
            throw new FinanceException(
                    "Данные подготовленного перевода отсутствуют."
            );
        }

        User sender = findUserById(
                preparedTransfer.senderUserId
        );

        User recipient = findUserById(
                preparedTransfer.recipientUserId
        );

        if (sender.getId() == recipient.getId()) {
            throw new FinanceException(
                    "Нельзя выполнить перевод самому себе."
            );
        }

        Wallet senderWallet = findWallet(sender.getId());
        Wallet recipientWallet = findWallet(recipient.getId());

        // Проверяем, что кошельки не изменились после предварительного просмотра.
        if (senderWallet.getId() != preparedTransfer.senderWalletId
                || recipientWallet.getId()
                != preparedTransfer.recipientWalletId) {
            throw new FinanceException(
                    "Данные кошельков изменились. "
                            + "Подготовьте перевод повторно."
            );
        }

        FinanceService.TransferOperations operations =
                financeService.createTransferOperations(
                        senderWallet.getId(),
                        recipientWallet.getId(),
                        preparedTransfer.amount,
                        preparedTransfer.expenseCategoryId,
                        preparedTransfer.incomeCategoryId
                );

        BigDecimal senderBalanceAfter =
                financeService.getBalance(senderWallet.getId());

        BigDecimal recipientBalanceAfter =
                financeService.getBalance(recipientWallet.getId());

        return new TransferResult(
                sender.getLogin(),
                recipient.getLogin(),
                preparedTransfer.amount,
                operations.expense().getCreatedAt(),
                operations.expense().getId(),
                operations.income().getId(),
                senderBalanceAfter,
                recipientBalanceAfter
        );
    }

    // ==================== ПОЛЬЗОВАТЕЛИ ====================

    private User findUserById(long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new FinanceException(
                        "Пользователь не найден."
                ));
    }

    private void validateUserId(long userId) {
        if (userId <= 0) {
            throw new FinanceException(
                    "Некорректный идентификатор отправителя."
            );
        }
    }

    // ==================== КОШЕЛЬКИ ====================

    private Wallet findWallet(long userId) {
        return walletService.findByOwnerUserId(userId)
                .orElseThrow(() -> new FinanceException(
                        "У пользователя с ID " + userId
                                + " отсутствует кошелёк."
                ));
    }

    // ==================== СИСТЕМНЫЕ КАТЕГОРИИ ====================

    private Category findSystemCategory(
            OperationType type,
            String categoryName
    ) {
        return categoryRepository.findByType(type)
                .stream()
                .filter(Category::isSystemCategory)
                .filter(category ->
                        category.getName().equalsIgnoreCase(categoryName)
                )
                .findFirst()
                .orElseThrow(() -> new FinanceException(
                        "Не найдена системная категория \""
                                + categoryName + "\"."
                ));
    }

    // ==================== ПРОВЕРКА СУММЫ ====================

    private void validateAmount(BigDecimal amount) {
        if (amount == null
                || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new FinanceException(
                    "Сумма перевода должна быть больше нуля."
            );
        }

        if (amount.stripTrailingZeros().scale() > 2) {
            throw new FinanceException(
                    "Сумма перевода не может содержать "
                            + "более двух знаков после запятой."
            );
        }
    }

    // ==================== РЕЗУЛЬТАТЫ ====================

    public record TransferPreview(
            String senderLogin,
            String recipientLogin,
            BigDecimal amount,
            BigDecimal senderBalanceBefore,
            BigDecimal recipientBalanceBefore
    ) {
    }

    public record TransferResult(
            String senderLogin,
            String recipientLogin,
            BigDecimal amount,
            java.time.LocalDateTime transferredAt,
            long senderOperationId,
            long recipientOperationId,
            BigDecimal senderBalanceAfter,
            BigDecimal recipientBalanceAfter
    ) {
    }

    /**
     * Неизменяемый объект подготовленного перевода.
     *
     * Его конструктор закрыт, поэтому создать такой объект
     * можно только через prepareTransfer().
     */
    public static final class PreparedTransfer {

        private final long senderUserId;
        private final long recipientUserId;

        private final long senderWalletId;
        private final long recipientWalletId;

        private final long expenseCategoryId;
        private final long incomeCategoryId;

        private final BigDecimal amount;

        private final TransferPreview preview;

        private PreparedTransfer(
                long senderUserId,
                long recipientUserId,
                long senderWalletId,
                long recipientWalletId,
                long expenseCategoryId,
                long incomeCategoryId,
                BigDecimal amount,
                TransferPreview preview
        ) {
            this.senderUserId = senderUserId;
            this.recipientUserId = recipientUserId;
            this.senderWalletId = senderWalletId;
            this.recipientWalletId = recipientWalletId;
            this.expenseCategoryId = expenseCategoryId;
            this.incomeCategoryId = incomeCategoryId;
            this.amount = amount;
            this.preview = preview;
        }

        public TransferPreview preview() {
            return preview;
        }
    }
}