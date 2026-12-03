package lumen;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

// INSIGHTS SERVICE: Calculates dashboard summaries from the persisted module records.
public final class Insights {
    private static final String[] AREAS = {
            "Health", "Career", "Finance", "Relationships",
            "Growth", "Fun", "Environment", "Rest"
    };
    private static final Set<String> DESCRIPTION_STOP_WORDS = Set.of(
            "and", "are", "for", "from", "has", "have", "her", "his", "how", "into", "its",
            "month", "much", "our", "per", "saving", "spent", "the", "their", "this", "that",
            "was", "were", "with", "you", "your", "earned");

    // INSIGHTS: Prevents instances of this calculator class.
    private Insights() {
    }

    // SUSTAINABLE PACE: Scores task load, sleep deficit, and missing rest days.
    public static String sustainablePace(int openTasks, double averageSleep, int restDays, int sleepDays) {
        if (sleepDays == 0) return "Add sleep check-ins to calculate a sustainable pace score.";
        int taskRisk = Math.max(0, openTasks) * 5;
        int sleepRisk = (int) Math.ceil(Math.max(0, 7 - averageSleep) * 10);
        int restRisk = Math.max(0, 2 - restDays) * 10;
        int score = Math.min(100, taskRisk + sleepRisk + restRisk);

        if (score >= 60) return "High (" + score + "/100): Consider reducing your load and making time to rest.";
        if (score >= 30) return "Medium (" + score + "/100): Check your pace and protect time for sleep.";
        return "Low (" + score + "/100): Your current pace looks balanced.";
    }

    // ECO SCORE: Averages weekly meal and purchase eco tags from 1 to 3.
    public static String ecoSummary(List<Integer> tags) {
        if (tags.isEmpty()) return "No eco entries this week. Add a meal or purchase to start tracking.";
        int total = 0;
        for (int tag : tags) {
            if (tag < 1 || tag > 3) throw new IllegalArgumentException("Eco tags must be from 1 to 3.");
            total += tag;
        }
        double average = (double) total / tags.size();
        String suggestion;
        if (average >= 2.5) {
            suggestion = "Keep choosing options that are kinder to the planet.";
        } else if (average >= 1.5) {
            suggestion = "Try one more local or reusable option this week.";
        } else {
            suggestion = "Try swapping one purchase for a lower-impact option.";
        }
        return String.format(java.util.Locale.ROOT, "Weekly eco score: %.1f/3. %s", average, suggestion);
    }

    // CORRELATION: Calculates Pearson correlation for at least seven paired days.
    public static String sleepMoodCorrelation(List<Double> sleepHours, List<Double> moods) {
        if (sleepHours.size() != moods.size()) {
            throw new IllegalArgumentException("Sleep and mood entries must be paired by day.");
        }
        if (sleepHours.size() < 7) return "Log sleep and mood for at least 7 days to see a correlation.";

        double sleepMean = mean(sleepHours);
        double moodMean = mean(moods);
        double covariance = 0;
        double sleepVariance = 0;
        double moodVariance = 0;
        for (int index = 0; index < sleepHours.size(); index++) {
            double sleepDelta = sleepHours.get(index) - sleepMean;
            double moodDelta = moods.get(index) - moodMean;
            covariance += sleepDelta * moodDelta;
            sleepVariance += sleepDelta * sleepDelta;
            moodVariance += moodDelta * moodDelta;
        }
        double denominator = Math.sqrt(sleepVariance * moodVariance);
        if (denominator == 0) return "Sleep and mood need some variation to compare.";

        double correlation = covariance / denominator;
        if (correlation >= 0.3) {
            return String.format(java.util.Locale.ROOT, "More sleep tends to align with a better mood (r = %.2f).", correlation);
        }
        if (correlation <= -0.3) {
            return String.format(java.util.Locale.ROOT, "More sleep tends to align with a lower mood (r = %.2f).", correlation);
        }
        return String.format(java.util.Locale.ROOT, "No clear sleep and mood pattern yet (r = %.2f).", correlation);
    }

    // BALANCE WHEEL: Scores each life area from its weekly activity count.
    public static HashMap<String, Integer> balanceWheel(Map<String, Integer> weeklyCounts) {
        HashMap<String, Integer> scores = new HashMap<>();
        for (String area : AREAS) {
            Integer count = weeklyCounts.get(area);
            int score = count == null ? 0 : Math.max(0, Math.min(10, count));
            scores.put(area, score);
        }
        return scores;
    }

