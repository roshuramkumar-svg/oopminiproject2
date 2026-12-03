package lumen;

import java.time.Instant;
import java.util.UUID;

// INHERITANCE: Provides shared identity and title fields for every item type.
public abstract class Item {
    private final String id = UUID.randomUUID().toString();
    private final String userId = "local";
    private final String title;
    private final Instant createdAt = Instant.now();

    // INHERITANCE: Initializes the shared item title.
    protected Item(String title) {
        this.title = title;
    }

    // INHERITANCE: Returns the unique item ID.
    public String getId() {
        return id;
    }

    // INHERITANCE: Returns the owning user ID.
    public String getUserId() {
        return userId;
    }

    // INHERITANCE: Returns the shared item title.
    public String getTitle() {
        return title;
    }

    // INHERITANCE: Returns when the item was created.
    public Instant getCreatedAt() {
        return createdAt;
    }
}