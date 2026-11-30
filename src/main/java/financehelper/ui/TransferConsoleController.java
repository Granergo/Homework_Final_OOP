
package financehelper.ui;

import financehelper.service.TransferService;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class TransferConsoleController {

    private final ConsoleMenu menu;
    private final TransferService transferService;
    private final NotificationConsoleController notificationController;

    public TransferConsoleController(
            ConsoleMenu menu,
            TransferService transferService,
            NotificationConsoleController notificationController
    ) {
        if (menu == null
                || transferService == null
                || notificationController == null) {
            throw new IllegalArgumentException(
                    "Параметры контроллера переводов не должны быть пустыми."
            );
        }

        this.menu = menu;
        this.transferService = transferService;
        this.notificationController = notificationController;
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

        TransferService.TransferResult result;

        try {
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

            result = transferService.executeTransfer(prepared);

        } catch (RuntimeException e) {
            menu.showError(
                    "Не удалось выполнить перевод.\n"
                            + "Причина: " + e.getMessage()
            );
            return;
        }

        showResult(result);

        // Проверяем состояние отправителя после перевода.
        notificationController.showNotificationsIfAny(senderUserId);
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
                RoundingMode.HALF_UP
        ).toPlainString() + " ₽";
    }
}