    public static Map<String, Object> analyze(AnalyticsData data, LocalDate today) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("budget", analyzeBudget(data.budgetEntries));
        result.put("notes", analyzeNotes(data.captures, today));
        result.put("health", analyzeHealth(data.healthEntries, today));
        result.put("meals", analyzeMeals(data.ecoEntries, data.captures, today));
        result.put("tasks", analyzeTasks(data.captures, today));
        result.put("ecologicalFootprint", analyzeEco(data.ecoEntries, today));
        result.put("goals", analyzeGoals(data.captures));
        result.put("habits", analyzeHabits(data.captures, today));
        result.put("focus", analyzeFocus(data.focusSessions, today));
        return result;
    }

    private static Map<String, Object> analyzeFocus(List<FocusValue> sessions, LocalDate today) {
        int totalMinutes = 0;
        int totalSessions = 0;
        int weekMinutes = 0;
        int weekSessions = 0;
        Map<LocalDate, int[]> dailyTotals = new TreeMap<>();
        for (FocusValue session : sessions) {
            if (session.minutes <= 0) continue;
            totalMinutes += session.minutes;
            totalSessions++;
            int[] totals = dailyTotals.computeIfAbsent(session.date, ignored -> new int[2]);
            totals[0] += session.minutes;
            totals[1]++;
            if (!session.date.isBefore(today.minusDays(6)) && !session.date.isAfter(today)) {
                weekMinutes += session.minutes;
                weekSessions++;
            }
        }
        List<Map<String, Object>> daily = new ArrayList<>();
        for (Map.Entry<LocalDate, int[]> entry : dailyTotals.entrySet()) {
            daily.add(mapOf("date", entry.getKey().toString(), "minutes", entry.getValue()[0],
                    "sessions", entry.getValue()[1]));
        }
        return mapOf("totalMinutes", totalMinutes, "totalSessions", totalSessions, "thisWeekMinutes", weekMinutes,
                "thisWeekSessions", weekSessions, "daily", daily);
    }

    private static Map<String, Object> analyzeBudget(List<BudgetValue> entries) {
        Map<String, Totals> currencies = new TreeMap<>();
        Map<String, Map<String, Totals>> categories = new TreeMap<>();
        Map<String, Map<String, Totals>> keywords = new TreeMap<>();
        for (BudgetValue entry : entries) {
            if (!entry.type.equals("Income") && !entry.type.equals("Expense")) continue;
            addTotals(currencies, entry.currency, entry.type, entry.amount);
            addTotals(categories.computeIfAbsent(entry.currency, ignored -> new TreeMap<>()),
                    entry.category.isBlank() ? "Other" : entry.category, entry.type, entry.amount);
            Set<String> seenWords = new HashSet<>();
            for (String word : entry.description.toLowerCase(Locale.ROOT)
                    .replaceAll("[^\\p{L}\\p{N}]+", " ").trim().split("\\s+")) {
                if (word.length() >= 3 && !DESCRIPTION_STOP_WORDS.contains(word) && seenWords.add(word)) {
                    addTotals(keywords.computeIfAbsent(entry.currency, ignored -> new TreeMap<>()),
                            word, entry.type, entry.amount);
                }
            }
        }
        List<Map<String, Object>> currencyRows = new ArrayList<>();
        currencies.forEach((currency, totals) -> {
            Map<String, Object> row = totalsMap(totals);
            row.put("currency", currency);
            currencyRows.add(row);
        });
        List<Map<String, Object>> categoryRows = groupRows(categories);
        List<Map<String, Object>> keywordRows = groupRows(keywords);
        List<Map<String, Object>> entryRows = new ArrayList<>();
        for (BudgetValue entry : entries) {
            entryRows.add(mapOf("date", entry.date, "amount", entry.amount, "currency", entry.currency,
                    "type", entry.type, "category", entry.category, "description", entry.description));
        }
        return mapOf("currencies", currencyRows, "categories", categoryRows, "keywords", keywordRows,
                "entries", entryRows);
    }

    private static List<Map<String, Object>> groupRows(Map<String, Map<String, Totals>> groups) {
        List<Map<String, Object>> rows = new ArrayList<>();
        groups.forEach((currency, names) -> names.forEach((name, totals) -> {
            Map<String, Object> row = totalsMap(totals);
            row.put("currency", currency);
            row.put("name", name);
            rows.add(row);
        }));
        return rows;
    }

    private static void addTotals(Map<String, Totals> groups, String name, String type, BigDecimal amount) {
        groups.computeIfAbsent(name, ignored -> new Totals()).add(type, amount);
    }

    private static Map<String, Object> totalsMap(Totals totals) {
        return mapOf("income", totals.income, "expenses", totals.expenses,
                "savings", totals.income.subtract(totals.expenses));
    }

    private static Map<String, Object> analyzeNotes(List<CaptureValue> captures, LocalDate today) {
        int total = 0;
        int thisWeek = 0;
        LocalDate latestDate = null;
        Map<LocalDate, Integer> weeks = new TreeMap<>();
        LocalDate currentMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        for (CaptureValue capture : captures) {
            if (!capture.type.equals("Note")) continue;
            LocalDate date = parseDate(capture.createdAt);
            if (date == null) continue;
            total++;
            if (latestDate == null || date.isAfter(latestDate)) latestDate = date;
            LocalDate week = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            weeks.merge(week, 1, Integer::sum);
            if (week.equals(currentMonday)) thisWeek++;
        }
        List<Map<String, Object>> weekly = new ArrayList<>();
        weeks.forEach((week, count) -> weekly.add(mapOf("week", week.toString(), "count", count)));
        return mapOf("total", total, "thisWeek", thisWeek, "latestDate", latestDate, "weekly", weekly);
    }

    private static Map<String, Object> analyzeHealth(List<HealthValue> entries, LocalDate today) {
        List<Map<String, Object>> values = new ArrayList<>();
        List<Double> currentSleep = new ArrayList<>();
        List<Double> currentMood = new ArrayList<>();
        List<Double> previousSleep = new ArrayList<>();
        List<Double> previousMood = new ArrayList<>();
        LocalDate currentStart = today.minusDays(6);
        LocalDate previousStart = today.minusDays(13);
        LocalDate previousEnd = today.minusDays(7);
        for (HealthValue entry : entries) {
            values.add(mapOf("date", entry.date.toString(), "sleepHours", entry.sleepHours, "mood", entry.mood));
            if (!entry.date.isBefore(currentStart) && !entry.date.isAfter(today)) {
                currentSleep.add(entry.sleepHours);
                currentMood.add((double) entry.mood);
            } else if (!entry.date.isBefore(previousStart) && !entry.date.isAfter(previousEnd)) {
                previousSleep.add(entry.sleepHours);
                previousMood.add((double) entry.mood);
            }
        }
        return mapOf("values", values,
                "last7Days", healthPeriod(currentSleep, currentMood),
                "previous7Days", healthPeriod(previousSleep, previousMood));
    }

    private static Map<String, Object> healthPeriod(List<Double> sleep, List<Double> mood) {
        return mapOf("count", sleep.size(), "averageSleep", average(sleep), "averageMood", average(mood));
    }

    private static Map<String, Object> analyzeMeals(List<EcoValue> entries, List<CaptureValue> captures,
            LocalDate today) {
        Map<LocalDate, Integer> perDay = new TreeMap<>();
        Map<LocalDate, Integer> perWeek = new TreeMap<>();
        Map<String, Integer> perMealType = new TreeMap<>();
        int total = 0;
        int thisWeek = 0;
        LocalDate currentStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        for (CaptureValue capture : captures) {
            if (!capture.type.equals("Meal")) continue;
            LocalDate date = parseDate(detailValue(capture.details, "date"));
            if (date == null) date = parseDate(capture.createdAt);
            if (date == null) continue;
            addMeal(date, detailValue(capture.details, "mealType"), perDay, perWeek, perMealType);
            total++;
            if (!date.isBefore(currentStart) && !date.isAfter(today)) thisWeek++;
        }
        for (EcoValue entry : entries) {
            if (!entry.type.equals("Meal")) continue;
            addMeal(entry.date, "Unspecified", perDay, perWeek, perMealType);
            total++;
            if (!entry.date.isBefore(currentStart) && !entry.date.isAfter(today)) thisWeek++;
        }
        return mapOf("total", total, "thisWeek", thisWeek,
                "perDay", dateCounts(perDay, "date"), "perWeek", dateCounts(perWeek, "week"),
                "perMealType", countRows(perMealType), "mealTypeStatus", total == 0 ? "No data yet" : "Available");
    }

    private static void addMeal(LocalDate date, String type, Map<LocalDate, Integer> perDay,
            Map<LocalDate, Integer> perWeek, Map<String, Integer> perMealType) {
        perDay.merge(date, 1, Integer::sum);
        LocalDate week = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        perWeek.merge(week, 1, Integer::sum);
        perMealType.merge(type == null || type.isBlank() ? "Unspecified" : type, 1, Integer::sum);
    }

    private static List<Map<String, Object>> countRows(Map<String, Integer> counts) {
        List<Map<String, Object>> rows = new ArrayList<>();
        counts.forEach((name, count) -> rows.add(mapOf("name", name, "count", count)));
        return rows;
    }

    private static List<Map<String, Object>> dateCounts(Map<LocalDate, Integer> counts, String dateKey) {
        List<Map<String, Object>> result = new ArrayList<>();
        counts.forEach((date, count) -> result.add(mapOf(dateKey, date.toString(), "count", count)));
        return result;
    }

    private static Map<String, Object> analyzeTasks(List<CaptureValue> captures, LocalDate today) {
        int total = 0;
        int completed = 0;
        int pending = 0;
        int overdue = 0;
        List<Map<String, Object>> taskRows = new ArrayList<>();
        for (CaptureValue capture : captures) {
            if (!capture.type.equals("Task")) continue;
            total++;
            LocalDate created = parseDate(capture.createdAt);
            LocalDate due = taskDueDate(capture.details, created);
            boolean isOverdue = !capture.completed && due != null && due.isBefore(today);
            taskRows.add(mapOf("date", created == null ? null : created.toString(),
                    "status", capture.completed ? "completed" : isOverdue ? "overdue" : "pending"));
            if (capture.completed) {
                completed++;
                continue;
            }
            pending++;
            if (isOverdue) overdue++;
        }
        Double completionPercent = total == 0 ? null : completed * 100.0 / total;
        return mapOf("total", total, "completed", completed, "pending", pending,
                "overdue", overdue, "completionPercent", completionPercent, "entries", taskRows);
    }

    private static LocalDate taskDueDate(String details, LocalDate created) {
        if (created == null) return null;
        String lower = details.toLowerCase(Locale.ROOT);
        if (lower.matches(".*\\btomorrow\\b.*")) return created.plusDays(1);
        if (lower.matches(".*\\btoday\\b.*")) return created;
        return null;
    }

    private static Map<String, Object> analyzeEco(List<EcoValue> entries, LocalDate today) {
        Map<LocalDate, EcoTotals> byDate = new TreeMap<>();
        LocalDate thisWeekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate lastWeekStart = thisWeekStart.minusDays(7);
        LocalDate lastWeekEnd = thisWeekStart.minusDays(1);
        EcoTotals thisWeek = new EcoTotals();
        EcoTotals lastWeek = new EcoTotals();
        for (EcoValue entry : entries) {
            byDate.computeIfAbsent(entry.date, ignored -> new EcoTotals()).add(entry.tag);
            if (!entry.date.isBefore(thisWeekStart) && !entry.date.isAfter(today)) thisWeek.add(entry.tag);
            else if (!entry.date.isBefore(lastWeekStart) && !entry.date.isAfter(lastWeekEnd)) lastWeek.add(entry.tag);
        }
        List<Map<String, Object>> values = new ArrayList<>();
        byDate.forEach((date, totals) -> values.add(mapOf(
                "date", date.toString(), "count", totals.count, "averageTag", totals.average())));
        return mapOf("values", values, "thisWeek", thisWeek.toMap(), "lastWeek", lastWeek.toMap());
    }

    private static Map<String, Object> analyzeGoals(List<CaptureValue> captures) {
        List<Map<String, Object>> goals = new ArrayList<>();
        for (CaptureValue capture : captures) {
            if (!capture.type.equals("Goal")) continue;
            String progressValue = detailValue(capture.details, "progress");
            Double progress = null;
            try {
                if (progressValue != null) progress = Double.parseDouble(progressValue.replace("%", "").trim());
            } catch (NumberFormatException ignored) {
                progress = null;
            }
            goals.add(mapOf("name", capture.title, "progressPercent", progress,
                    "updatedAt", detailValue(capture.details, "updated")));
        }
        return mapOf("goals", goals, "status", goals.isEmpty() ? "No data yet" : "Available");
    }

    private static Map<String, Object> analyzeHabits(List<CaptureValue> captures, LocalDate today) {
        Map<String, String> habits = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Map<String, Set<LocalDate>> checkIns = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (CaptureValue capture : captures) {
            if (capture.type.equals("Habit")) habits.put(capture.title, capture.details);
            if (capture.type.equals("Habit check-in")) {
                LocalDate date = parseDate(detailValue(capture.details, "date"));
                if (date == null) date = parseDate(capture.createdAt);
                if (date != null) checkIns.computeIfAbsent(capture.title, ignored -> new HashSet<>()).add(date);
            }
        }
        List<Map<String, Object>> values = new ArrayList<>();
        habits.forEach((name, cadence) -> {
            Set<LocalDate> dates = checkIns.getOrDefault(name, Set.of());
            if (dates.isEmpty()) {
                values.add(mapOf("name", name, "cadence", cadence,
                        "streak", null, "completionRate", null, "status", "No data yet"));
                return;
            }
            LocalDate start = dates.contains(today) ? today : today.minusDays(1);
            int streak = 0;
            while (dates.contains(start.minusDays(streak))) streak++;
            LocalDate created = null;
            for (CaptureValue capture : captures) {
                if (capture.type.equals("Habit") && capture.title.equalsIgnoreCase(name)) {
                    created = parseDate(capture.createdAt);
                    break;
                }
            }
            int days = created == null ? 7 : (int) Math.min(7, Math.max(1, java.time.temporal.ChronoUnit.DAYS.between(created, today) + 1));
            int recent = (int) dates.stream().filter(date -> !date.isBefore(today.minusDays(6)) && !date.isAfter(today)).count();
            double rate = recent * 100.0 / days;
            String cadenceValue = detailValue(cadence, "cadence");
            values.add(mapOf("name", name, "cadence", cadenceValue == null ? cadence : cadenceValue, "streak", streak,
                    "completionRate", rate, "status", rate < 50 || streak == 0 ? "Needs attention" : "Good"));
        });
        return mapOf("habits", values,
                "status", values.isEmpty() ? "No data yet" : "Available");
    }

    private static String detailValue(String details, String key) {
        if (details == null) return null;
        String prefix = key + "=";
        for (String part : details.split(";")) {
            String value = part.trim();
            if (value.regionMatches(true, 0, prefix, 0, prefix.length())) {
                return value.substring(prefix.length()).trim();
            }
        }
        return null;
    }

    private static LocalDate parseDate(String value) {
        if (value == null || value.length() < 10) return null;
        try {
            return LocalDate.parse(value.substring(0, 10));
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static Double average(List<Double> values) {
        if (values.isEmpty()) return null;
        double total = 0;
        for (double value : values) total += value;
        return total / values.size();
    }

    private static Map<String, Object> mapOf(Object... values) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int index = 0; index < values.length; index += 2) {
            result.put((String) values[index], values[index + 1]);
        }
        return result;
    }

    private static final class Totals {
        private BigDecimal income = BigDecimal.ZERO;
        private BigDecimal expenses = BigDecimal.ZERO;

        private void add(String type, BigDecimal amount) {
            if (type.equals("Income")) income = income.add(amount);
            else expenses = expenses.add(amount);
        }
    }

    private static final class EcoTotals {
        private int count;
        private int totalTag;

        private void add(int tag) {
            count++;
            totalTag += tag;
        }

        private Double average() {
            return count == 0 ? null : (double) totalTag / count;
        }

        private Map<String, Object> toMap() {
            return mapOf("count", count, "averageTag", average());
        }
    }

    public static final class AnalyticsData {
        private final List<BudgetValue> budgetEntries;
        private final List<CaptureValue> captures;
        private final List<HealthValue> healthEntries;
        private final List<EcoValue> ecoEntries;
        private final List<FocusValue> focusSessions;

        public AnalyticsData(List<BudgetValue> budgetEntries, List<CaptureValue> captures,
                List<HealthValue> healthEntries, List<EcoValue> ecoEntries) {
            this(budgetEntries, captures, healthEntries, ecoEntries, List.of());
        }

        public AnalyticsData(List<BudgetValue> budgetEntries, List<CaptureValue> captures,
                List<HealthValue> healthEntries, List<EcoValue> ecoEntries, List<FocusValue> focusSessions) {
            this.budgetEntries = budgetEntries;
            this.captures = captures;
            this.healthEntries = healthEntries;
            this.ecoEntries = ecoEntries;
            this.focusSessions = focusSessions;
        }
    }

    public static final class FocusValue {
        private final LocalDate date;
        private final int minutes;

        public FocusValue(LocalDate date, int minutes) {
            this.date = date;
            this.minutes = minutes;
        }
    }

    public static final class BudgetValue {
        private final BigDecimal amount;
        private final String currency;
        private final String type;
        private final String category;
        private final String description;
        private final String date;

        public BudgetValue(BigDecimal amount, String currency, String type, String category, String description) {
            this(amount, currency, type, category, description, "");
        }

        public BudgetValue(BigDecimal amount, String currency, String type, String category, String description,
                String date) {
            this.amount = amount;
            this.currency = currency;
            this.type = type;
            this.category = category;
            this.description = description;
            this.date = date;
        }
    }

    public static final class CaptureValue {
        private final String type;
        private final String title;
        private final String details;
        private final String createdAt;
        private final boolean completed;

        public CaptureValue(String type, String title, String details, String createdAt, boolean completed) {
            this.type = type;
            this.title = title;
            this.details = details;
            this.createdAt = createdAt;
            this.completed = completed;
        }
    }

    public static final class HealthValue {
        private final LocalDate date;
        private final double sleepHours;
        private final int mood;

        public HealthValue(LocalDate date, double sleepHours, int mood) {
            this.date = date;
            this.sleepHours = sleepHours;
            this.mood = mood;
        }
    }

    public static final class EcoValue {
        private final LocalDate date;
        private final String type;
        private final String label;
        private final int tag;

        public EcoValue(LocalDate date, String type, String label, int tag) {
            this.date = date;
            this.type = type;
            this.label = label;
            this.tag = tag;
        }
    }

    // CORRELATION: Calculates the average for one set of weekly measurements.
    private static double mean(List<Double> values) {
        double total = 0;
        for (double value : values) total += value;
        return total / values.size();
    }

    // INSIGHTS DATA: Holds one signed-in user's weekly values for the calculations.
    public static final class WeeklyData {
        private final int openTasks;
        private final double averageSleep;
        private final int restDays;
        private final int sleepDays;
        private final List<Double> sleepHours;
        private final List<Double> moods;
        private final List<Integer> ecoTags;
        private final Map<String, Integer> balanceCounts;

        // INSIGHTS DATA: Groups the values loaded from the user's database rows.
        public WeeklyData(int openTasks, double averageSleep, int restDays, int sleepDays,
                List<Double> sleepHours, List<Double> moods, List<Integer> ecoTags,
                Map<String, Integer> balanceCounts) {
            this.openTasks = openTasks;
            this.averageSleep = averageSleep;
            this.restDays = restDays;
            this.sleepDays = sleepDays;
            this.sleepHours = sleepHours;
            this.moods = moods;
            this.ecoTags = ecoTags;
            this.balanceCounts = balanceCounts;
        }

        // INSIGHTS DATA: Returns the count of open tasks from this week.
        public int getOpenTasks() {
            return openTasks;
        }

        // INSIGHTS DATA: Returns this week's average sleep hours.
        public double getAverageSleep() {
            return averageSleep;
        }

        // INSIGHTS DATA: Returns this week's rest-day count.
        public int getRestDays() {
            return restDays;
        }

        // INSIGHTS DATA: Returns the number of sleep check-ins.
        public int getSleepDays() {
            return sleepDays;
        }

        // INSIGHTS DATA: Returns paired sleep measurements.
        public List<Double> getSleepHours() {
            return sleepHours;
        }

        // INSIGHTS DATA: Returns paired mood measurements.
        public List<Double> getMoods() {
            return moods;
        }

        // INSIGHTS DATA: Returns eco tags from this week.
        public List<Integer> getEcoTags() {
            return ecoTags;
        }

        // INSIGHTS DATA: Returns weekly activity counts for the balance wheel.
        public Map<String, Integer> getBalanceCounts() {
            return balanceCounts;
        }
    }
}

