package lumen;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

// INSIGHTS: Calculates the four weekly summaries shown on the dashboard.
public final class Insights {
    private static final String[] AREAS = {
            "Health", "Career", "Finance", "Relationships",
            "Growth", "Fun", "Environment", "Rest"
    };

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