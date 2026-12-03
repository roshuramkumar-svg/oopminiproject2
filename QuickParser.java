package lumen;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.DayOfWeek;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// NATURAL LANGUAGE: Parses short capture phrases with keywords and regular expressions.
public final class QuickParser {
    private static final Pattern AMOUNT = Pattern.compile(
            "(?<![\\p{L}\\p{N}.])(\\d+(?:\\.\\d{1,2})?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern CURRENCY = Pattern.compile(
            "\\b(AED|USD|EUR|GBP|INR|SAR|QAR|KWD|JPY|AUD|CAD)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE = Pattern.compile(
            "\\b(today|tomorrow|next\\s+week|by\\s+(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)|\\d{4}-\\d{2}-\\d{2})\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern HABIT_CADENCE = Pattern.compile(
            "\\b(every\\s+(?:day|\\d+\\s+(?:minutes?|hours?|days?|weeks?)))\\b", Pattern.CASE_INSENSITIVE);

    // PARSER: Converts supported text into an item or reports invalid input.
    public Item parse(String text) throws ValidationException {
        if (text == null || text.isBlank()) {
            throw new ValidationException("Enter something to capture.");
        }
        String input = text.trim();
        String lower = input.toLowerCase(Locale.ROOT);
        String date = extractDate(input);
        String currency = extractCurrency(input);
        BigDecimal amount = extractAmount(input);

        if (containsAny(lower, "spent", "paid", "bought", "earned", "saved", "received")) {
            Matcher amountText = AMOUNT.matcher(input);
            if (amountText.find()) {
                try {
                    BigDecimal parsedAmount = new BigDecimal(amountText.group(1));
                    if (parsedAmount.signum() <= 0) {
                        throw new ValidationException("Expense amount must be greater than zero.");
                    }
                } catch (NumberFormatException e) {
                    throw new ValidationException("Enter a valid amount greater than zero.");
                }
            }
        }

        if (containsAny(lower, "spent", "paid", "bought", "earned", "saved", "received")
                && amount != null) {
            boolean income = containsAny(lower, "earned", "received");
            String description = clean(removeExtracted(input, amount, currency, date));
            description = clean(description.replaceAll("(?i)^\\s*(spent|paid|bought|earned|saved|received)\\s+", ""));
            description = description.replaceAll("(?i)^\\s*(on|for)\\s+", "");
            if (description.isEmpty()) description = "Other";
            String title = income ? "Income" : "Expense";
            String category = description.length() > 24 ? description.substring(0, 24).trim() : description;
            return new Expense(title, amount, clean(category), currency, description,
                    income ? "Income" : "Expense", dateForStorage(date));
        }

        if (containsAny(lower, "remind", "need to", "have to", "deadline", "tomorrow", "next week",
                "by monday", "by tuesday", "by wednesday", "by thursday",
                "by friday", "by saturday", "by sunday")) {
            Matcher priorityMatcher = Pattern.compile("\\b(low|medium|high)\\b", Pattern.CASE_INSENSITIVE).matcher(input);
            Priority priority = priorityMatcher.find()
                    ? Priority.valueOf(priorityMatcher.group(1).toUpperCase(Locale.ROOT))
                    : Priority.MEDIUM;
            String title = clean(removeExtracted(input, null, null, date));
            title = title.replaceAll("(?i)^\\s*(remind me to|remind|i need to|i have to|need to|have to|please)\\s+", "");
            title = title.replaceAll("(?i)\\b(low|medium|high)\\s+priority\\b", "");
            title = title.replaceAll("(?i)\\b(deadline|by)\\b", "");
            title = title.replaceAll("(?i)\\s+at\\s+\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?", "");
            title = title.replaceAll("(?i)\\b(today|tomorrow|next\\s+week)\\b", "");
            title = title.replaceAll("[,;]+$", "").trim();
            title = title.replaceAll("\\s*,\\s*$", "").trim();
            if (title.isEmpty()) title = "Reminder";
            Matcher timeMatcher = Pattern.compile("\\bat\\s+(\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?)", Pattern.CASE_INSENSITIVE).matcher(input);
            String due = date.isEmpty() ? "" : date;
            if (timeMatcher.find()) due = join(due, timeMatcher.group(1).trim(), " at ");
            return new Task(title, due, priority);
        }

        if (containsAny(lower, "ate ", "had breakfast", "had lunch", "had dinner", "breakfast", "lunch", "dinner")) {
            String mealType = "Meal";
            if (lower.contains("breakfast")) mealType = "Breakfast";
            else if (lower.contains("lunch")) mealType = "Lunch";
            else if (lower.contains("dinner")) mealType = "Dinner";
            String title = clean(input.replaceAll("(?i)^\\s*(i\\s+)?(ate|had)\\s+", ""));
            title = title.replaceAll("(?i)\\b(breakfast|lunch|dinner)\\b", "").replaceAll("[,;]+$", "").trim();
            if (title.isEmpty()) title = mealType;
            return new ParsedEntry("Meal", title, "mealType=" + mealType + "; date=" + dateForStorage(date), date, amount, currency);
        }

        if (containsAny(lower, "slept", "walked", "drank water", "weight", "workout")) {
            Matcher sleepMatcher = Pattern.compile("(?:slept|sleep)\\s+(\\d+(?:\\.\\d+)?)\\s*(?:hours?|hrs?)", Pattern.CASE_INSENSITIVE).matcher(input);
            if (sleepMatcher.find()) {
                BigDecimal hours = new BigDecimal(sleepMatcher.group(1));
                if (hours.signum() <= 0 || hours.compareTo(new BigDecimal("24")) > 0) {
                    throw new ValidationException("Sleep duration must be greater than 0 and at most 24 hours.");
                }
                return new HealthEntry("Sleep", hours, "hours");
            }
            String title = clean(input.replaceAll("(?i)^\\s*(i\\s+)?", "").replaceAll("[.!]+$", ""));
            return new ParsedEntry("HealthEntry", title, date.isEmpty() ? "" : "date=" + dateForStorage(date),
                    date, amount, currency);
        }

        Matcher recurringCadence = HABIT_CADENCE.matcher(input);
        boolean recurringCadenceFound = recurringCadence.find();
        if (containsAny(lower, "did ", "completed", "streak", "every day") || recurringCadenceFound) {
            String title = clean(input.replaceAll("(?i)^\\s*(i\\s+)?(did|completed)\\s+", "")
                    .replaceAll("(?i)\\b(streak|every day|every\\s+(?:day|\\d+\\s+(?:minutes?|hours?|days?|weeks?)))\\b", "")
                    .replaceAll("[.!]+$", ""));
            if (title.isEmpty()) title = "Daily habit";
            String cadenceText = recurringCadenceFound ? recurringCadence.group(1).toLowerCase(Locale.ROOT)
                    : (lower.contains("every day") ? "every day" : "daily");
            return new Habit(title, cadenceText);
        }

        if (containsAny(lower, "want to", "goal", "aim to")) {
            String title = clean(input.replaceAll("(?i)^\\s*(my\\s+)?(goal is to|goal|i want to|want to|aim to)\\s+", "")
                    .replaceAll("[.!]+$", ""));
            if (title.isEmpty()) title = "New goal";
            return new ParsedEntry("Goal", title, "progress=0; updated=" + dateForStorage(date), date, amount, currency);
        }

        if (containsAny(lower, "recycled", "drove", "flight", "electricity")) {
            String label = clean(removeExtracted(input, amount, currency, date));
            label = label.replaceAll("(?i)^\\s*(i\\s+)?(recycled|drove|took a|used)\\s*", "").trim();
            if (label.isEmpty()) label = "Eco-friendly activity";
            return new ParsedEntry("Eco", label, "type=Purchase; tag=2", date, amount, currency);
        }

        return new ParsedEntry("Note", clean(input), "", date, amount, currency);
    }

