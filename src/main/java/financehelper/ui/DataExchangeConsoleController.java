package financehelper.ui;

import financehelper.service.DataExportService;
import financehelper.service.DataImportService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Scanner;

public class DataExchangeConsoleController {

    private final Scanner scanner;
    private final ConsoleMenu menu;
    private final DataExportService exportService;
    private final DataImportService importService;

    public DataExchangeConsoleController(
            Scanner scanner,
            ConsoleMenu menu,
            DataExportService exportService,
            DataImportService importService
    ) {
        if (scanner == null
                || menu == null
                || exportService == null
                || importService == null) {
            throw new IllegalArgumentException(
                    "Параметры управления импортом и экспортом "
                            + "не должны быть пустыми."
            );
        }

        this.scanner = scanner;
        this.menu = menu;
        this.exportService = exportService;
        this.importService = importService;
    }

    // ==================== ГЛАВНОЕ МЕНЮ ====================

    public void run(long userId) {

        while (true) {

            int choice = menu.showDataMenu();

            switch (choice) {

                case 1 -> handleCsvExport(userId);

                case 2 -> handleJsonExport(userId);

                case 3 -> handleJsonImport(userId);

                case 0 -> {
                    return;
                }
            }
        }
    }

    // ==================== ЭКСПОРТ CSV ====================

    private void handleCsvExport(long userId) {

        Path outputPath = readOutputPath(".csv");

        if (outputPath == null) {
            return;
        }

        try {
            int operationCount =
                    exportService.exportOperationsToCsv(
                            userId,
                            outputPath
                    );

            menu.showInformation(
                    "Экспорт CSV успешно завершён.\n"
                            + "Количество операций: " + operationCount + "\n"
                            + "Файл: " + outputPath
            );

        } catch (IOException | RuntimeException e) {
            menu.showError(
                    "Не удалось экспортировать операции в CSV.\n"
                            + "Причина: " + e.getMessage()
            );
        }
    }

    // ==================== ЭКСПОРТ JSON ====================

    private void handleJsonExport(long userId) {

        Path outputPath = readOutputPath(".json");

        if (outputPath == null) {
            return;
        }

        try {
            DataExportService.ExportSummary summary =
                    exportService.exportUserDataToJson(
                            userId,
                            outputPath
                    );

            menu.showInformation(
                    "Экспорт JSON успешно завершён.\n"
                            + "Категорий: " + summary.categoryCount() + "\n"
                            + "Операций: " + summary.operationCount() + "\n"
                            + "Бюджетов: " + summary.budgetCount() + "\n"
                            + "Файл: " + outputPath
            );

        } catch (IOException | RuntimeException e) {
            menu.showError(
                    "Не удалось экспортировать данные в JSON.\n"
                            + "Причина: " + e.getMessage()
            );
        }
    }

    // ==================== ИМПОРТ JSON ====================

    private void handleJsonImport(long userId) {

        Path sourcePath = readInputPath(".json");

        if (sourcePath == null) {
            return;
        }

        try {
            // Первый этап: проверка и подготовка.
            // Репозитории на этом этапе не изменяются.
            DataImportService.PreparedImport preparedImport =
                    importService.prepareImport(
                            userId,
                            sourcePath
                    );

            showImportPreview(preparedImport.preview());

            boolean confirmed = menu.readConfirmation(
                    "Продолжить импорт этих данных? (да/нет): "
            );

            if (!confirmed) {
                menu.showInformation(
                        "Импорт отменён. Данные приложения не изменены."
                );
                return;
            }

            // Второй этап: фактическое выполнение импорта.
            DataImportService.ImportResult result =
                    importService.importPrepared(preparedImport);

            menu.showInformation(
                    "Импорт успешно завершён.\n"
                            + "Создано категорий: "
                            + result.categoriesCreated() + "\n"
                            + "Импортировано операций: "
                            + result.operationsImported() + "\n"
                            + "Пропущено существующих операций: "
                            + result.operationsSkipped() + "\n"
                            + "Создано бюджетов: "
                            + result.budgetsImported() + "\n"
                            + "Пропущено существующих бюджетов: "
                            + result.budgetsSkipped()
            );

        } catch (IOException | RuntimeException e) {
            menu.showError(
                    "Импорт не выполнен.\n"
                            + "Данные приложения не должны быть изменены.\n"
                            + "Причина: " + e.getMessage()
            );
        }
    }

    // ==================== ПРЕДВАРИТЕЛЬНЫЙ ПРОСМОТР ====================

