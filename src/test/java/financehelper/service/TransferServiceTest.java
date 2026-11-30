
package financehelper.service;

import financehelper.exception.FinanceException;
import financehelper.model.FinancialOperation;
import financehelper.model.OperationType;
import financehelper.model.User;
import financehelper.repository.FinancialOperationRepository;
import financehelper.repository.memory.InMemoryBudgetRepository;
import financehelper.repository.memory.InMemoryCategoryRepository;
import financehelper.repository.memory.InMemoryFinancialOperationRepository;
import financehelper.repository.memory.InMemoryUserRepository;
import financehelper.repository.memory.InMemoryWalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransferServiceTest {

    private InMemoryUserRepository userRepository;
    private InMemoryWalletRepository walletRepository;
    private InMemoryFinancialOperationRepository operationRepository;
    private InMemoryCategoryRepository categoryRepository;

    private WalletService walletService;
    private FinanceService financeService;
    private TransferService transferService;

    @BeforeEach
    void setUp() {
        userRepository = new InMemoryUserRepository();
        walletRepository = new InMemoryWalletRepository();
        operationRepository = new InMemoryFinancialOperationRepository();
        categoryRepository = new InMemoryCategoryRepository();

        userRepository.save(createUser(1, "alice"));
        userRepository.save(createUser(2, "bob"));

        walletService = new WalletService(walletRepository);

        walletService.createWallet(1);
        walletService.createWallet(2);

        new CategoryService(
                categoryRepository,
                operationRepository,
                new InMemoryBudgetRepository()
        );

        financeService = new FinanceService(
                walletRepository,
                operationRepository,
                categoryRepository
        );

        transferService = new TransferService(
                userRepository,
                walletService,
                financeService,
                categoryRepository
        );

        // Начальный баланс отправителя: 1000 рублей.
        financeService.addIncome(
                1,
                new BigDecimal("1000.00"),
                5
        );
    }

    // ==================== УСПЕШНЫЙ ПЕРЕВОД ====================

    @Test
    void transferShouldCreatePairedOperationsAndUpdateBalances() {
        TransferService.PreparedTransfer prepared =
                transferService.prepareTransfer(
                        1,
                        "bob",
                        new BigDecimal("250.00")
                );

        TransferService.TransferResult result =
                transferService.executeTransfer(prepared);

        assertEquals(
                new BigDecimal("750.00"),
                financeService.getBalance(
                        walletService.findByOwnerUserId(1)
                                .orElseThrow()
                                .getId()
                )
        );

        assertEquals(
                new BigDecimal("250.00"),
                financeService.getBalance(
                        walletService.findByOwnerUserId(2)
                                .orElseThrow()
                                .getId()
                )
        );

        assertEquals(
                "alice",
                result.senderLogin()
        );

        assertEquals(
                "bob",
                result.recipientLogin()
        );

        assertEquals(
                new BigDecimal("250.00"),
                result.amount()
        );

        List<FinancialOperation> senderOperations =
                financeService.getOperations(
                        walletService.findByOwnerUserId(1)
                                .orElseThrow()
                                .getId()
                );

        List<FinancialOperation> recipientOperations =
                financeService.getOperations(
                        walletService.findByOwnerUserId(2)
                                .orElseThrow()
                                .getId()
                );

        assertEquals(2, senderOperations.size());
        assertEquals(1, recipientOperations.size());

        FinancialOperation expense = senderOperations.stream()
                .filter(operation ->
                        operation.getType() == OperationType.EXPENSE
                )
                .findFirst()
                .orElseThrow();

        FinancialOperation income = recipientOperations.get(0);

        assertEquals(OperationType.EXPENSE, expense.getType());
        assertEquals(OperationType.INCOME, income.getType());

        assertEquals(
                new BigDecimal("250.00"),
                expense.getAmount()
        );

        assertEquals(
                expense.getAmount(),
                income.getAmount()
        );

        assertEquals(
                expense.getCreatedAt(),
                income.getCreatedAt()
        );

        assertEquals(
                result.senderOperationId(),
                expense.getId()
        );

        assertEquals(
                result.recipientOperationId(),
                income.getId()
        );

        assertEquals(
                8L,
                expense.getCategoryId()
        );

        assertEquals(
                7L,
                income.getCategoryId()
        );

        // Обе операции должны иметь общий идентификатор перевода.
        assertTrue(expense.isTransfer());
        assertTrue(income.isTransfer());

        assertTrue(expense.getTransferId() > 0);

        assertEquals(
                expense.getTransferId(),
                income.getTransferId()
        );
    }

    // ==================== ПРЕДВАРИТЕЛЬНЫЙ ПРОСМОТР ====================

    @Test
    void prepareTransferShouldNotModifyRepositories() {
        TransferService.PreparedTransfer prepared =
                transferService.prepareTransfer(
                        1,
                        "bob",
                        new BigDecimal("300.00")
                );

        assertEquals(
                "alice",
                prepared.preview().senderLogin()
        );

        assertEquals(
                "bob",
                prepared.preview().recipientLogin()
        );

        assertEquals(
                new BigDecimal("300.00"),
                prepared.preview().amount()
        );

        assertEquals(
                new BigDecimal("1000.00"),
                financeService.getBalance(1)
        );

        assertEquals(
                BigDecimal.ZERO,
                financeService.getBalance(2)
        );

        // В репозитории осталась только исходная операция дохода.
        assertEquals(1, operationRepository.findAll().size());
    }

    // ==================== ПРОВЕРКА ПОЛУЧАТЕЛЯ ====================

    @Test
    void prepareTransferShouldRejectUnknownRecipient() {
        assertThrows(
                FinanceException.class,
                () -> transferService.prepareTransfer(
                        1,
                        "unknown_user",
                        new BigDecimal("100.00")
                )
        );

        assertEquals(1, operationRepository.findAll().size());
    }

    @Test
    void prepareTransferShouldRejectSelfTransfer() {
        assertThrows(
                FinanceException.class,
                () -> transferService.prepareTransfer(
                        1,
                        "ALICE",
                        new BigDecimal("100.00")
                )
        );

        assertEquals(1, operationRepository.findAll().size());
    }

    @Test
    void prepareTransferShouldRejectRecipientWithoutWallet() {
        userRepository.save(
                createUser(3, "charlie")
        );

        assertThrows(
                FinanceException.class,
                () -> transferService.prepareTransfer(
                        1,
                        "charlie",
                        new BigDecimal("100.00")
                )
        );

        assertEquals(1, operationRepository.findAll().size());
    }

    // ==================== ПРОВЕРКА БАЛАНСА ====================

    @Test
    void prepareTransferShouldRejectInsufficientBalance() {
        assertThrows(
                FinanceException.class,
                () -> transferService.prepareTransfer(
                        1,
                        "bob",
                        new BigDecimal("1000.01")
                )
        );

        assertEquals(
                new BigDecimal("1000.00"),
                financeService.getBalance(1)
        );

        assertEquals(
                BigDecimal.ZERO,
                financeService.getBalance(2)
        );

        assertEquals(1, operationRepository.findAll().size());
    }

    @Test
    void prepareTransferShouldRejectAmountWithMoreThanTwoDecimalPlaces() {
        assertThrows(
                FinanceException.class,
                () -> transferService.prepareTransfer(
                        1,
                        "bob",
                        new BigDecimal("10.001")
                )
        );

        assertEquals(1, operationRepository.findAll().size());
    }

    @Test
    void executeTransferShouldRecheckBalanceAfterPreview() {
        TransferService.PreparedTransfer prepared =
                transferService.prepareTransfer(
                        1,
                        "bob",
                        new BigDecimal("900.00")
                );

        // После предварительного просмотра баланс уменьшается.
        financeService.addExpense(
                1,
                new BigDecimal("200.00"),
                1
        );

        assertThrows(
                FinanceException.class,
                () -> transferService.executeTransfer(prepared)
        );

        assertEquals(
                new BigDecimal("800.00"),
                financeService.getBalance(1)
        );

        assertEquals(
                BigDecimal.ZERO,
                financeService.getBalance(2)
        );

        // Существуют только первоначальный доход и новый расход.
        // Ни одна часть перевода не была сохранена.
        assertEquals(2, operationRepository.findAll().size());
    }

    // ==================== АТОМАРНОСТЬ РЕПОЗИТОРИЯ ====================

    @Test
    void repositoryShouldNotSaveFirstOperationWhenSecondIdAlreadyExists() {
        FinancialOperation expense = new FinancialOperation(
                2,
                1,
                java.time.LocalDateTime.now(),
                new BigDecimal("100.00"),
                OperationType.EXPENSE,
                8,
                77L
        );

        // ID 1 уже занят первоначальной операцией.
        FinancialOperation income = new FinancialOperation(
                1,
                2,
                expense.getCreatedAt(),
                new BigDecimal("100.00"),
                OperationType.INCOME,
                7,
                77L
        );

        assertThrows(
                IllegalStateException.class,
                () -> operationRepository.saveTransferPair(
                        expense,
                        income
                )
        );

        assertFalse(
                operationRepository.findById(2).isPresent()
        );

        assertTrue(
                operationRepository.findById(1).isPresent()
        );

        assertEquals(1, operationRepository.findAll().size());
    }

    @Test
    void transferShouldNotChangeBalancesWhenAtomicSaveFails() {
        FailingTransferRepository failingRepository =
                new FailingTransferRepository(operationRepository);

        FinanceService failingFinanceService =
                new FinanceService(
                        walletRepository,
                        failingRepository,
                        categoryRepository
                );

        TransferService failingTransferService =
                new TransferService(
                        userRepository,
                        walletService,
                        failingFinanceService,
                        categoryRepository
                );

        TransferService.PreparedTransfer prepared =
                failingTransferService.prepareTransfer(
                        1,
                        "bob",
                        new BigDecimal("100.00")
                );

        assertThrows(
                IllegalStateException.class,
                () -> failingTransferService.executeTransfer(prepared)
        );

        assertEquals(
                new BigDecimal("1000.00"),
                financeService.getBalance(1)
        );

        assertEquals(
                BigDecimal.ZERO,
                financeService.getBalance(2)
        );

        assertEquals(1, operationRepository.findAll().size());
    }

    // ==================== ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ====================

    private User createUser(long id, String login) {
        return new User(
                id,
                login,
                new byte[]{1, 2, 3},
                new byte[]{4, 5, 6}
        );
    }

    /**
     * Тестовый репозиторий, имитирующий отказ при сохранении пары.
     *
     * Обычные операции делегируются настоящему репозиторию.
     * Атомарный перевод намеренно завершается ошибкой
     * до изменения хранилища.
     */
    private static class FailingTransferRepository
            implements FinancialOperationRepository {

        private final FinancialOperationRepository delegate;

        private FailingTransferRepository(
                FinancialOperationRepository delegate
        ) {
            this.delegate = delegate;
        }

        @Override
        public void save(FinancialOperation operation) {
            delegate.save(operation);
        }

        @Override
        public void saveTransferPair(
                FinancialOperation expense,
                FinancialOperation income
        ) {
            throw new IllegalStateException(
                    "Имитирован отказ сохранения пары операций."
            );
        }

        @Override
        public void update(FinancialOperation operation) {
            delegate.update(operation);
        }

        @Override
        public boolean deleteById(long id) {
            return delegate.deleteById(id);
        }

        @Override
        public Optional<FinancialOperation> findById(long id) {
            return delegate.findById(id);
        }

        @Override
        public List<FinancialOperation> findByWalletId(long walletId) {
            return delegate.findByWalletId(walletId);
        }

        @Override
        public boolean existsByCategoryId(long categoryId) {
            return delegate.existsByCategoryId(categoryId);
        }

        @Override
        public List<FinancialOperation> findAll() {
            return delegate.findAll();
        }
    }
}
