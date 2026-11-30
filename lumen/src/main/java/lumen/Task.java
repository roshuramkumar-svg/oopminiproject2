package lumen;

// INHERITANCE: A task extends the shared Item class.
public class Task extends Item {
    private final String dueText;
    private final Priority priority;

    // INHERITANCE: Creates a task with its due text and priority.
    public Task(String title, String dueText, Priority priority) {
        super(title);
        this.dueText = dueText;
        this.priority = priority;
    }

    // TASK: Returns the task's due date or time.
    public String getDueText() {
        return dueText;
    }

    // ENUM: Returns the task's priority.
    public Priority getPriority() {
        return priority;
    }
}