final class InsightsService {
    static final double BUDGET_EXPENSE_TO_SAVINGS_LIMIT = 1.0;
    static final double TASK_MIN_COMPLETION_PERCENT = 60.0;
    static final double HABIT_MIN_COMPLETION_PERCENT = 50.0;
    static final double HEALTH_SLEEP_DROP_HOURS = 0.5;
    static final double HEALTH_MOOD_DROP_POINTS = 0.5;
    static final double ECO_SCORE_DROP_THRESHOLD = 0.5;
    static final int NO_ACTIVITY_DAYS = 7;

    private final Database database;

    InsightsService(Database database) {
        this.database = database;
    }

    Map<String, Object> dashboard(String userId, LocalDate today) throws java.sql.SQLException {
        Map<String, Object> result = Insights.analyze(database.loadInsightsData(userId), today);
        Insights.WeeklyData weekly = database.weeklyInsights(userId);
        result.put("pace", Insights.sustainablePace(weekly.getOpenTasks(), weekly.getAverageSleep(),
                weekly.getRestDays(), weekly.getSleepDays()));
        result.put("eco", Insights.ecoSummary(weekly.getEcoTags()));
        result.put("correlation", Insights.sleepMoodCorrelation(weekly.getSleepHours(), weekly.getMoods()));
        result.put("balance", Insights.balanceWheel(weekly.getBalanceCounts()));
        result.put("balanceHasData", !weekly.getBalanceCounts().isEmpty());
        result.put("suggestionFeedback", database.suggestionFeedbackStats(userId));
        result.put("summaryAndAreasToImprove", assess(result, today));
        return result;
    }