    private void showImportPreview(
            DataImportService.ImportPreview preview
    ) {
        printHeader("ПРЕДВАРИТЕЛЬНЫЙ ПРОСМОТР ИМПОРТА");

        System.out.println(
                "Дата создания резервной копии: "
                        + preview.exportedAt()
        );

        System.out.println("----------------------------------------");

        System.out.println("КАТЕГОРИИ");

        System.out.println(
                "Будет создано: " + preview.categoriesToCreate()
        );

        System.out.println(
                "Будет сопоставлено: " + preview.categoriesToReuse()
        );

        System.out.println("----------------------------------------");

        System.out.println("ФИНАНСОВЫЕ ОПЕРАЦИИ");

        System.out.println(
                "Будет импортировано: " + preview.operationsToImport()
        );

        System.out.println(
                "Уже существуют: " + preview.operationsAlreadyPresent()
        );

        System.out.println("----------------------------------------");

        System.out.println("БЮДЖЕТЫ");

        System.out.println(
                "Будет импортировано: " + preview.budgetsToImport()
        );

        System.out.println(
                "Уже существуют: " + preview.budgetsAlreadyPresent()
        );

        System.out.println("----------------------------------------");
        System.out.println();
    }

    // ==================== ВВОД ПУТИ ДЛЯ ЭКСПОРТА ====================

    private Path readOutputPath(String extension) {

        while (true) {

            System.out.println();
            System.out.println(
                    "Введите путь для сохранения файла."
            );

            System.out.println(
                    "Расширение " + extension
                            + " будет добавлено автоматически, "
                            + "если оно не указано."
            );

            System.out.print("Путь (0 - отмена): ");

            if (!scanner.hasNextLine()) {
                return null;
            }

            String input = scanner.nextLine().trim();

            if (input.equals("0")) {
                return null;
            }

            if (input.isBlank()) {
                System.out.println(
                        "Ошибка: путь не может быть пустым."
                );
                continue;
            }

            try {
                Path path = Path.of(input)
                        .toAbsolutePath()
                        .normalize();

                if (path.getFileName() == null) {
                    System.out.println(
                            "Ошибка: укажите имя файла."
                    );
                    continue;
                }

                String fileName = path.getFileName().toString();

                if (!fileName.toLowerCase()
                        .endsWith(extension)) {
                    path = path.resolveSibling(
                            fileName + extension
                    );
                }

                if (Files.exists(path)
                        && Files.isDirectory(path)) {
                    System.out.println(
                            "Ошибка: указанный путь является каталогом."
                    );
                    continue;
                }

                if (Files.exists(path)) {

                    boolean overwrite = menu.readConfirmation(
                            "Файл уже существует. Перезаписать его? (да/нет): "
                    );

                    if (!overwrite) {
                        System.out.println(
                                "Экспорт отменён. Укажите другой путь."
                        );
                        continue;
                    }
                }

                return path;

            } catch (InvalidPathException e) {
                System.out.println(
                        "Ошибка: указан некорректный путь к файлу."
                );
            }
        }
    }

    // ==================== ВВОД ПУТИ ДЛЯ ИМПОРТА ====================

    private Path readInputPath(String extension) {

        while (true) {

            System.out.println();
            System.out.println(
                    "Введите путь к резервной копии JSON."
            );

            System.out.println(
                    "Например: exports/backup.json"
            );

            System.out.print("Путь (0 - отмена): ");

            if (!scanner.hasNextLine()) {
                return null;
            }

            String input = scanner.nextLine().trim();

            if (input.equals("0")) {
                return null;
            }

            if (input.isBlank()) {
                System.out.println(
                        "Ошибка: путь не может быть пустым."
                );
                continue;
            }

            try {
                Path path = Path.of(input)
                        .toAbsolutePath()
                        .normalize();

                if (path.getFileName() == null) {
                    System.out.println(
                            "Ошибка: укажите имя файла."
                    );
                    continue;
                }

                String fileName = path.getFileName().toString();

                if (!fileName.toLowerCase()
                        .endsWith(extension)) {
                    path = path.resolveSibling(
                            fileName + extension
                    );
                }

                if (!Files.exists(path)) {
                    System.out.println(
                            "Ошибка: файл не найден."
                    );
                    continue;
                }

                if (!Files.isRegularFile(path)) {
                    System.out.println(
                            "Ошибка: указанный путь не является файлом."
                    );
                    continue;
                }

                return path;

            } catch (InvalidPathException e) {
                System.out.println(
                        "Ошибка: указан некорректный путь к файлу."
                );
            }
        }
    }

    // ==================== ВСПОМОГАТЕЛЬНЫЙ ВЫВОД ====================

    private void printHeader(String title) {
        System.out.println();
        System.out.println("========================================");
        System.out.println("          " + title);
        System.out.println("========================================");
        System.out.println();
    }
}