package lumen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// DATABASE TESTS: Checks account storage, passwords, and user-owned rows.
class DatabaseTest {
    @TempDir
    Path tempDir;

    private Database database;
    private Path file;

    // TEST SETUP: Creates a fresh database for each test.
    @BeforeEach
    void setUp() throws SQLException {
        file = tempDir.resolve("lumen.db");
        database = new Database(file);
    }

    // PASSWORDS: Confirms account passwords are salted and verified.
    @Test
    void storesSaltedPasswordAndAuthenticates() throws SQLException, DuplicateAccountException {
        String userId = database.createUser("alice", "alice@example.test", "password1");
        assertEquals(userId, database.authenticate("ALICE@EXAMPLE.TEST", "password1"));
        assertTrue(database.authenticate("alice@example.test", "incorrect") == null);
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + file);
             var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT passwordHash, salt FROM users WHERE id = '" + userId + "'")) {
            assertTrue(result.next());
            assertFalse(result.getString("passwordHash").equals("password1"));
            assertTrue(result.getString("salt").length() >= 20);
        }
    }

    // ACCOUNTS: Rejects usernames that differ only by letter case.
    @Test
    void rejectsDuplicateUsernamesRegardlessOfCase() throws SQLException, DuplicateAccountException {
        database.createUser("Alice", "alice@example.test", "password1");
        try {
            database.createUser("alice", "other@example.test", "password2");
            fail("Expected the duplicate username to be rejected.");
        } catch (DuplicateAccountException expected) {
            assertTrue(expected.getMessage().contains("already in use"));
        }
    }

    // PASSWORDS: Changes the password only when the old password is correct.
    @Test
    void changesPasswordOnlyWhenOldPasswordMatches() throws SQLException, DuplicateAccountException {
        String userId = database.createUser("alice", "alice@example.test", "password1");
        assertFalse(database.changePassword(userId, "wrongpass", "password2"));
        assertTrue(database.changePassword(userId, "password1", "password2"));
        assertTrue(database.authenticate("alice@example.test", "password1") == null);
        assertEquals(userId, database.authenticate("alice@example.test", "password2"));
    }

    // OWNERSHIP: Keeps each account's saved captures private.
    @Test
    void associatesEveryCaptureWithItsOwner() throws Exception {
        String ownerId = database.createUser("alice", "alice@example.test", "password1");
        String otherId = database.createUser("bob", "bob@example.test", "password2");
        Item item = new Task("Call mom", "tomorrow", Priority.HIGH);
        database.saveCapture(ownerId, item, "Task", "tomorrow - high priority");
        database.saveCapture(otherId, new Task("Private task", "", Priority.LOW), "Task", "low priority");
        assertEquals(1, database.listCaptures(ownerId).size());
        assertEquals("Call mom", database.listCaptures(ownerId).get(0).getTitle());
        assertEquals(1, database.listCaptures(otherId).size());
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + file);
             var statement = connection.prepareStatement("SELECT user_id FROM captures WHERE id = ?")) {
            statement.setString(1, item.getId());
            try (var result = statement.executeQuery()) {
                assertTrue(result.next());
                assertEquals(ownerId, result.getString("user_id"));
            }
        }
    }

    // INSIGHTS: Loads only the signed-in user's weekly history and task state.
    @Test
    void storesAndScopesWeeklyInsightEntries() throws Exception {
        String ownerId = database.createUser("alice", "alice@example.test", "password1");
        String otherId = database.createUser("bob", "bob@example.test", "password2");
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        for (int day = 0; day < 7; day++) {
            database.saveDailyCheckIn(ownerId, today.minusDays(day).toString(), 7 + day % 2, 3 + day % 2, day == 0);
        }
        database.saveEcoEntry(ownerId, today.toString(), "Meal", "local produce", 3);
        HashMap<String, Integer> counts = new HashMap<>();
        counts.put("Health", 12);
        database.saveBalanceCounts(ownerId, today.toString(), counts);
        Task task = new Task("Call mom", "", Priority.MEDIUM);
        database.saveCapture(ownerId, task, "Task", "medium priority");

        Insights.WeeklyData data = database.weeklyInsights(ownerId);
        assertEquals(1, data.getOpenTasks());
        assertEquals(7, data.getSleepDays());
        assertEquals(1, data.getRestDays());
        assertEquals(1, data.getEcoTags().size());
        assertEquals(12, data.getBalanceCounts().get("Health"));
        assertEquals(0, database.weeklyInsights(otherId).getSleepDays());
        assertTrue(database.completeCapture(ownerId, task.getId()));
        assertEquals(0, database.weeklyInsights(ownerId).getOpenTasks());
    }
}