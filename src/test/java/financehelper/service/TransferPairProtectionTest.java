
package financehelper.service;

import financehelper.exception.FinanceException;
import financehelper.model.FinancialOperation;
import financehelper.model.OperationType;
import financehelper.model.Wallet;
import financehelper.repository.memory.InMemoryBudgetRepository;
import financehelper.repository.memory.InMemoryCategoryRepository;
import financehelper.repository.memory.InMemoryFinancialOperationRepository;
import financehelper.repository.memory.InMemoryWalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertThrows;

class TransferPairProtectionTest {

    private InMemoryWalletRepository walletRepository;
    private InMemoryFinancialOperationRepository operationRepository;
    private InMemoryCategoryRepository categoryRepository;

    private FinanceService financeService;

    private static final long TRANSFER_ID = 500;

    @BeforeEach
    void setUp() {
        walletRepository = new InMemoryWalletRepository();
        operationRepository = new InMemoryFinancialOperationRepository();
        categoryRepository = new InMemoryCategoryRepository();

        new CategoryService(
                categoryRepository,
                operationRepository,
                new InMemoryBudgetRepository()
        );

        walletRepository.save(
                new Wallet(1, 100, LocalDateTime.now())
        );

        walletRepository.save(
                new Wallet(2, 200, LocalDateTime.now())
        );

        financeService = new FinanceService(
                walletRepository,
                operationRepository,
                categoryRepository
        );

        saveTransferPair();
    }

    // ==================== ЗАЩИТА FINANCE SERVICE ====================

    @Test
    void financeServiceShouldRejectEditingTransferOperation() {
        assertThrows(
                FinanceException.class,
                () -> financeService.updateOperation(
                        1,
                        1001,
                        new BigDecimal("90.00"),
                        8
                )
        );
    }

    @Test
    void financeServiceShouldRejectDeletingTransferOperation() {
        assertThrows(
                FinanceException.class,
                () -> financeService.deleteOperation(
                        1,
                        1001
                )
        );
    }

    // ==================== ЗАЩИТА РЕПОЗИТОРИЯ ====================

    @Test
    void repositoryShouldRejectDirectUpdateOfTransferOperation() {
        FinancialOperation modifiedOperation =
                new FinancialOperation(
                        1001,
                        1,
                        LocalDateTime.now(),
                        new BigDecimal("90.00"),
                        OperationType.EXPENSE,
                        8
                );

        assertThrows(
                IllegalStateException.class,
                () -> operationRepository.update(modifiedOperation)
        );
    }

    @Test
    void repositoryShouldRejectDirectDeletionOfTransferOperation() {
        assertThrows(
                IllegalStateException.class,
                () -> operationRepository.deleteById(1001)
        );
    }

    @Test
    void repositoryShouldRejectSavingTransferOperationIndividually() {
        FinancialOperation operation = new FinancialOperation(
                2001,
                1,
                LocalDateTime.now(),
                new BigDecimal("50.00"),
                OperationType.EXPENSE,
                8,
                700
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> operationRepository.save(operation)
        );
    }

    @Test
    void repositoryShouldRejectReusingTransferId() {
        LocalDateTime secondTransferTime = LocalDateTime.now();

        FinancialOperation secondExpense = new FinancialOperation(
                3001,
                1,
                secondTransferTime,
                new BigDecimal("25.00"),
                OperationType.EXPENSE,
                8,
                TRANSFER_ID
        );

        FinancialOperation secondIncome = new FinancialOperation(
                3002,
                2,
                secondTransferTime,
                new BigDecimal("25.00"),
                OperationType.INCOME,
                7,
                TRANSFER_ID
        );

        assertThrows(
                IllegalStateException.class,
                () -> operationRepository.saveTransferPair(
                        secondExpense,
                        secondIncome
                )
        );
    }

    // ==================== ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ====================

    private void saveTransferPair() {
        LocalDateTime transferTime =
                LocalDateTime.of(2026, 11, 30, 12, 0);

        FinancialOperation expense = new FinancialOperation(
                1001,
                1,
                transferTime,
                new BigDecimal("100.00"),
                OperationType.EXPENSE,
                8,
                TRANSFER_ID
        );

        FinancialOperation income = new FinancialOperation(
                1002,
                2,
                transferTime,
                new BigDecimal("100.00"),
                OperationType.INCOME,
                7,
                TRANSFER_ID
        );

        operationRepository.saveTransferPair(
                expense,
                income
        );
    }
}