    static Map<String, Object> assess(Map<String, Object> data, LocalDate today) {
        List<Map<String, Object>> modules = new ArrayList<>();
        List<String> strengths = new ArrayList<>();
        List<Map<String, Object>> improvements = new ArrayList<>();

        Map<?, ?> budget = mapValue(data.get("budget"));
        List<?> budgetEntries = listValue(budget.get("entries"));
        List<?> currencies = listValue(budget.get("currencies"));
        String budgetIssue = null;
        String budgetStrength = null;
        for (Object value : currencies) {
            Map<?, ?> currency = mapValue(value);
            double income = number(currency.get("income"), 0);
            double expenses = number(currency.get("expenses"), 0);
            double savings = number(currency.get("savings"), income - expenses);
            String code = string(currency.get("currency"), "");
            if (expenses > income || expenses > savings * BUDGET_EXPENSE_TO_SAVINGS_LIMIT) {
                budgetIssue = "In " + code + ", expenses exceed savings or income. Review recurring expenses and set a category limit.";
                break;
            }
            if (budgetStrength == null && savings > 0) {
                budgetStrength = code + " has positive savings after recorded expenses.";
            }
        }
        LocalDate latestBudget = latestDate(budgetEntries, "date");
        if (currencies.isEmpty()) {
            addModule(modules, "Budget", "No data");
        } else if (budgetIssue != null) {
            addModule(modules, "Budget", "Needs attention");
            addImprovement(improvements, "Budget", budgetIssue);
        } else if (isStale(latestBudget, today)) {
            addModule(modules, "Budget", "Needs attention");
            addImprovement(improvements, "Budget", staleSuggestion("budget entry"));
        } else {
            addModule(modules, "Budget", "Good");
            if (budgetStrength != null) strengths.add(budgetStrength);
        }

        Map<?, ?> tasks = mapValue(data.get("tasks"));
        int taskTotal = (int) number(tasks.get("total"), 0);
        int completedTasks = (int) number(tasks.get("completed"), 0);
        int overdueTasks = (int) number(tasks.get("overdue"), 0);
        double completion = number(tasks.get("completionPercent"), 0);
        if (taskTotal == 0) {
            addModule(modules, "Tasks", "No data");
        } else if (overdueTasks > 0 || completion < TASK_MIN_COMPLETION_PERCENT) {
            addModule(modules, "Tasks", "Needs attention");
            String suggestion = overdueTasks > 0
                    ? overdueTasks + " task(s) are overdue. Reschedule or finish those before adding more."
                    : "Completion is " + percent(completion) + "%, below " + percent(TASK_MIN_COMPLETION_PERCENT) +
                            "%. Choose one pending task to finish next.";
            addImprovement(improvements, "Tasks", suggestion);
        } else {
            addModule(modules, "Tasks", "Good");
            strengths.add("Task completion is " + percent(completion) + "% with no overdue tasks.");
        }

        Map<?, ?> health = mapValue(data.get("health"));
        List<?> healthEntries = listValue(health.get("values"));
        Map<?, ?> currentHealth = mapValue(health.get("last7Days"));
        Map<?, ?> previousHealth = mapValue(health.get("previous7Days"));
        int currentHealthCount = (int) number(currentHealth.get("count"), 0);
        double currentSleep = number(currentHealth.get("averageSleep"), 0);
        double previousSleep = number(previousHealth.get("averageSleep"), currentSleep);
        double currentMood = number(currentHealth.get("averageMood"), 0);
        double previousMood = number(previousHealth.get("averageMood"), currentMood);
        boolean sleepDeclined = currentHealthCount > 0 && number(previousHealth.get("count"), 0) > 0 &&
                currentSleep <= previousSleep - HEALTH_SLEEP_DROP_HOURS;
        boolean moodDeclined = currentHealthCount > 0 && number(previousHealth.get("count"), 0) > 0 &&
                currentMood <= previousMood - HEALTH_MOOD_DROP_POINTS;
        LocalDate latestHealth = latestDate(healthEntries, "date");
        if (healthEntries.isEmpty()) {
            addModule(modules, "Health", "No data");
        } else if (sleepDeclined || moodDeclined || isStale(latestHealth, today)) {
            addModule(modules, "Health", "Needs attention");
            String suggestion = sleepDeclined
                    ? "Average sleep dropped by at least " + HEALTH_SLEEP_DROP_HOURS +
                            " hours. Try a consistent bedtime and log another check-in."
                    : moodDeclined
                            ? "Average mood dropped by at least " + HEALTH_MOOD_DROP_POINTS +
                                    " points. Review your recent routine and keep logging check-ins."
                            : staleSuggestion("health check-in");
            addImprovement(improvements, "Health", suggestion);
        } else {
            addModule(modules, "Health", "Good");
            if (currentHealthCount > 0) strengths.add("Recent health check-ins show sleep averaging " +
                    decimal(currentSleep) + " hours and mood " + decimal(currentMood) + "/5.");
        }

        Map<?, ?> meals = mapValue(data.get("meals"));
        List<?> mealEntries = listValue(meals.get("perDay"));
        LocalDate latestMeal = latestDate(mealEntries, "date");
        addActivityModule(modules, strengths, improvements, "Meals", mealEntries, latestMeal, today,
                "Meal logging is recent.", "meal");

        Map<?, ?> notes = mapValue(data.get("notes"));
        List<?> noteEntries = listValue(notes.get("weekly"));
        LocalDate latestNote = date(notes.get("latestDate"));
        addActivityModule(modules, strengths, improvements, "Notes", noteEntries, latestNote, today,
                "Note logging is recent.", "note");

        Map<?, ?> eco = mapValue(data.get("ecologicalFootprint"));
        List<?> ecoEntries = listValue(eco.get("values"));
        LocalDate latestEco = latestDate(ecoEntries, "date");
        Map<?, ?> currentEco = mapValue(eco.get("thisWeek"));
        Map<?, ?> previousEco = mapValue(eco.get("lastWeek"));
        double currentEcoScore = number(currentEco.get("averageTag"), 0);
        double previousEcoScore = number(previousEco.get("averageTag"), currentEcoScore);
        boolean ecoDeclined = number(currentEco.get("count"), 0) > 0 &&
                number(previousEco.get("count"), 0) > 0 &&
                currentEcoScore <= previousEcoScore - ECO_SCORE_DROP_THRESHOLD;
        if (ecoEntries.isEmpty()) {
            addModule(modules, "Ecological Footprint", "No data");
        } else if (ecoDeclined || isStale(latestEco, today)) {
            addModule(modules, "Ecological Footprint", "Needs attention");
            addImprovement(improvements, "Ecological Footprint", ecoDeclined
                    ? "Your average eco tag fell from " + decimal(previousEcoScore) + " to " +
                            decimal(currentEcoScore) + ". Try one more local or reusable option."
                    : staleSuggestion("eco entry"));
        } else {
            addModule(modules, "Ecological Footprint", "Good");
            strengths.add(number(currentEco.get("count"), 0) > 0
                    ? "Your average eco tag is " + decimal(currentEcoScore) + "/3 this week."
                    : "Your ecological entries are recent.");
        }

        assessGoals(mapValue(data.get("goals")), today, modules, strengths, improvements);
        assessHabits(mapValue(data.get("habits")), modules, strengths, improvements);

        int modulesWithData = (int) modules.stream().filter(module -> !"No data".equals(module.get("status"))).count();
        List<String> facts = new ArrayList<>();
        String budgetFact = monthlyBudgetFact(budgetEntries, currencies, today);
        if (budgetFact != null) facts.add(budgetFact);
        if (taskTotal > 0) facts.add("You completed " + percent(completion) + "% of " + taskTotal +
                " tasks; " + overdueTasks + " are overdue.");
        if (currentHealthCount > 0) facts.add("Your last 7 days averaged " + decimal(currentSleep) +
                " hours of sleep and mood " + decimal(currentMood) + "/5.");
        if (number(meals.get("thisWeek"), 0) > 0) facts.add("You logged " +
                (int) number(meals.get("thisWeek"), 0) + " meal-tagged entries this week.");
        if (number(notes.get("thisWeek"), 0) > 0) facts.add("You logged " +
                (int) number(notes.get("thisWeek"), 0) + " notes this week.");
        if (facts.size() > 2) facts = facts.subList(0, 2);

        List<String> summary = new ArrayList<>();
        summary.add("Saved activity is available for " + modulesWithData + " of " + modules.size() + " modules.");
        summary.add(facts.isEmpty() ? "No recent module activity is available to summarize." : facts.get(0));
        if (facts.size() > 1) summary.add(facts.get(1));
        String strengthFacts = String.join(", ", strengths.subList(0, Math.min(2, strengths.size())))
                .replaceAll("\\.+(?=,|$)", "");
        summary.add(strengths.isEmpty() ? "No module currently meets its Good threshold."
                : "Strengths include " + strengthFacts + ".");
        summary.add(improvements.isEmpty() ? "No immediate improvement flags were found."
                : "Next focus: " + improvements.get(0).get("module") + " — " + improvements.get(0).get("suggestion"));

        return mapOf("summary", summary, "strengths", strengths, "areasToImprove", improvements, "modules", modules);
    }

