package lumen;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// SUGGESTIONS: Generates explainable suggestions from local planner data.
public final class SuggestionService {
    static final int WAKING_START_HOUR = 8;
    static final int WAKING_END_HOUR = 22;
    static final int MIN_GAP_MINUTES = 15;
    static final int SHORT_GAP_MAX_MINUTES = 30;
    static final int OUTDOOR_GAP_MINUTES = 30;
    static final int LONG_GAP_MINUTES = 60;
    static final int DEFAULT_EVENT_MINUTES = 30;
    static final int DEFAULT_TASK_MINUTES = 30;
    private static final Pattern TASK_DATE = Pattern.compile("\\b(\\d{4}-\\d{2}-\\d{2})\\b");
    private static final Pattern TASK_TIME = Pattern.compile(
            "\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b", Pattern.CASE_INSENSITIVE);
    private static final Set<String> SUGGESTION_KEYS = Set.of("outdoor", "quick", "focus", "meal");

    public Map<String, Object> suggest(List<Database.CaptureRecord> captures,
            LocalDateTime now, Set<String> handledKeys) {
        Gap gap = findNextGap(captures, now);
        List<Map<String, Object>> suggestions = new ArrayList<>();
        Set<String> handled = handledKeys == null ? Set.of() : new HashSet<>(handledKeys);
        if (gap != null) {
            String reason = gapReason(gap);
            if (gap.minutes >= OUTDOOR_GAP_MINUTES && hasOutdoorOrHealthPlan(captures) &&
                    !handled.contains("outdoor")) {
                String activity = findOutdoorOrHealthPlan(captures);
                String title = isWalkOrExercise(activity)
                        ? "You have " + gap.minutes + " free minutes; go for the " +
                                lowercaseFirst(activity) + " you planned."
                        : "Use this free time to take a small step on " + activity + ".";
                suggestions.add(suggestion("outdoor", title, reason, null));
            }
            if (gap.minutes <= SHORT_GAP_MAX_MINUTES && !handled.contains("quick")) {
                String planned = findQuickPlan(captures);
                String title = planned.isEmpty()
                        ? "Use this short gap to log a quick health check-in."
                        : "Use this short gap to " + planned + ".";
                suggestions.add(suggestion("quick", title, reason, null));
            }
            if (gap.minutes >= LONG_GAP_MINUTES && !handled.contains("focus")) {
                String planned = findGoalOrTask(captures);
                String title = planned.isEmpty()
                        ? "You have time for a focus session or a small goal step."
                        : "Use this long gap for a focus session on " + planned + " or a goal step.";
                suggestions.add(suggestion("focus", title, reason, "focus"));
            }
            String mealType = nearMealTime(now.toLocalTime());
            if (!mealType.isEmpty() && !hasMealForToday(captures, now.toLocalDate(), mealType) &&
                    !handled.contains("meal")) {
                String plannedMeal = findMealPlan(captures, now.toLocalDate());
                String title = plannedMeal.isEmpty()
                        ? "No " + mealType.toLowerCase(Locale.ROOT) +
                                " is logged yet; plan or log one during this free time."
                        : "No " + mealType.toLowerCase(Locale.ROOT) +
                                " is logged yet; work on your saved meal plan \"" + plannedMeal + "\".";
                suggestions.add(suggestion("meal", title, reason, "meals"));
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("gap", gap == null ? null : gap.asMap());
        result.put("suggestions", suggestions.subList(0, Math.min(3, suggestions.size())));
        return result;
    }

    static boolean isValidSuggestionKey(String key) {
        return SUGGESTION_KEYS.contains(key);
    }

    private static Map<String, Object> suggestion(String id, String title, String reason, String targetView) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("title", title);
        result.put("reason", reason);
        if (targetView != null) result.put("targetView", targetView);
        return result;
    }

    private static String gapReason(Gap gap) {
        return "Gap: " + gap.minutes + " min";
    }

    private static Gap findNextGap(List<Database.CaptureRecord> captures, LocalDateTime now) {
        LocalDate date = now.toLocalDate();
        LocalDateTime wakingStart = date.atTime(WAKING_START_HOUR, 0);
        LocalDateTime wakingEnd = date.atTime(WAKING_END_HOUR, 0);
        LocalDateTime cursor = now.isAfter(wakingStart) ? now : wakingStart;
        if (!cursor.isBefore(wakingEnd)) return null;

        List<BusyInterval> intervals = new ArrayList<>();
        for (Database.CaptureRecord capture : captures) {
            LocalDateTime start = capture.getType().equals("Event")
                    ? eventStart(capture.getDetails())
                    : capture.getType().equals("Task") && !capture.isCompleted()
                            ? taskStart(capture.getDetails(), capture.getCreatedAt()) : null;
            if (start == null || !start.toLocalDate().equals(date)) continue;
            int duration = duration(capture.getDetails(),
                    capture.getType().equals("Event") ? DEFAULT_EVENT_MINUTES : DEFAULT_TASK_MINUTES);
            LocalDateTime end = start.plusMinutes(duration);
            if (!end.isAfter(wakingStart) || !start.isBefore(wakingEnd)) continue;
            intervals.add(new BusyInterval(start.isBefore(wakingStart) ? wakingStart : start,
                    end.isAfter(wakingEnd) ? wakingEnd : end));
        }
        intervals.sort(Comparator.comparing(interval -> interval.start));
        for (BusyInterval interval : intervals) {
            if (!interval.end.isAfter(cursor)) continue;
            if (interval.start.isAfter(cursor)) {
                Gap gap = gap(cursor, interval.start.isBefore(wakingEnd) ? interval.start : wakingEnd, now);
                if (gap != null) return gap;
            }
            if (interval.end.isAfter(cursor)) cursor = interval.end;
            if (!cursor.isBefore(wakingEnd)) return null;
        }
        return gap(cursor, wakingEnd, now);
    }

    private static Gap gap(LocalDateTime start, LocalDateTime end, LocalDateTime now) {
        long minutes = Duration.between(start, end).toMinutes();
        if (minutes < MIN_GAP_MINUTES) return null;
        return new Gap(start, end, (int) minutes, !start.isAfter(now));
    }

    private static LocalDateTime eventStart(String details) {
        String when = detailValue(details, "when");
        try {
            return LocalDateTime.parse(when);
        } catch (DateTimeParseException e) {
            try {
                return LocalDateTime.parse(when.replace(' ', 'T'));
            } catch (DateTimeParseException ignored) {
                return null;
            }
        }
    }

    private static LocalDateTime taskStart(String details, String createdAt) {
        Matcher timeMatch = TASK_TIME.matcher(details);
        LocalTime time = null;
        while (timeMatch.find()) {
            String marker = timeMatch.group(3);
            if (marker == null && timeMatch.group(2) == null) continue;
            int hour = Integer.parseInt(timeMatch.group(1));
            int minute = timeMatch.group(2) == null ? 0 : Integer.parseInt(timeMatch.group(2));
            if (marker != null) {
                if (hour < 1 || hour > 12) continue;
                hour = hour % 12 + (marker.equalsIgnoreCase("pm") ? 12 : 0);
            }
            try {
                time = LocalTime.of(hour, minute);
                break;
            } catch (java.time.DateTimeException ignored) {
                return null;
            }
        }
        if (time == null) return null;

        Matcher dateMatch = TASK_DATE.matcher(details);
        LocalDate date;
        try {
            date = dateMatch.find() ? LocalDate.parse(dateMatch.group(1)) :
                    LocalDate.parse(createdAt.substring(0, 10));
        } catch (DateTimeParseException | IndexOutOfBoundsException e) {
            return null;
        }
        return date.atTime(time);
    }

    private static int duration(String details, int fallback) {
        String value = detailValue(details, "duration");
        if (value.isEmpty()) return fallback;
        try {
            int parsed = Integer.parseInt(value);
            return parsed >= 1 && parsed <= 720 ? parsed : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String detailValue(String details, String key) {
        for (String part : String.valueOf(details).split("[;\\n]")) {
            String item = part.trim();
            int equals = item.indexOf('=');
            if (equals > 0 && item.substring(0, equals).trim().equalsIgnoreCase(key)) {
                return item.substring(equals + 1).trim();
            }
        }
        return "";
    }

    private static boolean hasOutdoorOrHealthPlan(List<Database.CaptureRecord> captures) {
        return !findOutdoorOrHealthPlan(captures).isEmpty();
    }

    private static String findOutdoorOrHealthPlan(List<Database.CaptureRecord> captures) {
        for (Database.CaptureRecord capture : captures) {
            String title = capture.getTitle();
            if (capture.getType().equals("Goal") || capture.getType().equals("Habit") ||
                    (capture.getType().equals("HealthEntry") && isWalkOrExercise(title))) return title;
        }
        return "";
    }

    private static boolean isWalkOrExercise(String title) {
        String normalized = title.toLowerCase(Locale.ROOT);
        return normalized.contains("walk") || normalized.contains("exercise") ||
                normalized.contains("workout") || normalized.contains("run");
    }

    private static String lowercaseFirst(String value) {
        if (value.isEmpty()) return value;
        return value.substring(0, 1).toLowerCase(Locale.ROOT) + value.substring(1);
    }

    private static String findQuickPlan(List<Database.CaptureRecord> captures) {
        for (Database.CaptureRecord capture : captures) {
            if (capture.getType().equals("Task") && !capture.isCompleted()) {
                return "take one step on \"" + capture.getTitle() + "\"";
            }
        }
        for (Database.CaptureRecord capture : captures) {
            if (capture.getType().equals("Habit")) return "check in on \"" + capture.getTitle() + "\"";
        }
        return "";
    }

    private static String findGoalOrTask(List<Database.CaptureRecord> captures) {
        for (Database.CaptureRecord capture : captures) {
            if (capture.getType().equals("Goal")) return "\"" + capture.getTitle() + "\"";
        }
        for (Database.CaptureRecord capture : captures) {
            if (capture.getType().equals("Task") && !capture.isCompleted()) return "\"" + capture.getTitle() + "\"";
        }
        return "";
    }

    private static String findMealPlan(List<Database.CaptureRecord> captures, LocalDate today) {
        for (Database.CaptureRecord capture : captures) {
            String title = capture.getTitle().toLowerCase(Locale.ROOT);
            if (((capture.getType().equals("Task") && !capture.isCompleted()) ||
                    capture.getType().equals("Note")) &&
                    (title.contains("meal") || title.contains("cook") || title.contains("prep"))) {
                return capture.getTitle();
            }
        }
        for (Database.CaptureRecord capture : captures) {
            if (!capture.getType().equals("Meal")) continue;
            String date = detailValue(capture.getDetails(), "date");
            if (date.isEmpty()) date = datePart(capture.getCreatedAt());
            try {
                if (LocalDate.parse(date).isAfter(today)) return capture.getTitle();
            } catch (DateTimeParseException ignored) {
                // Invalid legacy meal dates are not treated as planned meals.
            }
        }
        return "";
    }

    private static String nearMealTime(LocalTime time) {
        int hour = time.getHour();
        if (hour >= 7 && hour < 10) return "Breakfast";
        if (hour >= 11 && hour < 14) return "Lunch";
        if (hour >= 17 && hour < 20) return "Dinner";
        return "";
    }

    private static boolean hasMealForToday(List<Database.CaptureRecord> captures, LocalDate today, String mealType) {
        for (Database.CaptureRecord capture : captures) {
            if (!capture.getType().equals("Meal")) continue;
            String date = detailValue(capture.getDetails(), "date");
            if (date.isEmpty()) date = datePart(capture.getCreatedAt());
            if (!today.toString().equals(date)) continue;
            String savedType = detailValue(capture.getDetails(), "mealType");
            if (savedType.isEmpty() || savedType.equalsIgnoreCase(mealType)) return true;
        }
        return false;
    }

    private static String datePart(String value) {
        return value == null || value.length() < 10 ? "" : value.substring(0, 10);
    }

    private static final class Gap {
        private final LocalDateTime start;
        private final LocalDateTime end;
        private final int minutes;
        private final boolean current;

        private Gap(LocalDateTime start, LocalDateTime end, int minutes, boolean current) {
            this.start = start;
            this.end = end;
            this.minutes = minutes;
            this.current = current;
        }

        private Map<String, Object> asMap() {
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("start", start.toLocalTime().toString());
            value.put("end", end.toLocalTime().toString());
            value.put("minutes", minutes);
            value.put("current", current);
            value.put("label", current ? "Current free time" : "Next free time");
            return value;
        }
    }

    private static final class BusyInterval {
        private final LocalDateTime start;
        private final LocalDateTime end;

        private BusyInterval(LocalDateTime start, LocalDateTime end) {
            this.start = start;
            this.end = end;
        }
    }

}
