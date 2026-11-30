package lumen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

// PARSER TESTS: Checks supported natural-language capture examples.
class QuickParserTest {
    private final QuickParser parser = new QuickParser();

    // PARSER: Reads a task title, due time, and priority.
    @Test
    void parsesTaskTitleDueTimeAndPriority() throws ValidationException {
        Task task = (Task) parser.parse("Remind me to call mom tomorrow at 6pm, high priority");
        assertEquals("call mom", task.getTitle());
        assertEquals("tomorrow at 6pm", task.getDueText());
        assertEquals(Priority.HIGH, task.getPriority());
    }

    // PARSER: Uses medium priority when none is specified.
    @Test
    void defaultsTaskPriorityToMedium() throws ValidationException {
        Task task = (Task) parser.parse("Remind me to send an email");
        assertEquals(Priority.MEDIUM, task.getPriority());
        assertEquals("", task.getDueText());
    }

    // PARSER: Reads a task due day without a time.
    @Test
    void parsesTaskWithDueDayOnly() throws ValidationException {
        Task task = (Task) parser.parse("Remind me to buy milk tomorrow");
        assertEquals("tomorrow", task.getDueText());
    }

    // PARSER: Reads an expense amount and category.
    @Test
    void parsesExpenseAmountAndCategory() throws ValidationException {
        Expense expense = (Expense) parser.parse("Spent 450 on groceries");
        assertEquals(new BigDecimal("450"), expense.getAmount());
        assertEquals("groceries", expense.getCategory());
    }

    // PARSER: Accepts decimal amounts and case-insensitive keywords.
    @Test
    void parsesDecimalExpenseCaseInsensitively() throws ValidationException {
        Expense expense = (Expense) parser.parse("SPENT 12.50 on coffee");
        assertEquals(new BigDecimal("12.50"), expense.getAmount());
    }

    // PARSER: Reads a sleep duration as a health entry.
    @Test
    void parsesSleepAsHealthEntry() throws ValidationException {
        HealthEntry health = (HealthEntry) parser.parse("Slept 7 hours");
        assertEquals("Sleep", health.getTitle());
        assertEquals(new BigDecimal("7"), health.getValue());
        assertEquals("hours", health.getUnit());
    }

    // PARSER: Reads a repeating habit cadence.
    @Test
    void parsesRecurringHabit() throws ValidationException {
        Habit habit = (Habit) parser.parse("Drink water every 2 hours");
        assertEquals("Drink water", habit.getTitle());
        assertEquals("every 2 hours", habit.getCadence());
    }

    // VALIDATION: Rejects blank and unsupported capture text.
    @Test
    void rejectsBlankOrUnsupportedText() throws ValidationException {
        assertRejected("  ");
        assertRejected("hello there");
    }

    // VALIDATION: Fails the test if unsupported text is accepted.
    private void assertRejected(String input) {
        try {
            parser.parse(input);
            fail("Expected invalid text to be rejected.");
        } catch (ValidationException expected) {
            if (expected.getMessage().isEmpty()) fail("Validation errors need a message.");
        }
    }
}