    private static void addActivityModule(List<Map<String, Object>> modules, List<String> strengths,
            List<Map<String, Object>> improvements, String name, List<?> entries, LocalDate latest, LocalDate today,
            String strength, String recordName) {
        if (entries.isEmpty()) {
            addModule(modules, name, "No data");
        } else if (isStale(latest, today)) {
            addModule(modules, name, "Needs attention");
            addImprovement(improvements, name, staleSuggestion(recordName));
        } else {
            addModule(modules, name, "Good");
            strengths.add(strength);
        }
    }

    private static void assessGoals(Map<?, ?> goals, LocalDate today, List<Map<String, Object>> modules,
            List<String> strengths, List<Map<String, Object>> improvements) {
        List<?> entries = listValue(goals.get("goals"));
        if (entries.isEmpty()) {
            addModule(modules, "Goals", "No data");
            addImprovement(improvements, "Goals", "No goals are logged yet. Add one with a measurable target to track progress.");
            return;
        }
        List<String> stagnant = new ArrayList<>();
        for (Object value : entries) {
            Map<?, ?> goal = mapValue(value);
            double progress = number(goal.get("progressPercent"), 0);
            LocalDate updated = date(goal.get("updatedAt"));
            if (progress <= 0 || isStale(updated, today)) {
                stagnant.add(string(goal.get("name"), "A goal"));
            }
        }
        if (!stagnant.isEmpty()) {
            addModule(modules, "Goals", "Needs attention");
            addImprovement(improvements, "Goals", "Update progress for " + String.join(", ", stagnant) +
                    " and set a next milestone.");
        } else {
            addModule(modules, "Goals", "Good");
            strengths.add("All saved goals have progress updates within the last " + NO_ACTIVITY_DAYS + " days.");
        }
    }

