package lumen;

import java.time.LocalDate;
import java.util.Locale;

// INHERITANCE: A buddy reuses Item identity and title fields.
public final class Buddy extends Item {
    private final String status;
    private final LocalDate dateAdded;

    // VALIDATION: Keeps local buddy profiles named and in a supported state.
    public Buddy(String name, String status, LocalDate dateAdded) {
        super(validateName(name));
        String normalizedStatus = status == null ? "" : status.trim().toLowerCase(Locale.ROOT);
        if (!normalizedStatus.equals("pending") && !normalizedStatus.equals("active")) {
            throw new IllegalArgumentException("Buddy status must be pending or active.");
        }
        if (dateAdded == null) throw new IllegalArgumentException("Date added is required.");
        this.status = normalizedStatus;
        this.dateAdded = dateAdded;
    }

    private static String validateName(String name) {
        String normalized = name == null ? "" : name.trim();
        if (normalized.isEmpty() || normalized.length() > 80) {
            throw new IllegalArgumentException("Enter a buddy name of 1 to 80 characters.");
        }
        return normalized;
    }

    public String getName() {
        return getTitle();
    }

    public String getStatus() {
        return status;
    }

    public LocalDate getDateAdded() {
        return dateAdded;
    }
}
