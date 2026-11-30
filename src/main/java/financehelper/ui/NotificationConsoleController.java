package financehelper.ui;

import financehelper.service.NotificationService;
import financehelper.service.NotificationService.Notification;

import java.util.List;

public class NotificationConsoleController {

    private final ConsoleMenu menu;
    private final NotificationService notificationService;

    public NotificationConsoleController(
            ConsoleMenu menu,
            NotificationService notificationService
    ) {
        if (menu == null || notificationService == null) {
            throw new IllegalArgumentException(
                    "Параметры контроллера уведомлений не должны быть пустыми."
            );
        }

        this.menu = menu;
        this.notificationService = notificationService;
    }

    // ==================== ПРОВЕРКА УВЕДОМЛЕНИЙ ====================

    /**
     * Показывает уведомления, только если они существуют.
     *
     * Используется после изменения финансовых данных,
     * чтобы не выводить пустые сообщения.
     */
    public void showNotificationsIfAny(long userId) {
        List<Notification> notifications = loadNotifications(userId);

        if (notifications == null || notifications.isEmpty()) {
            return;
        }

        displayNotifications(notifications);
    }

    /**
     * Принудительный просмотр уведомлений из главного меню.
     */
    public void showNotifications(long userId) {
        List<Notification> notifications = loadNotifications(userId);

        if (notifications == null) {
            return;
        }

        if (notifications.isEmpty()) {
            menu.showInformation("Активных уведомлений нет.");
            return;
        }

        displayNotifications(notifications);
    }

    // ==================== ЗАГРУЗКА ====================

    private List<Notification> loadNotifications(long userId) {
        try {
            return notificationService.getCurrentNotifications(userId);

        } catch (RuntimeException e) {
            menu.showError(
                    "Не удалось проверить уведомления.\n"
                            + "Причина: " + e.getMessage()
            );

            return null;
        }
    }

    // ==================== ОТОБРАЖЕНИЕ ====================

    private void displayNotifications(
            List<Notification> notifications
    ) {
        StringBuilder message = new StringBuilder();

        message.append("АКТИВНЫЕ УВЕДОМЛЕНИЯ\n");
        message.append("----------------------------------------\n");

        for (int i = 0; i < notifications.size(); i++) {
            Notification notification = notifications.get(i);

            message.append(i + 1)
                    .append(". [")
                    .append(notification.severity().displayName())
                    .append("] ")
                    .append(notification.title())
                    .append("\n")
                    .append("   ")
                    .append(notification.message())
                    .append("\n");

            if (i < notifications.size() - 1) {
                message.append("\n");
            }
        }

        message.append("----------------------------------------");

        menu.showInformation(message.toString());
    }
}