    private static void assessHabits(Map<?, ?> habits, List<Map<String, Object>> modules, List<String> strengths,
            List<Map<String, Object>> improvements) {
        List<?> entries = listValue(habits.get("habits"));
        if (entries.isEmpty()) {
            addModule(modules, "Habits", "No data");
            addImprovement(improvements, "Habits", "No habits are logged yet. Add one and check in consistently to build a streak.");
            return;
        }
        boolean hasMetrics = false;
        List<String> behind = new ArrayList<>();
        for (Object value : entries) {
            Map<?, ?> habit = mapValue(value);
            Double rate = nullableNumber(habit.get("completionRate"));
            Double streak = nullableNumber(habit.get("streak"));
            if (rate == null || streak == null) continue;
            hasMetrics = true;
            if (rate < HABIT_MIN_COMPLETION_PERCENT || streak <= 0) {
                behind.add(string(habit.get("name"), "A habit"));
            }
        }
        if (!hasMetrics) {
            addModule(modules, "Habits", "No data");
            addImprovement(improvements, "Habits", "No check-ins are logged yet. Record a check-in to start measuring your streak and rate.");
        } else if (!behind.isEmpty()) {
            addModule(modules, "Habits", "Needs attention");
            addImprovement(improvements, "Habits", "Check in on " + String.join(", ", behind) +
                    "; completion below " + percent(HABIT_MIN_COMPLETION_PERCENT) + "% or a broken streak needs a fresh start.");
        } else {
            addModule(modules, "Habits", "Good");
            strengths.add("Saved habits are at or above " + percent(HABIT_MIN_COMPLETION_PERCENT) +
                    "% completion with active streaks.");
        }
    }

