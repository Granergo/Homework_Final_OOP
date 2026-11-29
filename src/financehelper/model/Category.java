
package financehelper.model;

public class Category {

    // 0 зарезервирован для системных категорий.
    public static final long SYSTEM_OWNER_ID = 0;

    private final long id;
    private final String name;
    private final OperationType type;
    private final long ownerUserId;

    // Конструктор системной категории.
    public Category(long id, String name, OperationType type) {
        this(id, name, type, SYSTEM_OWNER_ID);
    }

    // Конструктор пользовательской или системной категории.
    public Category(
            long id,
            String name,
            OperationType type,
            long ownerUserId
    ) {
        if (id <= 0) {
            throw new IllegalArgumentException(
                    "Номер категории должен быть положительным."
            );
        }

        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException(
                    "Название категории не может быть пустым."
            );
        }

        if (type == null) {
            throw new IllegalArgumentException(
                    "Тип категории не указан."
            );
        }

        if (ownerUserId < SYSTEM_OWNER_ID) {
            throw new IllegalArgumentException(
                    "Некорректный идентификатор владельца категории."
            );
        }

        this.id = id;
        this.name = name.trim();
        this.type = type;
        this.ownerUserId = ownerUserId;
    }

    public long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public OperationType getType() {
        return type;
    }

    public long getOwnerUserId() {
        return ownerUserId;
    }

    public boolean isSystemCategory() {
        return ownerUserId == SYSTEM_OWNER_ID;
    }

    public boolean isAvailableTo(long userId) {
        return isSystemCategory() || ownerUserId == userId;
    }
}
