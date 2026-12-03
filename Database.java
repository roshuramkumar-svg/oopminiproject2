package lumen;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// DATABASE: Opens SQLite connections and stores user-owned planner and focus data.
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
                    "completed INTEGER NOT NULL DEFAULT 0, deleted INTEGER NOT NULL DEFAULT 0)");
            if (!hasColumn(connection, "captures", "completed")) {
                statement.execute("ALTER TABLE captures ADD COLUMN completed INTEGER NOT NULL DEFAULT 0");
            }
            if (!hasColumn(connection, "captures", "deleted")) {
                statement.execute("ALTER TABLE captures ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0");
            }
            statement.execute("CREATE TABLE IF NOT EXISTS daily_checkins (" +
                    "user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, entry_date TEXT NOT NULL, " +
                    "sleep_hours REAL NOT NULL, mood INTEGER NOT NULL, rest_day INTEGER NOT NULL, deleted INTEGER NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(user_id, entry_date))");
            if (!hasColumn(connection, "daily_checkins", "deleted")) {
                statement.execute("ALTER TABLE daily_checkins ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0");
            }
            statement.execute("CREATE TABLE IF NOT EXISTS eco_entries (" +
                    "id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, " +
                    "entry_date TEXT NOT NULL, item_type TEXT NOT NULL, label TEXT NOT NULL, eco_tag INTEGER NOT NULL, " +
                    "deleted INTEGER NOT NULL DEFAULT 0)");
            if (!hasColumn(connection, "eco_entries", "deleted")) {
                statement.execute("ALTER TABLE eco_entries ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0");
            }
            statement.execute("CREATE TABLE IF NOT EXISTS balance_entries (" +
                    "user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, entry_date TEXT NOT NULL, " +
                    "area TEXT NOT NULL, activity_count INTEGER NOT NULL, deleted INTEGER NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(user_id, entry_date, area))");
            if (!hasColumn(connection, "balance_entries", "deleted")) {
                statement.execute("ALTER TABLE balance_entries ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0");
            }
            statement.execute("CREATE TABLE IF NOT EXISTS budget_entries (" +
                    "id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, " +
                    "amount TEXT NOT NULL, currency TEXT NOT NULL DEFAULT 'AED', description TEXT NOT NULL DEFAULT '', " +
                    "type TEXT NOT NULL DEFAULT 'Expense', category TEXT NOT NULL DEFAULT 'Other', entry_date TEXT NOT NULL DEFAULT '')");
            addBudgetColumn(connection, statement, "currency", "TEXT NOT NULL DEFAULT 'AED'");
            addBudgetColumn(connection, statement, "description", "TEXT NOT NULL DEFAULT ''");
            addBudgetColumn(connection, statement, "type", "TEXT NOT NULL DEFAULT 'Expense'");
            addBudgetColumn(connection, statement, "category", "TEXT NOT NULL DEFAULT 'Other'");
            addBudgetColumn(connection, statement, "entry_date", "TEXT NOT NULL DEFAULT ''");
            statement.execute("UPDATE budget_entries SET currency='AED' WHERE currency IS NULL OR trim(currency)=''");
            statement.execute("UPDATE budget_entries SET description='' WHERE description IS NULL");
            statement.execute("UPDATE budget_entries SET type='Expense' WHERE type IS NULL OR trim(type)=''");
            statement.execute("UPDATE budget_entries SET category='Other' WHERE category IS NULL OR trim(category)=''");
            statement.execute("UPDATE budget_entries SET entry_date=date('now') WHERE entry_date IS NULL OR trim(entry_date)=''");
            statement.execute("CREATE TABLE IF NOT EXISTS buddies (" +
                    "id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, " +
                    "name TEXT NOT NULL, status TEXT NOT NULL CHECK(status IN ('pending','active')), " +
                    "date_added TEXT NOT NULL, deleted INTEGER NOT NULL DEFAULT 0)");
            statement.execute("CREATE TABLE IF NOT EXISTS shared_goals (" +
                    "id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, " +
                    "buddy_id TEXT NOT NULL, capture_id TEXT NOT NULL, partner_progress INTEGER NOT NULL DEFAULT 0, " +
                    "created_at TEXT NOT NULL, updated_at TEXT NOT NULL, deleted INTEGER NOT NULL DEFAULT 0, " +
                    "UNIQUE(user_id,buddy_id,capture_id))");
            statement.execute("CREATE TABLE IF NOT EXISTS focus_rooms (" +
                    "user_id TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE, " +
                    "room_name TEXT NOT NULL DEFAULT 'Focus Room', focus_minutes INTEGER NOT NULL DEFAULT 25, " +
                    "break_minutes INTEGER NOT NULL DEFAULT 5)");
            statement.execute("CREATE TABLE IF NOT EXISTS focus_room_members (" +
                    "user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, buddy_id TEXT NOT NULL, " +
                    "PRIMARY KEY(user_id,buddy_id))");
            statement.execute("CREATE TABLE IF NOT EXISTS focus_sessions (" +
                    "id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, " +
                    "session_date TEXT NOT NULL, duration_minutes INTEGER NOT NULL, task_id TEXT NOT NULL DEFAULT '', " +
                    "task_title TEXT NOT NULL DEFAULT '', created_at TEXT NOT NULL, deleted INTEGER NOT NULL DEFAULT 0)");
            statement.execute("CREATE TABLE IF NOT EXISTS nudges (" +
                    "id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, " +
                    "buddy_id TEXT NOT NULL DEFAULT '', recipient_name TEXT NOT NULL, message TEXT NOT NULL, " +
                    "source_key TEXT, created_at TEXT NOT NULL, is_read INTEGER NOT NULL DEFAULT 0, " +
                    "deleted INTEGER NOT NULL DEFAULT 0, UNIQUE(user_id,source_key))");
            statement.execute("CREATE TABLE IF NOT EXISTS suggestion_feedback (" +
                    "user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, suggestion_date TEXT NOT NULL, " +
                    "suggestion_key TEXT NOT NULL, action TEXT NOT NULL CHECK(action IN ('accepted','dismissed')), " +
                    "acted_at TEXT NOT NULL, PRIMARY KEY(user_id,suggestion_date,suggestion_key))");
        }
    }

    private void addBudgetColumn(Connection connection, Statement statement, String name, String definition)
            throws SQLException {
        if (!hasColumn(connection, "budget_entries", name)) {
            statement.execute("ALTER TABLE budget_entries ADD COLUMN " + name + " " + definition);
        }
    }

    // DATABASE: Checks whether an older captures table needs its completion column.
    private boolean hasColumn(Connection connection, String tableName, String columnName) throws SQLException {
        try (Statement statement = connection.createStatement();
             var result = statement.executeQuery("PRAGMA table_info(" + tableName + ")")) {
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
                     "SELECT id, type, title, details, completed, created_at FROM captures WHERE user_id = ? AND deleted = 0 " +
                             "ORDER BY created_at DESC")) {
            statement.setString(1, userId);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    captures.add(new CaptureRecord(result.getString("id"), result.getString("type"),
                            result.getString("title"), result.getString("details"),
                            result.getInt("completed") == 1, result.getString("created_at")));
                }
            }
        }
        return captures;
    }

    public Set<String> listHandledSuggestions(String userId, LocalDate date) throws SQLException {
        Set<String> handled = new HashSet<>();
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "SELECT suggestion_key FROM suggestion_feedback WHERE user_id=? AND suggestion_date=?")) {
            statement.setString(1, userId);
            statement.setString(2, date.toString());
            try (var result = statement.executeQuery()) {
                while (result.next()) handled.add(result.getString("suggestion_key"));
            }
        }
        return handled;
    }

    public void saveSuggestionFeedback(String userId, LocalDate date, String suggestionKey, String action)
            throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "INSERT INTO suggestion_feedback(user_id,suggestion_date,suggestion_key,action,acted_at) " +
                             "VALUES(?,?,?,?,?) ON CONFLICT(user_id,suggestion_date,suggestion_key) " +
                             "DO UPDATE SET action=excluded.action,acted_at=excluded.acted_at")) {
            statement.setString(1, userId);
            statement.setString(2, date.toString());
            statement.setString(3, suggestionKey);
            statement.setString(4, action);
            statement.setString(5, java.time.LocalDateTime.now().toString());
            statement.executeUpdate();
        }
    }

    public Map<String, Object> suggestionFeedbackStats(String userId) throws SQLException {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("accepted", 0);
        stats.put("dismissed", 0);
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "SELECT action,COUNT(*) AS total FROM suggestion_feedback WHERE user_id=? GROUP BY action")) {
            statement.setString(1, userId);
            try (var result = statement.executeQuery()) {
                while (result.next()) stats.put(result.getString("action"), result.getInt("total"));
            }
        }
        return stats;
    }

    public List<Map<String, Object>> listRecords(String userId, boolean deleted) throws SQLException {
        List<Map<String, Object>> records = new ArrayList<>();
        try (Connection connection = open()) {
            addBudgetRecords(connection, userId, deleted, records);
            addCaptureRecords(connection, userId, deleted, records);
            addDailyRecords(connection, userId, deleted, records);
            addEcoRecords(connection, userId, deleted, records);
            addBalanceRecords(connection, userId, deleted, records);
            addBuddyRecords(connection, userId, deleted, records);
            addSharedGoalRecords(connection, userId, deleted, records);
            addFocusSessionRecords(connection, userId, deleted, records);
            addNudgeRecords(connection, userId, deleted, records);
        }
        return records;
    }

    // FILE HANDLING: Stores each local profile in the user's SQLite data file.
    public void saveBuddy(String userId, Buddy buddy) throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "INSERT INTO buddies(id,user_id,name,status,date_added) VALUES(?,?,?,?,?)")) {
            statement.setString(1, buddy.getId());
            statement.setString(2, userId);
            statement.setString(3, buddy.getName());
            statement.setString(4, buddy.getStatus());
            statement.setString(5, buddy.getDateAdded().toString());
            statement.executeUpdate();
        }
    }

    public boolean updateBuddy(String userId, String id, String name, String status) throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "UPDATE buddies SET name=?,status=? WHERE user_id=? AND id=? AND deleted=0")) {
            statement.setString(1, name);
            statement.setString(2, status);
            statement.setString(3, userId);
            statement.setString(4, id);
            return statement.executeUpdate() == 1;
        }
    }

    public List<Map<String, Object>> listBuddies(String userId) throws SQLException {
        List<Map<String, Object>> buddies = new ArrayList<>();
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "SELECT id,name,status,date_added FROM buddies WHERE user_id=? AND deleted=0 ORDER BY name COLLATE NOCASE")) {
            statement.setString(1, userId);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    buddies.add(mapOf("id", result.getString("id"), "name", result.getString("name"),
                            "status", result.getString("status"), "dateAdded", result.getString("date_added")));
                }
            }
        }
        return buddies;
    }

    public boolean saveSharedGoal(String userId, String buddyId, String captureId) throws SQLException {
        String timestamp = java.time.LocalDateTime.now().toString();
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "INSERT INTO shared_goals(id,user_id,buddy_id,capture_id,created_at,updated_at) " +
                             "SELECT ?,?,?,?, ?,? WHERE EXISTS(SELECT 1 FROM buddies WHERE user_id=? AND id=? AND deleted=0 AND status='active') " +
                             "AND EXISTS(SELECT 1 FROM captures WHERE user_id=? AND id=? AND type IN ('Goal','Habit') AND deleted=0) " +
                             "ON CONFLICT(user_id,buddy_id,capture_id) DO UPDATE SET deleted=0")) {
            statement.setString(1, UUID.randomUUID().toString());
            statement.setString(2, userId);
            statement.setString(3, buddyId);
            statement.setString(4, captureId);
            statement.setString(5, timestamp);
            statement.setString(6, timestamp);
            statement.setString(7, userId);
            statement.setString(8, buddyId);
            statement.setString(9, userId);
            statement.setString(10, captureId);
            return statement.executeUpdate() == 1;
        }
    }

    public List<Map<String, Object>> listSharedGoals(String userId) throws SQLException {
        List<Map<String, Object>> goals = new ArrayList<>();
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "SELECT sg.id,sg.buddy_id,sg.capture_id,sg.partner_progress,sg.updated_at," +
                             "b.name AS buddy_name,c.type,c.title,c.details,c.created_at " +
                             "FROM shared_goals sg JOIN buddies b ON b.user_id=sg.user_id AND b.id=sg.buddy_id " +
                             "JOIN captures c ON c.user_id=sg.user_id AND c.id=sg.capture_id " +
                             "WHERE sg.user_id=? AND sg.deleted=0 AND b.deleted=0 AND b.status='active' AND c.deleted=0 " +
                             "ORDER BY b.name COLLATE NOCASE,c.title COLLATE NOCASE")) {
            statement.setString(1, userId);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    String type = result.getString("type");
                    String details = result.getString("details");
                    String ownProgress = type.equals("Goal")
                            ? goalProgress(details) : habitProgress(connection, userId, result.getString("title"));
                    String lastProgress = latestProgress(connection, userId, result.getString("capture_id"), type,
                            details, result.getString("created_at"), result.getString("updated_at"));
                    goals.add(mapOf("id", result.getString("id"), "buddyId", result.getString("buddy_id"),
                            "buddyName", result.getString("buddy_name"), "captureId", result.getString("capture_id"),
                            "type", type, "title", result.getString("title"), "ownProgress", ownProgress,
                            "partnerProgress", result.getInt("partner_progress"), "lastProgressAt", lastProgress,
                            "progressToken", result.getString("updated_at") + "|" + lastProgress));
                }
            }
        }
        return goals;
    }

    public boolean updatePartnerProgress(String userId, String id, int progress) throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "UPDATE shared_goals SET partner_progress=?,updated_at=? WHERE user_id=? AND id=? AND deleted=0")) {
            statement.setInt(1, progress);
            statement.setString(2, java.time.LocalDateTime.now().toString());
            statement.setString(3, userId);
            statement.setString(4, id);
            return statement.executeUpdate() == 1;
        }
    }

    public Map<String, Object> getFocusRoom(String userId) throws SQLException {
        Map<String, Object> room = new LinkedHashMap<>();
        room.put("roomName", "Focus Room");
        room.put("focusMinutes", 25);
        room.put("breakMinutes", 5);
        room.put("memberIds", new ArrayList<String>());
        room.put("configured", false);
        try (Connection connection = open();
             var settings = connection.prepareStatement(
                     "SELECT room_name,focus_minutes,break_minutes FROM focus_rooms WHERE user_id=?")) {
            settings.setString(1, userId);
            try (var result = settings.executeQuery()) {
                if (result.next()) {
                    room.put("roomName", result.getString("room_name"));
                    room.put("focusMinutes", result.getInt("focus_minutes"));
                    room.put("breakMinutes", result.getInt("break_minutes"));
                    room.put("configured", true);
                }
            }
            List<String> members = new ArrayList<>();
            try (var statement = connection.prepareStatement(
                    "SELECT rm.buddy_id FROM focus_room_members rm JOIN buddies b " +
                            "ON b.user_id=rm.user_id AND b.id=rm.buddy_id " +
                            "WHERE rm.user_id=? AND b.deleted=0 AND b.status='active' ORDER BY b.name COLLATE NOCASE")) {
                statement.setString(1, userId);
                try (var result = statement.executeQuery()) {
                    while (result.next()) members.add(result.getString(1));
                }
            }
            room.put("memberIds", members);
        }
        return room;
    }

    public void saveFocusRoom(String userId, String name, int focusMinutes, int breakMinutes,
            List<String> buddyIds) throws SQLException {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try (var room = connection.prepareStatement(
                         "INSERT INTO focus_rooms(user_id,room_name,focus_minutes,break_minutes) VALUES(?,?,?,?) " +
                                 "ON CONFLICT(user_id) DO UPDATE SET room_name=excluded.room_name," +
                                 "focus_minutes=excluded.focus_minutes,break_minutes=excluded.break_minutes");
                 var delete = connection.prepareStatement("DELETE FROM focus_room_members WHERE user_id=?");
                 var add = connection.prepareStatement(
                         "INSERT INTO focus_room_members(user_id,buddy_id) " +
                                 "SELECT ?,id FROM buddies WHERE user_id=? AND id=? AND deleted=0")) {
                room.setString(1, userId);
                room.setString(2, name);
                room.setInt(3, focusMinutes);
                room.setInt(4, breakMinutes);
                room.executeUpdate();
                delete.setString(1, userId);
                delete.executeUpdate();
                for (String buddyId : buddyIds) {
                    add.setString(1, userId);
                    add.setString(2, userId);
                    add.setString(3, buddyId);
                    if (add.executeUpdate() != 1) throw new SQLException("A selected buddy is no longer available.");
                }
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    public boolean addFocusSession(String userId, int duration, String taskId, String taskTitle,
            LocalDate date) throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "INSERT INTO focus_sessions(id,user_id,session_date,duration_minutes,task_id,task_title,created_at) " +
                             "VALUES(?,?,?,?,?,?,?)")) {
            statement.setString(1, UUID.randomUUID().toString());
            statement.setString(2, userId);
            statement.setString(3, date.toString());
            statement.setInt(4, duration);
            statement.setString(5, taskId);
            statement.setString(6, taskTitle);
            statement.setString(7, java.time.LocalDateTime.now().toString());
            return statement.executeUpdate() == 1;
        }
    }

    public List<Map<String, Object>> listFocusSessions(String userId, boolean todayOnly, LocalDate today)
            throws SQLException {
        List<Map<String, Object>> sessions = new ArrayList<>();
        String sql = "SELECT id,session_date,duration_minutes,task_title,created_at FROM focus_sessions " +
                "WHERE user_id=? AND deleted=0" + (todayOnly ? " AND session_date=?" : "") +
                " ORDER BY created_at DESC";
        try (Connection connection = open(); var statement = connection.prepareStatement(sql)) {
            statement.setString(1, userId);
            if (todayOnly) statement.setString(2, today.toString());
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    sessions.add(mapOf("id", result.getString("id"), "date", result.getString("session_date"),
                            "duration", result.getInt("duration_minutes"), "task", result.getString("task_title"),
                            "createdAt", result.getString("created_at")));
                }
            }
        }
        return sessions;
    }

    public boolean sendNudge(String userId, String buddyId, String recipientName, String message)
            throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "INSERT INTO nudges(id,user_id,buddy_id,recipient_name,message,created_at) " +
                             "SELECT ?,?,?,?,?,? WHERE EXISTS(SELECT 1 FROM buddies WHERE user_id=? AND id=? AND deleted=0)")) {
            statement.setString(1, UUID.randomUUID().toString());
            statement.setString(2, userId);
            statement.setString(3, buddyId);
            statement.setString(4, recipientName);
            statement.setString(5, message);
            statement.setString(6, java.time.LocalDateTime.now().toString());
            statement.setString(7, userId);
            statement.setString(8, buddyId);
            return statement.executeUpdate() == 1;
        }
    }

    public void createStaleGoalNudges(String userId, LocalDate today) throws SQLException {
        for (Map<String, Object> goal : listSharedGoals(userId)) {
            String lastProgress = String.valueOf(goal.get("lastProgressAt"));
            try {
                if (!LocalDate.parse(lastProgress).isAfter(today.minusDays(3))) {
                    String sourceKey = goal.get("id") + ":" + goal.get("progressToken");
                    String message = "A gentle check-in: " + goal.get("title") +
                            " has been quiet for a few days. Want to make a small step together?";
                    try (Connection connection = open();
                         var statement = connection.prepareStatement(
                                 "INSERT OR IGNORE INTO nudges(id,user_id,buddy_id,recipient_name,message,source_key,created_at) " +
                                         "VALUES(?,?,?,?,?,?,?)")) {
                        statement.setString(1, UUID.randomUUID().toString());
                        statement.setString(2, userId);
                        statement.setString(3, String.valueOf(goal.get("buddyId")));
                        statement.setString(4, String.valueOf(goal.get("buddyName")));
                        statement.setString(5, message);
                        statement.setString(6, sourceKey);
                        statement.setString(7, java.time.LocalDateTime.now().toString());
                        statement.executeUpdate();
                    }
                }
            } catch (java.time.format.DateTimeParseException e) {
                throw new SQLException("A shared goal has an invalid progress date.", e);
            }
        }
    }

    public List<Map<String, Object>> listNudges(String userId, boolean todayOnly, LocalDate today)
            throws SQLException {
        List<Map<String, Object>> nudges = new ArrayList<>();
        String sql = "SELECT id,recipient_name,message,created_at,is_read FROM nudges WHERE user_id=? AND deleted=0" +
                (todayOnly ? " AND date(created_at)=?" : "") + " ORDER BY created_at DESC";
        try (Connection connection = open(); var statement = connection.prepareStatement(sql)) {
            statement.setString(1, userId);
            if (todayOnly) statement.setString(2, today.toString());
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    nudges.add(mapOf("id", result.getString("id"), "recipient", result.getString("recipient_name"),
                            "message", result.getString("message"), "createdAt", result.getString("created_at"),
                            "read", result.getInt("is_read") == 1));
                }
            }
        }
        return nudges;
    }

    public boolean markNudgeRead(String userId, String id) throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "UPDATE nudges SET is_read=1 WHERE user_id=? AND id=? AND deleted=0")) {
            statement.setString(1, userId);
            statement.setString(2, id);
            return statement.executeUpdate() == 1;
        }
    }

    public String findActiveTaskTitle(String userId, String taskId) throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "SELECT title FROM captures WHERE user_id=? AND id=? AND type='Task' AND deleted=0")) {
            statement.setString(1, userId);
            statement.setString(2, taskId);
            try (var result = statement.executeQuery()) {
                return result.next() ? result.getString("title") : null;
            }
        }
    }

    private static String goalProgress(String details) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("(?:^|;)\\s*progress\\s*=\\s*(\\d{1,3})")
                .matcher(details);
        return matcher.find() ? String.valueOf(Math.min(100, Integer.parseInt(matcher.group(1)))) : "0";
    }

    private static String habitProgress(Connection connection, String userId, String title) throws SQLException {
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(6);
        java.util.Set<String> checkIns = new java.util.HashSet<>();
        try (var statement = connection.prepareStatement(
                "SELECT details,created_at FROM captures WHERE user_id=? AND type='Habit check-in' AND title=? AND deleted=0")) {
            statement.setString(1, userId);
            statement.setString(2, title);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    String date = detailValue(result.getString("details"), "date");
                    if (date.isEmpty()) date = result.getString("created_at").substring(0, 10);
                    try {
                        LocalDate checkIn = LocalDate.parse(date);
                        if (!checkIn.isBefore(start) && !checkIn.isAfter(today)) checkIns.add(date);
                    } catch (java.time.format.DateTimeParseException ignored) {
                        // Invalid legacy check-in dates do not contribute to completion.
                    }
                }
            }
        }
        return String.valueOf(Math.round(checkIns.size() * 100.0 / 7.0));
    }

    private static String latestProgress(Connection connection, String userId, String captureId, String type,
            String details, String createdAt, String sharedUpdatedAt) throws SQLException {
        String latest = datePart(sharedUpdatedAt);
        latest = laterDate(latest, datePart(createdAt));
        if (type.equals("Goal")) latest = laterDate(latest, detailValue(details, "updated"));
        if (type.equals("Habit")) {
            try (var statement = connection.prepareStatement(
                    "SELECT details,created_at FROM captures WHERE user_id=? AND type='Habit check-in' " +
                            "AND title=(SELECT title FROM captures WHERE user_id=? AND id=?) AND deleted=0")) {
                statement.setString(1, userId);
                statement.setString(2, userId);
                statement.setString(3, captureId);
                try (var result = statement.executeQuery()) {
                    while (result.next()) {
                        String date = detailValue(result.getString("details"), "date");
                        if (date.isEmpty()) date = datePart(result.getString("created_at"));
                        latest = laterDate(latest, date);
                    }
                }
            }
        }
        return latest;
    }

    private static String detailValue(String details, String key) {
        String prefix = key + "=";
        for (String part : details.split(";")) {
            String value = part.trim();
            if (value.regionMatches(true, 0, prefix, 0, prefix.length())) {
                return value.substring(prefix.length()).trim();
            }
        }
        return "";
    }

    private static String datePart(String timestamp) {
        if (timestamp == null || timestamp.length() < 10) return "";
        return timestamp.substring(0, 10);
    }

    private static String laterDate(String left, String right) {
        if (left == null || left.isEmpty()) return right == null ? "" : right;
        if (right == null || right.isEmpty()) return left;
        return left.compareTo(right) >= 0 ? left : right;
    }

    private static Map<String, Object> mapOf(Object... values) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int index = 0; index + 1 < values.length; index += 2) {
            result.put(String.valueOf(values[index]), values[index + 1]);
        }
        return result;
    }

    private void addBuddyRecords(Connection connection, String userId, boolean deleted,
            List<Map<String, Object>> records) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT id,name,status,date_added FROM buddies WHERE user_id=? AND deleted=? ORDER BY date_added DESC")) {
            statement.setString(1, userId);
            statement.setInt(2, deleted ? 1 : 0);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    Map<String, Object> row = record("buddy", result.getString("id"), "Buddy",
                            result.getString("name"), "");
                    row.put("status", result.getString("status"));
                    row.put("date", result.getString("date_added"));
                    records.add(row);
                }
            }
        }
    }

    private void addSharedGoalRecords(Connection connection, String userId, boolean deleted,
            List<Map<String, Object>> records) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT sg.id,sg.buddy_id,sg.partner_progress,sg.updated_at,b.name AS buddy_name," +
                        "c.id AS capture_id,c.type,c.title,c.details,c.created_at " +
                        "FROM shared_goals sg JOIN buddies b ON b.user_id=sg.user_id AND b.id=sg.buddy_id " +
                        "JOIN captures c ON c.user_id=sg.user_id AND c.id=sg.capture_id " +
                        "WHERE sg.user_id=? AND sg.deleted=? ORDER BY sg.updated_at DESC")) {
            statement.setString(1, userId);
            statement.setInt(2, deleted ? 1 : 0);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    String type = result.getString("type");
                    String details = result.getString("details");
                    Map<String, Object> row = record("shared_goal", result.getString("id"), "Shared goal",
                            result.getString("title"), "");
                    row.put("buddy", result.getString("buddy_name"));
                    row.put("goalType", type);
                    row.put("ownProgress", type.equals("Goal") ? goalProgress(details)
                            : habitProgress(connection, userId, result.getString("title")));
                    row.put("partnerProgress", result.getInt("partner_progress"));
                    row.put("date", latestProgress(connection, userId, result.getString("capture_id"), type,
                            details, result.getString("created_at"), result.getString("updated_at")));
                    records.add(row);
                }
            }
        }
    }

    private void addFocusSessionRecords(Connection connection, String userId, boolean deleted,
            List<Map<String, Object>> records) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT id,session_date,duration_minutes,task_title,created_at FROM focus_sessions " +
                        "WHERE user_id=? AND deleted=? ORDER BY created_at DESC")) {
            statement.setString(1, userId);
            statement.setInt(2, deleted ? 1 : 0);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    Map<String, Object> row = record("focus", result.getString("id"), "Focus session",
                            result.getString("task_title").isEmpty() ? "Focus session" : result.getString("task_title"), "");
                    row.put("duration", result.getInt("duration_minutes"));
                    row.put("date", result.getString("session_date"));
                    row.put("createdAt", result.getString("created_at"));
                    records.add(row);
                }
            }
        }
    }

    private void addNudgeRecords(Connection connection, String userId, boolean deleted,
            List<Map<String, Object>> records) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT id,recipient_name,message,created_at,is_read FROM nudges " +
                        "WHERE user_id=? AND deleted=? ORDER BY created_at DESC")) {
            statement.setString(1, userId);
            statement.setInt(2, deleted ? 1 : 0);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    Map<String, Object> row = record("nudge", result.getString("id"), "Nudge",
                            "Nudge to " + result.getString("recipient_name"), result.getString("message"));
                    row.put("recipient", result.getString("recipient_name"));
                    row.put("date", result.getString("created_at"));
                    row.put("read", result.getInt("is_read") == 1);
                    records.add(row);
                }
            }
        }
    }

    private void addBudgetRecords(Connection connection, String userId, boolean deleted,
            List<Map<String, Object>> records) throws SQLException {
        if (deleted) return;
        try (var statement = connection.prepareStatement(
                "SELECT id,amount,COALESCE(NULLIF(currency,''),'AED') AS currency," +
                        "COALESCE(description,'') AS description,COALESCE(type,'Expense') AS type," +
                        "COALESCE(category,'Other') AS category,COALESCE(NULLIF(entry_date,''),date('now')) AS entry_date " +
                        "FROM budget_entries WHERE user_id=? ORDER BY entry_date DESC,rowid DESC")) {
            statement.setString(1, userId);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    Map<String, Object> row = record("budget", result.getString("id"),
                            result.getString("type"), result.getString("category"), result.getString("description"));
                    row.put("amount", result.getString("amount"));
                    row.put("currency", result.getString("currency"));
                    row.put("description", result.getString("description"));
                    row.put("category", result.getString("category"));
                    row.put("date", result.getString("entry_date"));
                    records.add(row);
                }
            }
        }
    }

    private void addCaptureRecords(Connection connection, String userId, boolean deleted,
            List<Map<String, Object>> records) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT id,type,title,details,completed,created_at FROM captures WHERE user_id=? AND deleted=? ORDER BY created_at DESC")) {
            statement.setString(1, userId);
            statement.setInt(2, deleted ? 1 : 0);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    Map<String, Object> row = record("capture", result.getString("id"), result.getString("type"),
                            result.getString("title"), result.getString("details"));
                    row.put("completed", result.getInt("completed") == 1);
                    row.put("createdAt", result.getString("created_at"));
                    records.add(row);
                }
            }
        }
    }

    private void addDailyRecords(Connection connection, String userId, boolean deleted,
            List<Map<String, Object>> records) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT entry_date,sleep_hours,mood,rest_day FROM daily_checkins " +
                        "WHERE user_id=? AND deleted=? ORDER BY entry_date DESC")) {
            statement.setString(1, userId);
            statement.setInt(2, deleted ? 1 : 0);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    String date = result.getString("entry_date");
                    Map<String, Object> row = record("daily", date, "Sleep and mood", date,
                            result.getDouble("sleep_hours") + " hours, mood " + result.getInt("mood"));
                    row.put("date", date);
                    row.put("sleep", result.getDouble("sleep_hours"));
                    row.put("mood", result.getInt("mood"));
                    row.put("restDay", result.getInt("rest_day") == 1);
                    records.add(row);
                }
            }
        }
    }

    private void addEcoRecords(Connection connection, String userId, boolean deleted,
            List<Map<String, Object>> records) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT id,entry_date,item_type,label,eco_tag FROM eco_entries " +
                        "WHERE user_id=? AND deleted=? ORDER BY entry_date DESC")) {
            statement.setString(1, userId);
            statement.setInt(2, deleted ? 1 : 0);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    Map<String, Object> row = record("eco", result.getString("id"), result.getString("item_type"),
                            result.getString("label"), result.getString("entry_date") + ", eco tag " + result.getInt("eco_tag"));
                    row.put("date", result.getString("entry_date"));
                    row.put("itemType", result.getString("item_type"));
                    row.put("label", result.getString("label"));
                    row.put("tag", result.getInt("eco_tag"));
                    records.add(row);
                }
            }
        }
    }

    private void addBalanceRecords(Connection connection, String userId, boolean deleted,
            List<Map<String, Object>> records) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT entry_date,area,activity_count FROM balance_entries " +
                        "WHERE user_id=? AND deleted=? ORDER BY entry_date DESC")) {
            statement.setString(1, userId);
            statement.setInt(2, deleted ? 1 : 0);
            try (var result = statement.executeQuery()) {
                Map<String, Map<String, Object>> byDate = new LinkedHashMap<>();
                while (result.next()) {
                    String date = result.getString("entry_date");
                    Map<String, Object> row = byDate.computeIfAbsent(date, value ->
                            record("balance", value, "Balance counts", value, ""));
                    row.put("date", date);
                    row.put(result.getString("area"), result.getInt("activity_count"));
                }
                records.addAll(byDate.values());
            }
        }
    }

    private static Map<String, Object> record(String kind, String id, String type, String title, String details) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("kind", kind);
        row.put("id", id);
        row.put("type", type);
        row.put("title", title);
        row.put("details", details);
        return row;
    }

    public boolean updateRecord(String userId, String kind, String id, Map<String, String> fields) throws SQLException {
        String sql;
        try (Connection connection = open()) {
            switch (kind) {
                case "capture":
                    String details = fields.getOrDefault("details", "");
                    try (var typeStatement = connection.prepareStatement(
                            "SELECT type FROM captures WHERE user_id=? AND id=? AND deleted=0")) {
                        typeStatement.setString(1, userId);
                        typeStatement.setString(2, id);
                        try (var result = typeStatement.executeQuery()) {
                            if (!result.next()) return false;
                            if (result.getString("type").equals("Goal")) {
                                int updated = details.lastIndexOf("; updated=");
                                if (updated >= 0) details = details.substring(0, updated);
                                details += "; updated=" + java.time.LocalDate.now();
                            }
                        }
                    }
                    sql = "UPDATE captures SET title=?,details=? WHERE user_id=? AND id=? AND deleted=0";
                    try (var statement = connection.prepareStatement(sql)) {
                        statement.setString(1, fields.get("title"));
                        statement.setString(2, details);
                        statement.setString(3, userId);
                        statement.setString(4, id);
                        return statement.executeUpdate() == 1;
                    }
                case "daily":
                    try (var duplicate = connection.prepareStatement(
                            "SELECT 1 FROM daily_checkins WHERE user_id=? AND entry_date=? AND entry_date<>?")) {
                        duplicate.setString(1, userId);
                        duplicate.setString(2, fields.get("date"));
                        duplicate.setString(3, id);
                        try (var result = duplicate.executeQuery()) {
                            if (result.next()) return false;
                        }
                    }
                    sql = "UPDATE daily_checkins SET entry_date=?,sleep_hours=?,mood=?,rest_day=? " +
                            "WHERE user_id=? AND entry_date=? AND deleted=0";
                    try (var statement = connection.prepareStatement(sql)) {
                        statement.setString(1, fields.get("date"));
                        statement.setDouble(2, Double.parseDouble(fields.get("sleep")));
                        statement.setInt(3, Integer.parseInt(fields.get("mood")));
                        statement.setInt(4, Boolean.parseBoolean(fields.get("restDay")) ? 1 : 0);
                        statement.setString(5, userId);
                        statement.setString(6, id);
                        return statement.executeUpdate() == 1;
                    }
                case "eco":
                    sql = "UPDATE eco_entries SET entry_date=?,item_type=?,label=?,eco_tag=? " +
                            "WHERE user_id=? AND id=? AND deleted=0";
                    try (var statement = connection.prepareStatement(sql)) {
                        statement.setString(1, fields.get("date"));
                        statement.setString(2, fields.get("itemType"));
                        statement.setString(3, fields.get("label"));
                        statement.setInt(4, Integer.parseInt(fields.get("tag")));
                        statement.setString(5, userId);
                        statement.setString(6, id);
                        return statement.executeUpdate() == 1;
                    }
                case "balance":
                    return updateBalance(connection, userId, id, fields);
                default:
                    return false;
            }
        }
    }

    private boolean updateBalance(Connection connection, String userId, String id, Map<String, String> fields)
            throws SQLException {
        try (var duplicate = connection.prepareStatement(
                "SELECT 1 FROM balance_entries WHERE user_id=? AND entry_date=? AND entry_date<>?")) {
            duplicate.setString(1, userId);
            duplicate.setString(2, fields.get("date"));
            duplicate.setString(3, id);
            try (var result = duplicate.executeQuery()) {
                if (result.next()) return false;
            }
        }
        connection.setAutoCommit(false);
        try (var delete = connection.prepareStatement(
                    "DELETE FROM balance_entries WHERE user_id=? AND entry_date=? AND deleted=0");
             var insert = connection.prepareStatement(
                    "INSERT INTO balance_entries(user_id,entry_date,area,activity_count,deleted) VALUES(?,?,?,?,0)")) {
            delete.setString(1, userId);
            delete.setString(2, id);
            if (delete.executeUpdate() == 0) {
                connection.rollback();
                return false;
            }
            for (String area : new String[]{"Health", "Career", "Finance", "Relationships",
                    "Growth", "Fun", "Environment", "Rest"}) {
                insert.setString(1, userId);
                insert.setString(2, fields.get("date"));
                insert.setString(3, area);
                insert.setInt(4, Integer.parseInt(fields.get(area)));
                insert.executeUpdate();
            }
            connection.commit();
            return true;
        } catch (SQLException | NumberFormatException e) {
            connection.rollback();
            if (e instanceof SQLException) throw (SQLException) e;
            throw e;
        }
    }

    public boolean changeRecordState(String userId, String kind, String id, String action) throws SQLException {
        String table;
        String where;
        switch (kind) {
            case "capture": table = "captures"; where = "id=?"; break;
            case "daily": table = "daily_checkins"; where = "entry_date=?"; break;
            case "eco": table = "eco_entries"; where = "id=?"; break;
            case "balance": table = "balance_entries"; where = "entry_date=?"; break;
            case "buddy": table = "buddies"; where = "id=?"; break;
            case "shared_goal": table = "shared_goals"; where = "id=?"; break;
            case "focus": table = "focus_sessions"; where = "id=?"; break;
            case "nudge": table = "nudges"; where = "id=?"; break;
            default: return false;
        }
        String sql = action.equals("erase") ? "DELETE FROM " + table + " WHERE user_id=? AND " + where
                : "UPDATE " + table + " SET deleted=? WHERE user_id=? AND " + where;
        if (!action.equals("erase") && !action.equals("delete") && !action.equals("restore")) return false;
        try (Connection connection = open(); var statement = connection.prepareStatement(sql)) {
            int index = 1;
            if (!action.equals("erase")) statement.setInt(index++, action.equals("delete") ? 1 : 0);
            statement.setString(index++, userId);
            statement.setString(index, id);
            return statement.executeUpdate() > 0;
        }
    }

    // TASKS: Marks a capture complete only when it belongs to the requesting user.
    public boolean completeCapture(String userId, String captureId) throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "UPDATE captures SET completed = 1 WHERE user_id = ? AND id = ? AND type = 'Task' AND deleted=0")) {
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
                             "mood=excluded.mood, rest_day=excluded.rest_day, deleted=0")) {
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

    public void addBudgetEntry(String userId, Expense entry) throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "INSERT INTO budget_entries(id,user_id,amount,currency,description,type,category,entry_date) " +
                             "VALUES(?,?,?,?,?,?,?,?)")) {
            statement.setString(1, entry.getId());
            statement.setString(2, userId);
            statement.setString(3, entry.getAmount().toPlainString());
            statement.setString(4, entry.getCurrency());
            statement.setString(5, entry.getDescription());
            statement.setString(6, entry.getType());
            statement.setString(7, entry.getCategory());
            statement.setString(8, entry.getDate());
            statement.executeUpdate();
        }
    }

    public List<BudgetRecord> listBudgetEntries(String userId) throws SQLException {
        List<BudgetRecord> entries = new ArrayList<>();
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "SELECT id,amount,COALESCE(NULLIF(currency,''),'AED') AS currency," +
                             "COALESCE(description,'') AS description,COALESCE(type,'Expense') AS type," +
                             "COALESCE(category,'Other') AS category,COALESCE(NULLIF(entry_date,''),date('now')) AS entry_date " +
                             "FROM budget_entries WHERE user_id=? ORDER BY entry_date DESC,rowid DESC")) {
            statement.setString(1, userId);
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    entries.add(new BudgetRecord(result.getString("id"), result.getString("amount"),
                            result.getString("currency"), result.getString("description"),
                            result.getString("type"), result.getString("category"), result.getString("entry_date")));
                }
            }
        }
        return entries;
    }

    public Insights.AnalyticsData loadInsightsData(String userId) throws SQLException {
        List<Insights.BudgetValue> budget = new ArrayList<>();
        for (BudgetRecord entry : listBudgetEntries(userId)) {
            budget.add(new Insights.BudgetValue(entry.getAmount(), entry.getCurrency(), entry.getType(),
                    entry.getCategory(), entry.getDescription(), entry.getDate()));
        }
        List<Insights.CaptureValue> captures = new ArrayList<>();
        List<Insights.HealthValue> health = new ArrayList<>();
        List<Insights.EcoValue> eco = new ArrayList<>();
        List<Insights.FocusValue> focus = new ArrayList<>();
        try (Connection connection = open()) {
            try (var statement = connection.prepareStatement(
                    "SELECT type,title,details,created_at,completed FROM captures " +
                            "WHERE user_id=? AND deleted=0 ORDER BY created_at")) {
                statement.setString(1, userId);
                try (var result = statement.executeQuery()) {
                    while (result.next()) {
                        captures.add(new Insights.CaptureValue(result.getString("type"), result.getString("title"),
                                result.getString("details"), result.getString("created_at"),
                                result.getInt("completed") == 1));
                    }
                }
            }
            try (var statement = connection.prepareStatement(
                    "SELECT entry_date,sleep_hours,mood FROM daily_checkins " +
                            "WHERE user_id=? AND deleted=0 ORDER BY entry_date")) {
                statement.setString(1, userId);
                try (var result = statement.executeQuery()) {
                    while (result.next()) {
                        health.add(new Insights.HealthValue(java.time.LocalDate.parse(result.getString("entry_date")),
                                result.getDouble("sleep_hours"), result.getInt("mood")));
                    }
                }
            }
            try (var statement = connection.prepareStatement(
                    "SELECT entry_date,item_type,label,eco_tag FROM eco_entries " +
                            "WHERE user_id=? AND deleted=0 ORDER BY entry_date")) {
                statement.setString(1, userId);
                try (var result = statement.executeQuery()) {
                    while (result.next()) {
                        eco.add(new Insights.EcoValue(java.time.LocalDate.parse(result.getString("entry_date")),
                                result.getString("item_type"), result.getString("label"), result.getInt("eco_tag")));
                    }
                }
            }
            try (var statement = connection.prepareStatement(
                    "SELECT session_date,duration_minutes FROM focus_sessions " +
                            "WHERE user_id=? AND deleted=0 ORDER BY session_date")) {
                statement.setString(1, userId);
                try (var result = statement.executeQuery()) {
                    while (result.next()) {
                        focus.add(new Insights.FocusValue(LocalDate.parse(result.getString("session_date")),
                                result.getInt("duration_minutes")));
                    }
                }
            }
        }
        return new Insights.AnalyticsData(budget, captures, health, eco, focus);
    }

    public boolean updateBudgetEntry(String userId, String id, Expense entry) throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement(
                     "UPDATE budget_entries SET amount=?,currency=?,description=?,type=?,category=?,entry_date=? " +
                             "WHERE user_id=? AND id=?")) {
            statement.setString(1, entry.getAmount().toPlainString());
            statement.setString(2, entry.getCurrency());
            statement.setString(3, entry.getDescription());
            statement.setString(4, entry.getType());
            statement.setString(5, entry.getCategory());
            statement.setString(6, entry.getDate());
            statement.setString(7, userId);
            statement.setString(8, id);
            return statement.executeUpdate() == 1;
        }
    }

    public boolean deleteBudgetEntry(String userId, String id) throws SQLException {
        try (Connection connection = open();
             var statement = connection.prepareStatement("DELETE FROM budget_entries WHERE user_id=? AND id=?")) {
            statement.setString(1, userId);
            statement.setString(2, id);
            return statement.executeUpdate() == 1;
        }
    }

    // INSIGHTS: Saves weekly activity counts for the eight balance areas.
    public void saveBalanceCounts(String userId, String date, Map<String, Integer> counts) throws SQLException {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try (var delete = connection.prepareStatement(
                   "DELETE FROM balance_entries WHERE user_id = ? AND entry_date = ?");
                 var insert = connection.prepareStatement(
                        "INSERT INTO balance_entries(user_id, entry_date, area, activity_count, deleted) VALUES(?, ?, ?, ?, 0)")) {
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
                    "SELECT COUNT(*) FROM captures WHERE user_id = ? AND deleted=0 AND type = 'Task' AND completed = 0 " +
                            "AND date(created_at) >= date('now', '-6 days') AND date(created_at) <= date('now')", userId);
            double averageSleep = readDouble(connection,
                    "SELECT AVG(sleep_hours) FROM daily_checkins WHERE user_id = ? AND deleted=0 " +
                            "AND entry_date >= date('now', '-6 days') AND entry_date <= date('now')", userId);
            int restDays = readInt(connection,
                    "SELECT COUNT(*) FROM daily_checkins WHERE user_id = ? AND deleted=0 AND rest_day = 1 " +
                            "AND entry_date >= date('now', '-6 days') AND entry_date <= date('now')", userId);
            int sleepDays = readInt(connection,
                    "SELECT COUNT(*) FROM daily_checkins WHERE user_id = ? AND deleted=0 " +
                            "AND entry_date >= date('now', '-6 days') AND entry_date <= date('now')", userId);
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
                "SELECT sleep_hours, mood FROM daily_checkins WHERE user_id = ? AND deleted=0 " +
                        "AND entry_date >= date('now', '-6 days') AND entry_date <= date('now') ORDER BY entry_date")) {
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
                "SELECT eco_tag FROM eco_entries WHERE user_id = ? " +
                        "AND deleted=0 AND entry_date >= date('now', '-6 days') AND entry_date <= date('now')")) {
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
                        "WHERE user_id = ? AND deleted=0 AND entry_date >= date('now', '-6 days') " +
                        "AND entry_date <= date('now') GROUP BY area")) {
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

    // DATA MODEL: Holds one user's saved budget entry.
    public static final class BudgetRecord {
        private final String id;
        private final BigDecimal amount;
        private final String currency;
        private final String description;
        private final String type;
        private final String category;
        private final String date;

        public BudgetRecord(String id, String amount, String currency, String description,
                String type, String category, String date) {
            this.id = id;
            this.amount = new BigDecimal(amount);
            this.currency = currency;
            this.description = description;
            this.type = type;
            this.category = category;
            this.date = date;
        }

        public String getId() { return id; }
        public BigDecimal getAmount() { return amount; }
        public String getCurrency() { return currency; }
        public String getDescription() { return description; }
        public String getType() { return type; }
        public String getCategory() { return category; }
        public String getDate() { return date; }
    }

    // DATA MODEL: Holds the small set of fields shown for a saved capture.
    public static final class CaptureRecord {
        private final String id;
        private final String type;
        private final String title;
        private final String details;
        private final boolean completed;
        private final String createdAt;

        // DATA MODEL: Creates a capture row for display.
        public CaptureRecord(String id, String type, String title, String details, boolean completed, String createdAt) {
            this.id = id;
            this.type = type;
            this.title = title;
            this.details = details;
            this.completed = completed;
            this.createdAt = createdAt;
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

        public String getCreatedAt() {
            return createdAt;
        }
    }
}