    private static String monthlyBudgetFact(List<?> entries, List<?> currencies, LocalDate today) {
        String month = today.toString().substring(0, 7);
        for (Object currencyValue : currencies) {
            String currency = string(mapValue(currencyValue).get("currency"), "");
            Map<String, Double> savingsByCategory = new TreeMap<>();
            double monthlyIncome = 0;
            double monthlyExpenses = 0;
            boolean hasMonthlyEntries = false;
            for (Object value : entries) {
                Map<?, ?> entry = mapValue(value);
                LocalDate entryDate = date(entry.get("date"));
                if (!currency.equals(entry.get("currency")) || entryDate == null ||
                        entryDate.isAfter(today) || !entryDate.toString().startsWith(month)) continue;
                String type = string(entry.get("type"), "");
                double amount = number(entry.get("amount"), 0);
                String category = string(entry.get("category"), "Other");
                if ("Income".equals(type)) {
                    monthlyIncome += amount;
                    savingsByCategory.merge(category, amount, Double::sum);
                    hasMonthlyEntries = true;
                } else if ("Expense".equals(type)) {
                    monthlyExpenses += amount;
                    savingsByCategory.merge(category, -amount, Double::sum);
                    hasMonthlyEntries = true;
                }
            }
            Map.Entry<String, Double> best = savingsByCategory.entrySet().stream()
                    .filter(entry -> entry.getValue() > 0)
                    .max(Map.Entry.comparingByValue()).orElse(null);
            if (best != null) return "This month, your strongest savings category in " + currency + " is " +
                    best.getKey() + " (" + currency + " " + decimal(best.getValue()) + ").";
            if (hasMonthlyEntries) return "This month in " + currency + ", recorded income was " + currency +
                    " " + decimal(monthlyIncome) + " and expenses were " + currency + " " +
                    decimal(monthlyExpenses) + ".";
        }
        return null;
    }

