package lumen;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// DATABASE: Opens SQLite connections and stores users and their captures.
public final class Database {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final String url;

    // DATABASE: Creates the database folder and tables on first use.
    public Database(Path file) throws SQLException {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
        } catch (java.io.IOException e) {
            throw new SQLException("Could not create database directory.", e);
        }
        url = "jdbc:sqlite:" + file.toAbsolutePath();
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS users (" +
                    "id TEXT PRIMARY KEY, username TEXT NOT NULL COLLATE NOCASE UNIQUE, " +
                    "email TEXT NOT NULL COLLATE NOCASE UNIQUE, passwordHash TEXT NOT NULL, salt TEXT NOT NULL)");
            statement.execute("CREATE TABLE IF NOT EXISTS captures (" +
                    "id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, " +
                    "type TEXT NOT NULL, title TEXT NOT NULL, details TEXT NOT NULL, created_at TEXT NOT NULL, " +
                    "completed INTEGER NOT NULL DEFAULT 0)");
            if (!hasCaptureColumn(connection, "completed")) {
                statement.execute("ALTER TABLE captures ADD COLUMN completed INTEGER NOT NULL DEFAULT 0");
            }
            statement.execute("CREATE TABLE IF NOT EXISTS daily_checkins (" +
                    "user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, entry_date TEXT NOT NULL, " +
                    "sleep_hours REAL NOT NULL, mood INTEGER NOT NULL, rest_day INTEGER NOT NULL, " +
                    "PRIMARY KEY(user_id, entry_date))");
            statement.execute("CREATE TABLE IF NOT EXISTS eco_entries (" +
                    "id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, " +
                    "entry_date TEXT NOT NULL, item_type TEXT NOT NULL, label TEXT NOT NULL, eco_tag INTEGER NOT NULL)");
            statement.execute("CREATE TABLE IF NOT EXISTS balance_entries (" +
                    "user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, entry_date TEXT NOT NULL, " +
                    "area TEXT NOT NULL, activity_count INTEGER NOT NULL, PRIMARY KEY(user_id, entry_date, area))");
        }
    }

    // DATABASE: Checks whether an older captures table needs its completion column.
    private boolean hasCaptureColumn(Connection connection, String columnName) throws SQLException {
        try (Statement statement = connection.createStatement();
             var result = statement.executeQuery("PRAGMA table_info(captures)")) {
            while (result.next()) {
                if (columnName.equals(result.getString("name"))) return true;
            }
        }
        return false;
    }

    // ACCOUNTS: Stores a new account with a random password salt.
    public String createUser(String username, String email, String password)
            throws SQLException, DuplicateAccountException {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        String id = UUID.randomUUID().toString();
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "INSERT INTO users(id, username, email, passwordHash, salt) VALUES(?, ?, ?, ?, ?)")) {
            statement.setString(1, id);
            statement.setString(2, username.trim());
            statement.setString(3, email.trim());
            statement.setString(4, hash(password, salt));
            statement.setString(5, Base64.getEncoder().encodeToString(salt));
            statement.executeUpdate();
            return id;
        } catch (SQLException e) {
            if (e.getErrorCode() == 19 || (e.getMessage() != null && e.getMessage().contains("UNIQUE constraint failed"))) {
                throw new DuplicateAccountException();
            }
            throw e;
        }
    }

    // ACCOUNTS: Returns the matching user ID, or null when credentials are invalid.
    public String authenticate(String email, String password) throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "SELECT id, passwordHash, salt FROM users WHERE email = ? COLLATE NOCASE")) {
            statement.setString(1, email.trim());
            try (var result = statement.executeQuery()) {
                if (!result.next()) return null;
                byte[] salt = Base64.getDecoder().decode(result.getString("salt"));
                byte[] expected = result.getString("passwordHash").getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                byte[] actual = hash(password, salt).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                if (MessageDigest.isEqual(expected, actual)) return result.getString("id");
                return null;
            }
        }
    }

    // ACCOUNTS: Changes the password only when the old password is correct.
    public boolean changePassword(String userId, String oldPassword, String newPassword) throws SQLException {
        try (Connection connection = open();
             var select = connection.prepareStatement("SELECT passwordHash, salt FROM users WHERE id = ?")) {
            select.setString(1, userId);
            try (var result = select.executeQuery()) {
                if (!result.next()) return false;
                byte[] oldSalt = Base64.getDecoder().decode(result.getString("salt"));
                byte[] expected = result.getString("passwordHash").getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                byte[] actual = hash(oldPassword, oldSalt).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                if (!MessageDigest.isEqual(expected, actual)) return false;
            }
        }
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        try (Connection connection = open();
             var update = connection.prepareStatement(
                     "UPDATE users SET passwordHash = ?, salt = ? WHERE id = ?")) {
            update.setString(1, hash(newPassword, salt));
            update.setString(2, Base64.getEncoder().encodeToString(salt));
            update.setString(3, userId);
            return update.executeUpdate() == 1;
        }
    }

    // OWNERSHIP: Saves each capture under the signed-in user's ID.
    public void saveCapture(String userId, Item item, String type, String details) throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "INSERT INTO captures(id, user_id, type, title, details, created_at) VALUES(?, ?, ?, ?, ?, ?)")) {
            statement.setString(1, item.getId());
            statement.setString(2, userId);
            statement.setString(3, type);
            statement.setString(4, item.getTitle());
            statement.setString(5, details);
            statement.setString(6, item.getCreatedAt().toString());
            statement.executeUpdate();
        }
    }

    // OWNERSHIP: Returns only captures belonging to the requested user.
    public List<CaptureRecord> listCaptures(String userId) throws SQLException {
        List<CaptureRecord> captures = new ArrayList<>();
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "SELECT id, type, title, details, completed FROM captures WHERE user_id = ? ORDER BY created_at DESC")) {
            statement.setString(1, userId);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    captures.add(new CaptureRecord(result.getString("id"), result.getString("type"),
                            result.getString("title"), result.getString("details"),
                            result.getInt("completed") == 1));
                }
            }
        }
        return captures;
    }

    // TASKS: Marks a capture complete only when it belongs to the requesting user.
    public boolean completeCapture(String userId, String captureId) throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "UPDATE captures SET completed = 1 WHERE user_id = ? AND id = ? AND type = 'Task'")) {
            statement.setString(1, userId);
            statement.setString(2, captureId);
            return statement.executeUpdate() == 1;
        }
    }

    // INSIGHTS: Saves one user's sleep, mood, and rest-day check-in.
    public void saveDailyCheckIn(String userId, String date, double sleep, int mood, boolean restDay)
            throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "INSERT INTO daily_checkins(user_id, entry_date, sleep_hours, mood, rest_day) VALUES(?, ?, ?, ?, ?) " +
                             "ON CONFLICT(user_id, entry_date) DO UPDATE SET sleep_hours=excluded.sleep_hours, " +
                             "mood=excluded.mood, rest_day=excluded.rest_day")) {
            statement.setString(1, userId);
            statement.setString(2, date);
            statement.setDouble(3, sleep);
            statement.setInt(4, mood);
            statement.setInt(5, restDay ? 1 : 0);
            statement.executeUpdate();
        }
    }

    // INSIGHTS: Saves an eco tag for one meal or purchase.
    public void saveEcoEntry(String userId, String date, String type, String label, int tag) throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "INSERT INTO eco_entries(id, user_id, entry_date, item_type, label, eco_tag) VALUES(?, ?, ?, ?, ?, ?)")) {
            statement.setString(1, UUID.randomUUID().toString());
            statement.setString(2, userId);
            statement.setString(3, date);
            statement.setString(4, type);
            statement.setString(5, label);
            statement.setInt(6, tag);
            statement.executeUpdate();
        }
    }

    // INSIGHTS: Saves weekly activity counts for the eight balance areas.
    public void saveBalanceCounts(String userId, String date, Map<String, Integer> counts) throws SQLException {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try (var delete = connection.prepareStatement(
                    "DELETE FROM balance_entries WHERE user_id = ? AND entry_date = ?");
                 var insert = connection.prepareStatement(
                         "INSERT INTO balance_entries(user_id, entry_date, area, activity_count) VALUES(?, ?, ?, ?)")) {
                delete.setString(1, userId);
                delete.setString(2, date);
                delete.executeUpdate();
                for (Map.Entry<String, Integer> entry : counts.entrySet()) {
                    insert.setString(1, userId);
                    insert.setString(2, date);
                    insert.setString(3, entry.getKey());
                    insert.setInt(4, entry.getValue());
                    insert.executeUpdate();
                }
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    // INSIGHTS: Loads the signed-in user's inputs from the current seven days.
    public Insights.WeeklyData weeklyInsights(String userId) throws SQLException {
        try (Connection connection = open()) {
            int openTasks = readInt(connection,
                    "SELECT COUNT(*) FROM captures WHERE user_id = ? AND type = 'Task' AND completed = 0 " +
                            "AND date(created_at) >= date('now', '-6 days')", userId);
            double averageSleep = readDouble(connection,
                    "SELECT AVG(sleep_hours) FROM daily_checkins WHERE user_id = ? " +
                            "AND entry_date >= date('now', '-6 days')", userId);
            int restDays = readInt(connection,
                    "SELECT COUNT(*) FROM daily_checkins WHERE user_id = ? AND rest_day = 1 " +
                            "AND entry_date >= date('now', '-6 days')", userId);
            int sleepDays = readInt(connection,
                    "SELECT COUNT(*) FROM daily_checkins WHERE user_id = ? " +
                            "AND entry_date >= date('now', '-6 days')", userId);
            List<Double> sleepHours = new ArrayList<>();
            List<Double> moods = new ArrayList<>();
            List<Integer> ecoTags = new ArrayList<>();
            HashMap<String, Integer> balanceCounts = new HashMap<>();
            readDailyPairs(connection, userId, sleepHours, moods);
            readEcoTags(connection, userId, ecoTags);
            readBalanceCounts(connection, userId, balanceCounts);
            return new Insights.WeeklyData(openTasks, averageSleep, restDays, sleepDays,
                    sleepHours, moods, ecoTags, balanceCounts);
        }
    }

    // INSIGHTS: Reads one integer result from a user-scoped query.
    private int readInt(Connection connection, String sql, String userId) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, userId);
            try (var result = statement.executeQuery()) {
                result.next();
                return result.getInt(1);
            }
        }
    }

    // INSIGHTS: Reads one decimal result from a user-scoped query.
    private double readDouble(Connection connection, String sql, String userId) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, userId);
            try (var result = statement.executeQuery()) {
                result.next();
                return result.getDouble(1);
            }
        }
    }

    // INSIGHTS: Reads same-day sleep and mood pairs for correlation.
    private void readDailyPairs(Connection connection, String userId, List<Double> sleepHours, List<Double> moods)
            throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT sleep_hours, mood FROM daily_checkins WHERE user_id = ? " +
                        "AND entry_date >= date('now', '-6 days') ORDER BY entry_date")) {
            statement.setString(1, userId);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    sleepHours.add(result.getDouble("sleep_hours"));
                    moods.add((double) result.getInt("mood"));
                }
            }
        }
    }

    // INSIGHTS: Reads eco tags for meals and purchases from the current week.
    private void readEcoTags(Connection connection, String userId, List<Integer> ecoTags) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT eco_tag FROM eco_entries WHERE user_id = ? AND entry_date >= date('now', '-6 days')")) {
            statement.setString(1, userId);
            try (var result = statement.executeQuery()) {
                while (result.next()) ecoTags.add(result.getInt("eco_tag"));
            }
        }
    }

    // INSIGHTS: Adds each area's weekly activity counts to the supplied map.
    private void readBalanceCounts(Connection connection, String userId, Map<String, Integer> counts)
            throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT area, SUM(activity_count) AS total FROM balance_entries " +
                        "WHERE user_id = ? AND entry_date >= date('now', '-6 days') GROUP BY area")) {
            statement.setString(1, userId);
            try (var result = statement.executeQuery()) {
                while (result.next()) counts.put(result.getString("area"), result.getInt("total"));
            }
        }
    }

    // JDBC: Enables SQLite foreign keys for every connection.
    private Connection open() throws SQLException {
        Connection connection = DriverManager.getConnection(url);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
        }
        return connection;
    }

    // PASSWORDS: Hashes the password together with its random salt.
    private static String hash(String password, byte[] salt) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt);
            return Base64.getEncoder().encodeToString(
                    digest.digest(password.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available.", e);
        }
    }

    // DATA MODEL: Holds the small set of fields shown for a saved capture.
    public static final class CaptureRecord {
        private final String id;
        private final String type;
        private final String title;
        private final String details;
        private final boolean completed;

        // DATA MODEL: Creates a capture row for display.
        public CaptureRecord(String id, String type, String title, String details, boolean completed) {
            this.id = id;
            this.type = type;
            this.title = title;
            this.details = details;
            this.completed = completed;
        }

        // DATA MODEL: Returns the capture ID.
        public String getId() {
            return id;
        }

        // DATA MODEL: Returns the capture type.
        public String getType() {
            return type;
        }

        // DATA MODEL: Returns the capture title.
        public String getTitle() {
            return title;
        }

        // DATA MODEL: Returns the capture details.
        public String getDetails() {
            return details;
        }

        // DATA MODEL: Reports whether a task has been completed.
        public boolean isCompleted() {
            return completed;
        }
    }
}