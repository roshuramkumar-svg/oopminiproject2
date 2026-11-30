package lumen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

// INSIGHTS TESTS: Checks weekly scores, correlations, and balance areas.
class InsightsTest {
    // SUSTAINABLE PACE: Checks risk bands and missing sleep data.
    @Test
    void scoresSustainablePace() {
        assertTrue(Insights.sustainablePace(0, 7, 2, 7).startsWith("Low"));
        assertTrue(Insights.sustainablePace(6, 7, 2, 7).startsWith("Medium"));
        assertTrue(Insights.sustainablePace(12, 7, 2, 7).startsWith("High"));
        assertTrue(Insights.sustainablePace(0, 0, 0, 0).contains("Add sleep check-ins"));
    }

    // ECO SCORE: Averages tags and gives a weekly suggestion.
    @Test
    void summarizesEcoTags() {
        assertTrue(Insights.ecoSummary(Arrays.asList(1, 3)).contains("2.0/3"));
        assertTrue(Insights.ecoSummary(new ArrayList<Integer>()).contains("No eco entries"));
    }

    // CORRELATION: Requires seven pairs and describes positive correlation.
    @Test
    void describesSleepMoodCorrelation() {
        assertTrue(Insights.sleepMoodCorrelation(
                Arrays.asList(1d, 2d, 3d, 4d, 5d, 6d, 7d),
                Arrays.asList(1d, 2d, 3d, 4d, 5d, 6d, 7d)).contains("better mood"));
        assertTrue(Insights.sleepMoodCorrelation(
                Arrays.asList(1d, 2d, 3d), Arrays.asList(1d, 2d, 3d)).contains("at least 7 days"));
    }

    // BALANCE WHEEL: Returns all areas and clamps their scores to zero through ten.
    @Test
    void scoresEightBalanceAreas() {
        HashMap<String, Integer> counts = new HashMap<>();
        counts.put("Health", 12);
        counts.put("Finance", -2);
        HashMap<String, Integer> scores = Insights.balanceWheel(counts);
        assertEquals(8, scores.size());
        assertEquals(10, scores.get("Health"));
        assertEquals(0, scores.get("Finance"));
        assertEquals(0, scores.get("Career"));
    }
}