    private static void addModule(List<Map<String, Object>> modules, String name, String status) {
        modules.add(mapOf("name", name, "status", status));
    }

    private static void addImprovement(List<Map<String, Object>> improvements, String module, String suggestion) {
        improvements.add(mapOf("module", module, "suggestion", suggestion));
    }

    private static Map<String, Object> mapOf(Object... values) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int index = 0; index < values.length; index += 2) {
            result.put((String) values[index], values[index + 1]);
        }
        return result;
    }

    private static String staleSuggestion(String recordName) {
        return "No " + recordName + " has been logged for " + NO_ACTIVITY_DAYS +
                " days. Add a current entry to keep this insight up to date.";
    }

    private static boolean isStale(LocalDate latest, LocalDate today) {
        return latest == null || latest.isAfter(today) ||
                java.time.temporal.ChronoUnit.DAYS.between(latest, today) >= NO_ACTIVITY_DAYS;
    }

    private static LocalDate latestDate(List<?> entries, String field) {
        return entries.stream().map(entry -> date(mapValue(entry).get(field)))
                .filter(java.util.Objects::nonNull).max(LocalDate::compareTo).orElse(null);
    }

    private static LocalDate date(Object value) {
        if (value instanceof LocalDate date) return date;
        if (!(value instanceof String text) || text.length() < 10) return null;
        try {
            return LocalDate.parse(text.substring(0, 10));
        } catch (DateTimeParseException error) {
            return null;
        }
    }

    private static Map<?, ?> mapValue(Object value) {
        return value instanceof Map<?, ?> map ? map : Map.of();
    }

    private static List<?> listValue(Object value) {
        return value instanceof List<?> list ? list : List.of();
    }

    private static double number(Object value, double fallback) {
        return value instanceof Number number ? number.doubleValue() : fallback;
    }

    private static Double nullableNumber(Object value) {
        return value instanceof Number number ? number.doubleValue() : null;
    }

    private static String string(Object value, String fallback) {
        return value instanceof String text && !text.isBlank() ? text : fallback;
    }

    private static String decimal(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static String percent(double value) {
        return String.format(Locale.ROOT, "%.0f", value);
    }
}