    // PARSER: Trims punctuation from a parsed phrase.
    private static String clean(String value) {
        return value.trim().replaceAll("[.!?]+$", "").trim();
    }

    private static String join(String first, String second, String separator) {
        if (first == null || first.isEmpty()) return second == null ? "" : second;
        if (second == null || second.isEmpty()) return first;
        return first + separator + second;
    }

    private static boolean containsAny(String text, String... keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) return true;
        }
        return false;
    }

    private static String extractCurrency(String text) {
        Matcher matcher = CURRENCY.matcher(text);
        return matcher.find() ? matcher.group(1).toUpperCase(Locale.ROOT) : "AED";
    }

    private static BigDecimal extractAmount(String text) {
        Matcher matcher = AMOUNT.matcher(text);
        if (!matcher.find()) return null;
        try {
            BigDecimal amount = new BigDecimal(matcher.group(1));
            return amount.signum() > 0 ? amount : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String extractDate(String text) {
        Matcher matcher = DATE.matcher(text);
        return matcher.find() ? clean(matcher.group(1)).toLowerCase(Locale.ROOT) : "";
    }

    private static String removeExtracted(String text, BigDecimal amount, String currency, String date) {
        String result = text;
        if (amount != null) result = result.replaceFirst("(?i)(?<![\\p{L}\\p{N}.])" + Pattern.quote(amount.toPlainString()), "");
        if (currency != null) result = result.replaceAll("(?i)\\b" + Pattern.quote(currency) + "\\b", "");
        if (!date.isEmpty()) result = result.replaceAll("(?i)\\b" + Pattern.quote(date) + "\\b", "");
        return result.replaceAll("\\s+", " ").trim();
    }

    private static String dateForStorage(String date) {
        if (date.isEmpty()) return LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
        if ("today".equals(date)) return LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
        if ("tomorrow".equals(date)) return LocalDate.now().plusDays(1).format(DateTimeFormatter.ISO_LOCAL_DATE);
        if ("next week".equals(date)) return LocalDate.now().plusWeeks(1).format(DateTimeFormatter.ISO_LOCAL_DATE);
        if (DATE.matcher(date).matches() && date.matches("\\d{4}-\\d{2}-\\d{2}")) return date;
        if (date.startsWith("by ")) {
            String dayName = date.substring(3);
            try {
                DayOfWeek target = switch (dayName) {
                    case "monday" -> DayOfWeek.MONDAY;
                    case "tuesday" -> DayOfWeek.TUESDAY;
                    case "wednesday" -> DayOfWeek.WEDNESDAY;
                    case "thursday" -> DayOfWeek.THURSDAY;
                    case "friday" -> DayOfWeek.FRIDAY;
                    case "saturday" -> DayOfWeek.SATURDAY;
                    default -> DayOfWeek.SUNDAY;
                };
                LocalDate today = LocalDate.now();
                int delta = (target.getValue() - today.getDayOfWeek().getValue() + 7) % 7;
                if (delta == 0) delta = 7;
                return today.plusDays(delta).format(DateTimeFormatter.ISO_LOCAL_DATE);
            } catch (RuntimeException e) {
                return LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
            }
        }
        return LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
    }

    public static final class ParsedEntry extends Item {
        private final String module;
        private final String details;
        private final String date;
        private final BigDecimal amount;
        private final String currency;

        public ParsedEntry(String module, String title, String details, String date, BigDecimal amount, String currency) {
            super(title);
            this.module = module;
            this.details = details;
            this.date = date;
            this.amount = amount;
            this.currency = currency;
        }

        public String getModule() { return module; }
        public String getDetails() { return details; }
        public String getDate() { return date; }
        public BigDecimal getAmount() { return amount; }
        public String getCurrency() { return currency; }
    }
}