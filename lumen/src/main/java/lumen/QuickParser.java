package lumen;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// NATURAL LANGUAGE: Parses short capture phrases with keywords and regular expressions.
public final class QuickParser {
    private static final Pattern TASK = Pattern.compile(
            "^remind me to\\s+(.+?)(?:\\s+(today|tomorrow))?(?:\\s+at\\s+(\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?))?(?:,?\\s+(low|medium|high)\\s+priority)?[.!]?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern EXPENSE = Pattern.compile(
            "^spent\\s+(\\d+(?:\\.\\d{1,2})?)\\s+(?:on\\s+)?(.+?)[.!]?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern SLEEP = Pattern.compile(
            "^slept\\s+(\\d+(?:\\.\\d+)?)\\s+hours?[.!]?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern HABIT = Pattern.compile(
            "^(.+?)\\s+(every\\s+\\d+\\s+(?:minutes?|hours?|days?|weeks?))[.!]?$", Pattern.CASE_INSENSITIVE);

    // PARSER: Converts supported text into an item or reports invalid input.
    public Item parse(String text) throws ValidationException {
        if (text == null || text.isBlank()) {
            throw new ValidationException("Enter something to capture.");
        }
        String input = text.trim();
        Matcher matcher = TASK.matcher(input);
        if (matcher.matches()) {
            String due = join(matcher.group(2), matcher.group(3), " at ");
            Priority priority = matcher.group(4) == null
                    ? Priority.MEDIUM
                    : Priority.valueOf(matcher.group(4).toUpperCase(Locale.ROOT));
            return new Task(clean(matcher.group(1)), due, priority);
        }
        matcher = EXPENSE.matcher(input);
        if (matcher.matches()) {
            String category = clean(matcher.group(2));
            return new Expense(category, new BigDecimal(matcher.group(1)), category);
        }
        matcher = SLEEP.matcher(input);
        if (matcher.matches()) {
            return new HealthEntry("Sleep", new BigDecimal(matcher.group(1)), "hours");
        }
        matcher = HABIT.matcher(input);
        if (matcher.matches()) {
            return new Habit(clean(matcher.group(1)), matcher.group(2).toLowerCase(Locale.ROOT));
        }
        throw new ValidationException("I couldn't recognize that yet. Try a task, expense, sleep, or habit.");
    }

    // PARSER: Joins optional date and time text.
    private static String join(String first, String second, String separator) {
        if (first == null) {
            if (second == null) return "";
            return second;
        }
        if (second == null) return first;
        return first + separator + second;
    }

    // PARSER: Trims punctuation from a parsed phrase.
    private static String clean(String value) {
        return value.trim().replaceAll("[.!?]+$", "").trim();
    }
}