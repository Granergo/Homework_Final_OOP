package financehelper.ui;

import financehelper.service.TransferService;

import java.math.BigDecimal;

public class TransferConsoleController {

    private final ConsoleMenu menu;
    private final TransferService transferService;

    public TransferConsoleController(
            ConsoleMenu menu,
            TransferService transferService
    ) {
        if (menu == null || transferService == null) {
            throw new IllegalArgumentException(
                    "Параметры контроллера переводов не должны быть пустыми."
            );
        }

        this.menu = menu;
        this.transferService = transferService;
    }

    // ==================== ОСНОВНОЙ ПРОЦЕСС ПЕРЕВОДА ====================

    public void run(long senderUserId) {

        menu.showInformation(
                "ПЕРЕВОД МЕЖДУ ПОЛЬЗОВАТЕЛЯМИ\n"
                        + "Для отмены ввода логина введите 0."
        );

        String recipientLogin = menu.readLogin();

        if (recipientLogin == null
                || recipientLogin.equals("0")) {
            menu.showInformation("Перевод отменён.");
            return;
        }

        BigDecimal amount = menu.readAmount();

        if (amount == null) {
            menu.showInformation("Перевод отменён.");
            return;
        }

        try {
            // Первый этап: проверка и подготовка.
            // Финансовые операции ещё не создаются.
            TransferService.PreparedTransfer prepared =
                    transferService.prepareTransfer(
                            senderUserId,
                            recipientLogin,
                            amount
                    );

            showPreview(prepared.preview());

            boolean confirmed = menu.readConfirmation(
                    "Выполнить этот перевод? (да/нет): "
            );

            if (!confirmed) {
                menu.showInformation(
                        "Перевод отменён. Балансы не изменены."
                );
                return;
            }

            // Второй этап: фактическое выполнение.
            TransferService.TransferResult result =
                    transferService.executeTransfer(prepared);

            showResult(result);

        } catch (RuntimeException e) {
            menu.showError(
                    "Не удалось выполнить перевод.\n"
                            + "Балансы не должны быть изменены.\n"
                            + "Причина: " + e.getMessage()
            );
        }
    }

    // ==================== ПРЕДВАРИТЕЛЬНЫЙ ПРОСМОТР ====================

    private void showPreview(
            TransferService.TransferPreview preview
    ) {
        menu.showInformation(
                "ПРЕДВАРИТЕЛЬНЫЙ ПРОСМОТР ПЕРЕВОДА\n"
                        + "----------------------------------------\n"
                        + "Отправитель: " + preview.senderLogin() + "\n"
                        + "Получатель: " + preview.recipientLogin() + "\n"
                        + "Сумма: " + formatAmount(preview.amount()) + "\n"
                        + "----------------------------------------\n"
                        + "Баланс отправителя до перевода: "
                        + formatAmount(preview.senderBalanceBefore()) + "\n"
                        + "Баланс получателя до перевода: "
                        + formatAmount(preview.recipientBalanceBefore()) + "\n"
                        + "----------------------------------------"
        );
    }

    // ==================== РЕЗУЛЬТАТ ПЕРЕВОДА ====================

    private void showResult(
            TransferService.TransferResult result
    ) {
        menu.showInformation(
                "ПЕРЕВОД УСПЕШНО ВЫПОЛНЕН\n"
                        + "----------------------------------------\n"
                        + "Отправитель: " + result.senderLogin() + "\n"
                        + "Получатель: " + result.recipientLogin() + "\n"
                        + "Сумма: " + formatAmount(result.amount()) + "\n"
                        + "Время: " + result.transferredAt() + "\n"
                        + "----------------------------------------\n"
                        + "Операция отправителя №"
                        + result.senderOperationId() + "\n"
                        + "Операция получателя №"
                        + result.recipientOperationId() + "\n"
                        + "----------------------------------------\n"
                        + "Остаток отправителя: "
                        + formatAmount(result.senderBalanceAfter()) + "\n"
                        + "Баланс получателя: "
                        + formatAmount(result.recipientBalanceAfter()) + "\n"
                        + "----------------------------------------\n"
                        + "Операции доступны в обычной истории "
                        + "обоих пользователей."
        );
    }

    // ==================== ФОРМАТИРОВАНИЕ ====================

    private String formatAmount(BigDecimal amount) {
        return amount.setScale(
                2,
                java.math.RoundingMode.HALF_UP
        ).toPlainString() + " ₽";
    }
}