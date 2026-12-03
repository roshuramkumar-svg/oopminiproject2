package lumen;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;

// HTTP SERVER: Starts Lumen and handles its pages and account endpoints.
public final class Main {
    private static final QuickParser PARSER = new QuickParser();
    private static final Database DATABASE;
    private static final InsightsService INSIGHTS_SERVICE;
    private static final SuggestionService SUGGESTION_SERVICE = new SuggestionService();
    private static final Map<String, String> SESSIONS = Collections.synchronizedMap(new HashMap<>());
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<String> WEB_FILES = Set.of("index.html", "login.html", "app.html", "style.css", "app.js");
    private static final Set<String> CURRENCIES = Set.of(
            "AED", "USD", "EUR", "GBP", "INR", "SAR", "QAR", "KWD", "JPY", "AUD", "CAD");
    private static final Set<String> MODULE_ENTRY_TYPES = Set.of(
            "Note", "Meal", "Goal", "Habit", "Habit check-in", "Event");
    private static final Set<String> NUDGE_MESSAGES = Set.of(
            "Time to focus?", "Nice streak, keep going!", "Want to check in on our shared goal?",
            "You have got this. One small step is enough.", "Proud of the progress you are making.");
    private static final String[] BALANCE_AREAS = {
            "Health", "Career", "Finance", "Relationships",
            "Growth", "Fun", "Environment", "Rest"
    };

    static {
        try {
            DATABASE = new Database(Path.of("data", "lumen.db"));
            INSIGHTS_SERVICE = new InsightsService(DATABASE);
        } catch (SQLException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    // HTTP SERVER: Prevents instances of the application entry point.
    private Main() {
    }

    // HTTP SERVER: Starts the local site on port 8080.
    public static void main(String[] args) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.createContext("/api/", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                handleApi(exchange);
            }
        });
        server.createContext("/", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                servePage(exchange);
            }
        });
        server.start();
        System.out.println("Lumen is running at http://localhost:8080");
    }

    // HTTP API: Routes requests to the matching account or feature handler.
    private static void handleApi(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        // EXCEPTION HANDLING: Converts database and request-body failures into safe HTTP errors.
        try {
            if (path.equals("/api/signup")) {
                signUp(exchange);
            } else if (path.equals("/api/login")) {
                logIn(exchange);
            } else if (path.equals("/api/logout")) {
                logOut(exchange);
            } else if (path.equals("/api/session")) {
                session(exchange);
            } else if (path.equals("/api/password")) {
                changePassword(exchange);
            } else if (path.equals("/api/captures")) {
                listCaptures(exchange);
            } else if (path.equals("/api/buddies")) {
                buddies(exchange);
            } else if (path.equals("/api/buddies/update")) {
                updateBuddy(exchange);
            } else if (path.equals("/api/shared-goals")) {
                sharedGoals(exchange);
            } else if (path.equals("/api/shared-goals/progress")) {
                updatePartnerProgress(exchange);
            } else if (path.equals("/api/focus/room")) {
                focusRoom(exchange);
            } else if (path.equals("/api/focus/sessions")) {
                focusSessions(exchange);
            } else if (path.equals("/api/nudges")) {
                nudges(exchange);
            } else if (path.equals("/api/nudges/read")) {
                markNudgeRead(exchange);
            } else if (path.equals("/api/suggestions")) {
                suggestions(exchange);
            } else if (path.equals("/api/suggestions/action")) {
                suggestionAction(exchange);
            } else if (path.equals("/api/module-entry")) {
                saveModuleEntry(exchange);
            } else if (path.equals("/api/records")) {
                listRecords(exchange);
            } else if (path.equals("/api/records/update")) {
                updateRecord(exchange);
            } else if (path.equals("/api/records/state")) {
                changeRecordState(exchange);
            } else if (path.equals("/api/captures/complete")) {
                completeCapture(exchange);
            } else if (path.equals("/api/insights")) {
                getInsights(exchange);
            } else if (path.equals("/api/insights/daily")) {
                saveDailyCheckIn(exchange);
            } else if (path.equals("/api/insights/eco")) {
                saveEcoEntry(exchange);
            } else if (path.equals("/api/insights/balance")) {
                saveBalanceCounts(exchange);
            } else if (path.equals("/api/budget")) {
                budget(exchange);
            } else if (path.equals("/api/budget/update")) {
                updateBudget(exchange);
            } else if (path.equals("/api/budget/delete")) {
                deleteBudget(exchange);
            } else if (path.equals("/api/capture/parse")) {
                capture(exchange, false);
            } else if (path.equals("/api/capture/confirm")) {
                capture(exchange, true);
            } else if (path.equals("/api/export/csv")) {
                exportCsv(exchange);
            } else if (path.equals("/api/backup")) {
                backup(exchange);
            } else {
                send(exchange, 404, "{\"error\":\"Not found.\"}");
            }
        } catch (SQLException e) {
            send(exchange, 500, "{\"error\":\"A database error occurred. Please try again.\"}");
        } catch (IOException e) {
            send(exchange, 400, "{\"error\":\"The request body is invalid or too large.\"}");
        } finally {
            exchange.close();
        }
    }

    // ACCOUNTS: Validates account fields, creates the user, and starts a session.
    private static void signUp(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        Map<String, String> form = readForm(exchange);
        String username = form.getOrDefault("username", "").trim();
        String email = form.getOrDefault("email", "").trim();
        String password = form.getOrDefault("password", "");
        if (username.isEmpty() || email.isEmpty() || password.length() < 8) {
            send(exchange, 400, "{\"error\":\"Enter a username and email, and use a password of at least 8 characters.\"}");
            return;
        }
        if (!password.equals(form.get("passwordConfirm"))) {
            send(exchange, 400, "{\"error\":\"Passwords do not match.\"}");
            return;
        }
        try {
            String userId = DATABASE.createUser(username, email, password);
            sendWithSession(exchange, 201, userId);
        } catch (DuplicateAccountException e) {
            send(exchange, 409, jsonError(e.getMessage()));
        }
    }

    // ACCOUNTS: Verifies credentials and starts a signed-in session.
    private static void logIn(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        Map<String, String> form = readForm(exchange);
        String email = form.getOrDefault("email", "").trim();
        String password = form.getOrDefault("password", "");
        if (email.isEmpty() || password.isEmpty()) {
            send(exchange, 400, "{\"error\":\"Enter your email and password.\"}");
            return;
        }
        String userId = DATABASE.authenticate(email, password);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Email or password is incorrect.\"}");
            return;
        }
        sendWithSession(exchange, 200, userId);
    }

    // SESSIONS: Removes the server-side token and expires the browser cookie.
    private static void logOut(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;
        String token = sessionToken(exchange);
        if (token != null) SESSIONS.remove(token);
        exchange.getResponseHeaders().add("Set-Cookie", "lumen_session=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0");
        send(exchange, 200, "{\"ok\":true}");
    }

    // SESSIONS: Reports whether the request has a valid session.
    private static void session(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "GET")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 200, "{\"signedIn\":false}");
        } else {
            send(exchange, 200, "{\"signedIn\":true}");
        }
    }

    // ACCOUNTS: Checks the old password before storing a new one.
    private static void changePassword(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in again.\"}");
            return;
        }
        Map<String, String> form = readForm(exchange);
        String oldPassword = form.getOrDefault("oldPassword", "");
        String newPassword = form.getOrDefault("newPassword", "");
        if (newPassword.length() < 8) {
            send(exchange, 400, "{\"error\":\"Your new password must be at least 8 characters.\"}");
            return;
        }
        if (!newPassword.equals(form.get("passwordConfirm"))) {
            send(exchange, 400, "{\"error\":\"New passwords do not match.\"}");
            return;
        }
        if (!DATABASE.changePassword(userId, oldPassword, newPassword)) {
            send(exchange, 401, "{\"error\":\"Your current password is incorrect.\"}");
            return;
        }
        send(exchange, 200, "{\"ok\":true}");
    }

    // OWNERSHIP: Returns captures only for the signed-in user.
    private static void listCaptures(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "GET")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to view captures.\"}");
            return;
        }
        StringBuilder json = new StringBuilder("{\"captures\":[");
        boolean first = true;
        for (Database.CaptureRecord capture : DATABASE.listCaptures(userId)) {
            if (!first) json.append(',');
            first = false;
            json.append("{\"id\":\"").append(escape(capture.getId()))
                    .append("\",\"type\":\"").append(escape(capture.getType()))
                    .append("\",\"title\":\"").append(escape(capture.getTitle()))
                    .append("\",\"details\":\"").append(escape(capture.getDetails()))
                    .append("\",\"completed\":").append(capture.isCompleted())
                    .append(",\"createdAt\":\"").append(escape(capture.getCreatedAt())).append("\"}");
        }
        send(exchange, 200, json.append("]}").toString());
    }

    // LOCAL PROFILES: Saves and returns buddies owned by the signed-in user.
    private static void buddies(HttpExchange exchange) throws IOException, SQLException {
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to manage buddies.\"}");
            return;
        }
        if ("GET".equals(exchange.getRequestMethod())) {
            Map<String, Object> result = new HashMap<>();
            result.put("buddies", DATABASE.listBuddies(userId));
            result.put("sharedGoals", DATABASE.listSharedGoals(userId));
            send(exchange, 200, jsonValue(result));
            return;
        }
        if (!requireMethod(exchange, "POST")) return;
        Map<String, String> form = readForm(exchange);
        try {
            String name = form.getOrDefault("name", "").trim();
            String status = form.getOrDefault("status", "pending").trim().toLowerCase(Locale.ROOT);
            DATABASE.saveBuddy(userId, new Buddy(name, status, LocalDate.now()));
            send(exchange, 201, "{\"saved\":true}");
        } catch (IllegalArgumentException e) {
            send(exchange, 400, jsonError(e.getMessage()));
        }
    }

    private static void updateBuddy(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to edit buddies.\"}");
            return;
        }
        Map<String, String> form = readForm(exchange);
        String id = form.getOrDefault("id", "");
        try {
            Buddy buddy = new Buddy(form.getOrDefault("name", ""), form.getOrDefault("status", ""),
                    LocalDate.now());
            if (id.isEmpty()) {
                send(exchange, 400, "{\"error\":\"Buddy ID is required.\"}");
            } else if (DATABASE.updateBuddy(userId, id, buddy.getName(), buddy.getStatus())) {
                send(exchange, 200, "{\"ok\":true}");
            } else {
                send(exchange, 404, "{\"error\":\"Buddy not found.\"}");
            }
        } catch (IllegalArgumentException e) {
            send(exchange, 400, jsonError(e.getMessage()));
        }
    }

    private static void sharedGoals(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to share a goal.\"}");
            return;
        }
        Map<String, String> form = readForm(exchange);
        String buddyId = form.getOrDefault("buddyId", "");
        String captureId = form.getOrDefault("captureId", "");
        if (buddyId.isEmpty() || captureId.isEmpty()) {
            send(exchange, 400, "{\"error\":\"Choose a buddy and an existing goal or habit.\"}");
        } else if (DATABASE.saveSharedGoal(userId, buddyId, captureId)) {
            send(exchange, 201, "{\"saved\":true}");
        } else {
            send(exchange, 400, "{\"error\":\"Choose an active buddy and an existing goal or habit.\"}");
        }
    }

    private static void updatePartnerProgress(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to update shared progress.\"}");
            return;
        }
        Map<String, String> form = readForm(exchange);
        int progress;
        try {
            progress = Integer.parseInt(form.getOrDefault("progress", ""));
        } catch (NumberFormatException e) {
            send(exchange, 400, "{\"error\":\"Partner progress must be a whole number from 0 to 100.\"}");
            return;
        }
        String id = form.getOrDefault("id", "");
        if (id.isEmpty() || progress < 0 || progress > 100) {
            send(exchange, 400, "{\"error\":\"Partner progress must be a whole number from 0 to 100.\"}");
        } else if (DATABASE.updatePartnerProgress(userId, id, progress)) {
            send(exchange, 200, "{\"ok\":true}");
        } else {
            send(exchange, 404, "{\"error\":\"Shared goal not found.\"}");
        }
    }

    private static void focusRoom(HttpExchange exchange) throws IOException, SQLException {
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to open your focus room.\"}");
            return;
        }
        if ("GET".equals(exchange.getRequestMethod())) {
            send(exchange, 200, jsonValue(DATABASE.getFocusRoom(userId)));
            return;
        }
        if (!requireMethod(exchange, "POST")) return;
        Map<String, String> form = readForm(exchange);
        String name = form.getOrDefault("roomName", "").trim();
        int focusMinutes;
        int breakMinutes;
        try {
            focusMinutes = Integer.parseInt(form.getOrDefault("focusMinutes", ""));
            breakMinutes = Integer.parseInt(form.getOrDefault("breakMinutes", ""));
        } catch (NumberFormatException e) {
            send(exchange, 400, "{\"error\":\"Enter valid focus and break durations.\"}");
            return;
        }
        if (name.isEmpty() || name.length() > 80 || focusMinutes < 1 || focusMinutes > 180 ||
                breakMinutes < 1 || breakMinutes > 60) {
            send(exchange, 400, "{\"error\":\"Use a room name up to 80 characters, focus 1–180 minutes, and break 1–60 minutes.\"}");
            return;
        }
        List<String> buddyIds = new ArrayList<>();
        String selectedIds = form.getOrDefault("buddyIds", "");
        if (!selectedIds.isEmpty()) {
            for (String buddyId : selectedIds.split(",")) {
                String normalized = buddyId.trim();
                if (!normalized.isEmpty()) {
                    if (buddyIds.contains(normalized)) {
                        send(exchange, 400, "{\"error\":\"Choose each room buddy only once.\"}");
                        return;
                    }
                    buddyIds.add(normalized);
                }
            }
        }
        if (!buddyIds.isEmpty()) {
            Set<String> available = new java.util.HashSet<>();
            for (Map<String, Object> buddy : DATABASE.listBuddies(userId)) {
                if ("active".equals(buddy.get("status"))) available.add(String.valueOf(buddy.get("id")));
            }
            if (!available.containsAll(buddyIds)) {
                send(exchange, 400, "{\"error\":\"Choose only active buddies in your profile.\"}");
                return;
            }
        }
        DATABASE.saveFocusRoom(userId, name, focusMinutes, breakMinutes, buddyIds);
        send(exchange, 200, "{\"saved\":true}");
    }

    private static void focusSessions(HttpExchange exchange) throws IOException, SQLException {
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to manage focus sessions.\"}");
            return;
        }
        if ("GET".equals(exchange.getRequestMethod())) {
            boolean todayOnly = "today=true".equals(exchange.getRequestURI().getRawQuery());
            send(exchange, 200, jsonValue(Map.of("sessions",
                    DATABASE.listFocusSessions(userId, todayOnly, LocalDate.now()))));
            return;
        }
        if (!requireMethod(exchange, "POST")) return;
        Map<String, String> form = readForm(exchange);
        int duration;
        try {
            duration = Integer.parseInt(form.getOrDefault("duration", ""));
        } catch (NumberFormatException e) {
            send(exchange, 400, "{\"error\":\"Focus duration must be from 1 to 180 minutes.\"}");
            return;
        }
        String taskId = form.getOrDefault("taskId", "").trim();
        String topic = form.getOrDefault("topic", "").trim();
        if (topic.length() > 120) {
            send(exchange, 400, "{\"error\":\"Focus topics must be 120 characters or fewer.\"}");
            return;
        }
        if (duration < 1 || duration > 180) {
            send(exchange, 400, "{\"error\":\"Focus duration must be from 1 to 180 minutes.\"}");
            return;
        }
        String taskTitle = "";
        if (!taskId.isEmpty()) {
            taskTitle = DATABASE.findActiveTaskTitle(userId, taskId);
            if (taskTitle == null) {
                send(exchange, 400, "{\"error\":\"Choose an existing task.\"}");
                return;
            }
        } else taskTitle = topic;
        DATABASE.addFocusSession(userId, duration, taskId, taskTitle, LocalDate.now());
        send(exchange, 201, "{\"saved\":true}");
    }

    private static void nudges(HttpExchange exchange) throws IOException, SQLException {
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to view nudges.\"}");
            return;
        }
        if ("GET".equals(exchange.getRequestMethod())) {
            LocalDate today = LocalDate.now();
            DATABASE.createStaleGoalNudges(userId, today);
            boolean todayOnly = "today=true".equals(exchange.getRequestURI().getRawQuery());
            send(exchange, 200, jsonValue(Map.of("nudges", DATABASE.listNudges(userId, todayOnly, today))));
            return;
        }
        if (!requireMethod(exchange, "POST")) return;
        Map<String, String> form = readForm(exchange);
        String buddyId = form.getOrDefault("buddyId", "");
        String message = form.getOrDefault("message", "");
        if (buddyId.isEmpty() || !NUDGE_MESSAGES.contains(message)) {
            send(exchange, 400, "{\"error\":\"Choose a buddy and one of the friendly preset messages.\"}");
            return;
        }
        String recipientName = null;
        for (Map<String, Object> buddy : DATABASE.listBuddies(userId)) {
            if (buddyId.equals(buddy.get("id")) && "active".equals(buddy.get("status"))) {
                recipientName = String.valueOf(buddy.get("name"));
                break;
            }
        }
        if (recipientName == null) {
            send(exchange, 400, "{\"error\":\"Choose an active buddy to receive this nudge.\"}");
        } else if (DATABASE.sendNudge(userId, buddyId, recipientName, message)) {
            send(exchange, 201, "{\"saved\":true}");
        } else {
            send(exchange, 400, "{\"error\":\"Could not send this nudge.\"}");
        }
    }

    private static void markNudgeRead(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to update nudges.\"}");
            return;
        }
        String id = readForm(exchange).getOrDefault("id", "");
        if (id.isEmpty()) {
            send(exchange, 400, "{\"error\":\"Nudge ID is required.\"}");
        } else if (DATABASE.markNudgeRead(userId, id)) {
            send(exchange, 200, "{\"ok\":true}");
        } else {
            send(exchange, 404, "{\"error\":\"Nudge not found.\"}");
        }
    }

    private static void suggestions(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "GET")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to view suggestions.\"}");
            return;
        }
        LocalDate today = LocalDate.now();
        Map<String, Object> result = SUGGESTION_SERVICE.suggest(
                DATABASE.listCaptures(userId), java.time.LocalDateTime.now(),
                DATABASE.listHandledSuggestions(userId, today));
        send(exchange, 200, jsonValue(result));
    }

    private static void suggestionAction(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to update suggestions.\"}");
            return;
        }
        Map<String, String> form = readForm(exchange);
        String key = form.getOrDefault("id", "");
        String action = form.getOrDefault("action", "");
        if (!SuggestionService.isValidSuggestionKey(key) ||
                (!action.equals("accepted") && !action.equals("dismissed"))) {
            send(exchange, 400, "{\"error\":\"Choose a valid suggestion and action.\"}");
            return;
        }
        LocalDate today = LocalDate.now();
        Set<String> handled = DATABASE.listHandledSuggestions(userId, today);
        if (handled.contains(key)) {
            send(exchange, 409, "{\"error\":\"You have already responded to this suggestion today.\"}");
            return;
        }
        Map<String, Object> current = SUGGESTION_SERVICE.suggest(
                DATABASE.listCaptures(userId), java.time.LocalDateTime.now(), handled);
        boolean available = ((List<?>) current.get("suggestions")).stream()
                .anyMatch(value -> key.equals(((Map<?, ?>) value).get("id")));
        if (!available) {
            send(exchange, 400, "{\"error\":\"This suggestion is no longer available.\"}");
            return;
        }
        DATABASE.saveSuggestionFeedback(userId, today, key, action);
        send(exchange, 200, "{\"saved\":true}");
    }

    private static void saveModuleEntry(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to save this entry.\"}");
            return;
        }
        Map<String, String> form = readForm(exchange);
        String type = form.getOrDefault("type", "").trim();
        String title = form.getOrDefault("title", "").trim();
        String details = form.getOrDefault("details", "").trim();
        if (!MODULE_ENTRY_TYPES.contains(type) || title.isEmpty() || title.length() > 200 ||
                details.length() > 4000) {
            send(exchange, 400, "{\"error\":\"Enter a valid type, title, and entry details.\"}");
            return;
        }
        if (type.equals("Event")) {
            try {
                java.time.LocalDateTime.parse(moduleField(details, "when"));
                int duration = Integer.parseInt(moduleField(details, "duration"));
                if (duration < 1 || duration > 720) throw new NumberFormatException();
            } catch (DateTimeParseException | NumberFormatException e) {
                send(exchange, 400, "{\"error\":\"Enter a valid event date, time, and duration from 1 to 720 minutes.\"}");
                return;
            }
        }
        if (type.equals("Goal")) {
            try {
                double progress = Double.parseDouble(moduleField(details, "progress"));
                if (!Double.isFinite(progress) || progress < 0 || progress > 100) throw new NumberFormatException();
            } catch (NumberFormatException e) {
                send(exchange, 400, "{\"error\":\"Goal progress must be a number from 0 to 100.\"}");
                return;
            }
        }
        DATABASE.saveCapture(userId, new ModuleEntry(title), type, details);
        send(exchange, 201, "{\"saved\":true}");
    }

    private static String moduleField(String details, String key) {
        String prefix = key + "=";
        for (String part : details.split(";")) {
            String value = part.trim();
            if (value.regionMatches(true, 0, prefix, 0, prefix.length())) {
                return value.substring(prefix.length()).trim();
            }
        }
        return "";
    }

    private static void listRecords(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "GET")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to view your records.\"}");
            return;
        }
        boolean deleted = "deleted=true".equals(exchange.getRequestURI().getRawQuery());
        StringBuilder json = new StringBuilder("{\"records\":[");
        boolean first = true;
        for (Map<String, Object> record : DATABASE.listRecords(userId, deleted)) {
            if (!first) json.append(',');
            first = false;
            json.append('{');
            boolean firstField = true;
            for (Map.Entry<String, Object> field : record.entrySet()) {
                if (!firstField) json.append(',');
                firstField = false;
                json.append('"').append(escape(field.getKey())).append("\":");
                Object value = field.getValue();
                if (value instanceof Number || value instanceof Boolean) json.append(value);
                else json.append('"').append(escape(String.valueOf(value))).append('"');
            }
            json.append('}');
        }
        send(exchange, 200, json.append("]}").toString());
    }

    private static void updateRecord(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to edit records.\"}");
            return;
        }
        Map<String, String> form = readForm(exchange);
        String kind = form.getOrDefault("kind", "");
        String id = form.getOrDefault("id", "");
        try {
            validateRecord(kind, form);
        } catch (IllegalArgumentException e) {
            send(exchange, 400, jsonError(e.getMessage()));
            return;
        }
        if (id.isEmpty()) {
            send(exchange, 400, "{\"error\":\"Record ID is required.\"}");
        } else if (DATABASE.updateRecord(userId, kind, id, form)) {
            send(exchange, 200, "{\"ok\":true}");
        } else {
            send(exchange, 404, "{\"error\":\"Record not found or date already in use.\"}");
        }
    }

    private static void validateRecord(String kind, Map<String, String> form) {
        if (kind.equals("capture")) {
            if (form.getOrDefault("title", "").trim().isEmpty()) throw new IllegalArgumentException("Title is required.");
            return;
        }
        String date = form.getOrDefault("date", "");
        try {
            if (LocalDate.parse(date).isAfter(LocalDate.now())) throw new IllegalArgumentException("Date cannot be in the future.");
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Enter a valid date.");
        }
        try {
            if (kind.equals("daily")) {
                double sleep = Double.parseDouble(form.getOrDefault("sleep", ""));
                int mood = Integer.parseInt(form.getOrDefault("mood", ""));
                if (!Double.isFinite(sleep) || sleep <= 0 || sleep > 24 || mood < 1 || mood > 5)
                    throw new IllegalArgumentException("Sleep must be 0–24 hours and mood 1–5.");
            } else if (kind.equals("eco")) {
                int tag = Integer.parseInt(form.getOrDefault("tag", ""));
                if (!(form.getOrDefault("itemType", "").equals("Meal") ||
                        form.getOrDefault("itemType", "").equals("Purchase")) ||
                        form.getOrDefault("label", "").trim().isEmpty() || tag < 1 || tag > 3)
                    throw new IllegalArgumentException("Enter a meal or purchase, label, and tag from 1 to 3.");
            } else if (kind.equals("balance")) {
                for (String area : BALANCE_AREAS) {
                    int count = Integer.parseInt(form.getOrDefault(area, ""));
                    if (count < 0 || count > 1000) throw new IllegalArgumentException("Counts must be between 0 and 1000.");
                }
            } else {
                throw new IllegalArgumentException("Unknown record type.");
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Enter valid numeric values.");
        }
    }

    private static void changeRecordState(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to manage records.\"}");
            return;
        }
        Map<String, String> form = readForm(exchange);
        String id = form.getOrDefault("id", "");
        String kind = form.getOrDefault("kind", "");
        String action = form.getOrDefault("action", "");
        if (id.isEmpty() || !Set.of("delete", "restore", "erase").contains(action)) {
            send(exchange, 400, "{\"error\":\"Choose a valid record and action.\"}");
        } else if (DATABASE.changeRecordState(userId, kind, id, action)) {
            send(exchange, 200, "{\"ok\":true}");
        } else {
            send(exchange, 404, "{\"error\":\"Record not found.\"}");
        }
    }

    // TASKS: Marks one of the signed-in user's tasks as complete.
    private static void completeCapture(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to update tasks.\"}");
            return;
        }
        String captureId = readForm(exchange).getOrDefault("id", "");
        if (captureId.isEmpty()) {
            send(exchange, 400, "{\"error\":\"Choose a task to complete.\"}");
        } else if (DATABASE.completeCapture(userId, captureId)) {
            send(exchange, 200, "{\"ok\":true}");
        } else {
            send(exchange, 404, "{\"error\":\"Task not found.\"}");
        }
    }

    // INSIGHTS: Calculates summaries from the signed-in user's weekly entries.
    private static void getInsights(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "GET")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to view insights.\"}");
            return;
        }
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        send(exchange, 200, jsonValue(INSIGHTS_SERVICE.dashboard(userId, LocalDate.now())));
    }

    // INSIGHTS: Validates and stores sleep, mood, and rest-day values.
    private static void saveDailyCheckIn(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to save check-ins.\"}");
            return;
        }
        Map<String, String> form = readForm(exchange);
        String date = form.getOrDefault("date", "");
        double sleep;
        int mood;
        try {
            if (LocalDate.parse(date).isAfter(LocalDate.now())) {
                throw new DateTimeParseException("Future date", date, 0);
            }
            sleep = Double.parseDouble(form.getOrDefault("sleep", ""));
            mood = Integer.parseInt(form.getOrDefault("mood", ""));
        } catch (NumberFormatException | DateTimeParseException e) {
            send(exchange, 400, "{\"error\":\"Enter a valid date, sleep amount, and mood.\"}");
            return;
        }
        if (!Double.isFinite(sleep) || sleep <= 0 || sleep > 24 || mood < 1 || mood > 5) {
            send(exchange, 400, "{\"error\":\"Sleep must be greater than 0 and at most 24 hours; mood must be 1–5.\"}");
            return;
        }
        boolean restDay = "true".equals(form.get("restDay"));
        DATABASE.saveDailyCheckIn(userId, date, sleep, mood, restDay);
        send(exchange, 200, "{\"ok\":true}");
    }

    // INSIGHTS: Validates and stores a meal or purchase eco tag.
    private static void saveEcoEntry(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to save eco entries.\"}");
            return;
        }
        Map<String, String> form = readForm(exchange);
        String date = form.getOrDefault("date", "");
        String type = form.getOrDefault("type", "");
        String label = form.getOrDefault("label", "").trim();
        int tag;
        try {
            if (LocalDate.parse(date).isAfter(LocalDate.now())) {
                throw new DateTimeParseException("Future date", date, 0);
            }
            tag = Integer.parseInt(form.getOrDefault("tag", ""));
        } catch (NumberFormatException | DateTimeParseException e) {
            send(exchange, 400, "{\"error\":\"Enter a valid date and eco tag.\"}");
            return;
        }
        if ((!type.equals("Meal") && !type.equals("Purchase")) || label.isEmpty() || tag < 1 || tag > 3) {
            send(exchange, 400, "{\"error\":\"Choose a meal or purchase and an eco tag from 1 to 3.\"}");
            return;
        }
        DATABASE.saveEcoEntry(userId, date, type, label, tag);
        send(exchange, 200, "{\"ok\":true}");
    }

    // INSIGHTS: Validates and stores activity counts for the balance wheel.
    private static void saveBalanceCounts(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to save balance counts.\"}");
            return;
        }
        Map<String, String> form = readForm(exchange);
        String date = form.getOrDefault("date", "");
        HashMap<String, Integer> counts = new HashMap<>();
        try {
            if (LocalDate.parse(date).isAfter(LocalDate.now())) {
                throw new DateTimeParseException("Future date", date, 0);
            }
            for (String area : BALANCE_AREAS) {
                int count = Integer.parseInt(form.getOrDefault(area, ""));
                if (count < 0 || count > 1000) throw new NumberFormatException();
                counts.put(area, count);
            }
        } catch (NumberFormatException | DateTimeParseException e) {
            send(exchange, 400, "{\"error\":\"Enter a valid date and non-negative counts for each area.\"}");
            return;
        }
        DATABASE.saveBalanceCounts(userId, date, counts);
        send(exchange, 200, "{\"ok\":true}");
    }

    private static void budget(HttpExchange exchange) throws IOException, SQLException {
        String method = exchange.getRequestMethod();
        if ("GET".equals(method)) {
            String userId = currentUser(exchange);
            if (userId == null) {
                send(exchange, 401, "{\"error\":\"Please sign in to view budget entries.\"}");
                return;
            }
            StringBuilder json = new StringBuilder("{\"entries\":[");
            boolean first = true;
            for (Database.BudgetRecord entry : DATABASE.listBudgetEntries(userId)) {
                if (!first) json.append(',');
                first = false;
                json.append("{\"id\":\"").append(escape(entry.getId()))
                        .append("\",\"amount\":").append(entry.getAmount().toPlainString())
                        .append(",\"currency\":\"").append(escape(entry.getCurrency()))
                        .append("\",\"description\":\"").append(escape(entry.getDescription()))
                        .append("\",\"type\":\"").append(escape(entry.getType()))
                        .append("\",\"category\":\"").append(escape(entry.getCategory()))
                        .append("\",\"date\":\"").append(escape(entry.getDate())).append("\"}");
            }
            send(exchange, 200, json.append("]}").toString());
        } else if ("POST".equals(method)) {
            String userId = currentUser(exchange);
            if (userId == null) {
                send(exchange, 401, "{\"error\":\"Please sign in to add budget entries.\"}");
                return;
            }
            try {
                DATABASE.addBudgetEntry(userId, parseBudgetEntry(readForm(exchange)));
            } catch (IllegalArgumentException e) {
                send(exchange, 400, jsonError(e.getMessage()));
                return;
            }
            send(exchange, 201, "{\"ok\":true}");
        } else {
            requireMethod(exchange, "GET");
        }
    }

    private static void updateBudget(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to edit budget entries.\"}");
            return;
        }
        Map<String, String> form = readForm(exchange);
        String id = form.getOrDefault("id", "");
        try {
            Expense entry = parseBudgetEntry(form);
            if (id.isEmpty()) {
                send(exchange, 400, "{\"error\":\"Entry ID is required.\"}");
            } else if (DATABASE.updateBudgetEntry(userId, id, entry)) {
                send(exchange, 200, "{\"ok\":true}");
            } else {
                send(exchange, 404, "{\"error\":\"Budget entry not found.\"}");
            }
        } catch (IllegalArgumentException e) {
            send(exchange, 400, jsonError(e.getMessage()));
        }
    }

    private static void deleteBudget(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to delete budget entries.\"}");
            return;
        }
        String id = readForm(exchange).getOrDefault("id", "");
        if (id.isEmpty()) {
            send(exchange, 400, "{\"error\":\"Entry ID is required.\"}");
        } else if (DATABASE.deleteBudgetEntry(userId, id)) {
            send(exchange, 200, "{\"ok\":true}");
        } else {
            send(exchange, 404, "{\"error\":\"Budget entry not found.\"}");
        }
    }

    private static Expense parseBudgetEntry(Map<String, String> form) {
        String amountText = form.getOrDefault("amount", "").trim();
        BigDecimal amount;
        try {
            amount = new BigDecimal(amountText);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Enter a valid amount greater than zero.");
        }
        String currency = form.getOrDefault("currency", "");
        String type = form.getOrDefault("type", "");
        String category = form.getOrDefault("category", "").trim();
        String date = form.getOrDefault("date", "");
        String description = form.getOrDefault("description", "").trim();
        if (amount.signum() <= 0 || !CURRENCIES.contains(currency) ||
                (!type.equals("Income") && !type.equals("Expense")) || category.isEmpty()) {
            throw new IllegalArgumentException("Enter a positive amount, supported currency, type, and category.");
        }
        try {
            LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Enter a valid date.");
        }
        return new Expense(category, amount, category, currency, description, type, date);
    }

    // QUICK CAPTURE: Parses a request and saves it only after confirmation.
    private static void capture(HttpExchange exchange, boolean confirm) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to save captures.\"}");
            return;
        }
        String text;
        Map<String, String> edits = null;
        if (confirm) {
            edits = readForm(exchange);
            text = edits.getOrDefault("text", "").trim();
        } else {
            try (var body = exchange.getRequestBody()) {
                byte[] content = body.readNBytes(16_385);
                if (content.length > 16_384) {
                    send(exchange, 400, "{\"error\":\"Capture text is too long.\"}");
                    return;
                }
                text = new String(content, StandardCharsets.UTF_8);
            }
        }
        try {
            Item item = PARSER.parse(text);
            Capture capture = describe(item);
            if (confirm) {
                String module = edits.getOrDefault("module", capture.getType()).trim();
                String title = edits.getOrDefault("title", capture.getTitle()).trim();
                String details = edits.getOrDefault("details", capture.getDetails()).trim();
                if ("Budget".equals(module) || "Expense".equals(module) || "Income".equals(module)) {
                    BigDecimal amount;
                    try {
                        amount = new BigDecimal(edits.getOrDefault("amount",
                                item instanceof Expense ? ((Expense) item).getAmount().toPlainString() : "0"));
                    } catch (NumberFormatException e) {
                        throw new ValidationException("Enter a valid amount greater than zero.");
                    }
                    if (amount.signum() <= 0) throw new ValidationException("Enter a valid amount greater than zero.");
                    String currency = edits.getOrDefault("currency", "AED").toUpperCase(Locale.ROOT);
                    if (!CURRENCIES.contains(currency)) throw new ValidationException("Choose a supported currency.");
                    String date = edits.getOrDefault("date", LocalDate.now().toString());
                    try { LocalDate.parse(date); }
                    catch (DateTimeParseException e) { throw new ValidationException("Enter a valid date."); }
                    String type = edits.getOrDefault("type",
                            item instanceof Expense ? ((Expense) item).getType() : "Expense");
                    if (!type.equals("Income") && !type.equals("Expense")) type = "Expense";
                    Expense expense = new Expense(title, amount, details.isEmpty() ? "Other" : details,
                            currency, details, type, date);
                    DATABASE.addBudgetEntry(userId, expense);
                } else if ("Eco".equals(module) || "Ecological footprint".equals(module)) {
                    String date = edits.getOrDefault("date", LocalDate.now().toString());
                    try { LocalDate.parse(date); }
                    catch (DateTimeParseException e) { throw new ValidationException("Enter a valid date."); }
                    String ecoType = edits.getOrDefault("type", "Purchase");
                    if (!ecoType.equals("Meal") && !ecoType.equals("Purchase")) ecoType = "Purchase";
                    DATABASE.saveEcoEntry(userId, date, ecoType, title, 2);
                    DATABASE.saveCapture(userId, new ModuleEntry(title), "Eco", details);
                } else if ("Health".equals(module) || "HealthEntry".equals(module) || "Sleep".equals(module)) {
                    if ("Sleep".equals(module) && item instanceof HealthEntry) {
                        String date = edits.getOrDefault("date", LocalDate.now().toString());
                        try { LocalDate.parse(date); }
                        catch (DateTimeParseException e) { throw new ValidationException("Enter a valid date."); }
                        BigDecimal hours = edits.get("amount") == null
                                ? ((HealthEntry) item).getValue()
                                : new BigDecimal(edits.get("amount"));
                        DATABASE.saveDailyCheckIn(userId, date, hours.doubleValue(), 3, false);
                    }
                    DATABASE.saveCapture(userId, new ModuleEntry(title), "HealthEntry", details);
                } else {
                    String captureType = "Task".equals(module) ? "Task"
                            : "Meal".equals(module) ? "Meal"
                            : "Goal".equals(module) ? "Goal"
                            : "Habit".equals(module) ? "Habit" : "Note";
                    if (captureType.equals("Task") && !moduleField(details, "duration").isEmpty()) {
                        try {
                            int duration = Integer.parseInt(moduleField(details, "duration"));
                            if (duration < 1 || duration > 720) throw new NumberFormatException();
                        } catch (NumberFormatException e) {
                            throw new ValidationException("Task duration must be from 1 to 720 minutes.");
                        }
                    }
                    DATABASE.saveCapture(userId, new ModuleEntry(title), captureType, details);
                }
            }
            int status = 200;
            if (confirm) status = 201;
            send(exchange, status, "{\"type\":\"" + capture.getType()
                    + "\",\"title\":\"" + escape(capture.getTitle()) + "\",\"summary\":\""
                    + escape(capture.getSummary()) + "\",\"module\":\"" + escape(capture.getModule())
                    + "\",\"details\":\"" + escape(capture.getDetails()) + "\",\"amount\":\""
                    + escape(capture.getAmount()) + "\",\"currency\":\"" + escape(capture.getCurrency())
                    + "\",\"date\":\"" + escape(capture.getDate()) + "\",\"saved\":" + confirm + "}");
        } catch (ValidationException e) {
            send(exchange, 400, jsonError(e.getMessage()));
        }
    }

    // POLYMORPHISM: Formats a supported Item subtype for the capture preview.
    private static Capture describe(Item item) {
        String type;
        String details;
        String module;
        String amount = "";
        String currency = "AED";
        String date = LocalDate.now().toString();
        if (item instanceof Task) {
            Task task = (Task) item;
            type = "Task";
            module = "Tasks";
            details = task.getDueText().replace(" at ", " ") + (task.getDueText().isEmpty() ? "" : " - ")
                    + task.getPriority().name().toLowerCase() + " priority";
            date = task.getDueText().matches("\\d{4}-\\d{2}-\\d{2}") ? task.getDueText() : date;
        } else if (item instanceof Expense) {
            Expense expense = (Expense) item;
            type = "Expense";
            module = "Budget";
            amount = expense.getAmount().toPlainString();
            currency = expense.getCurrency();
            date = expense.getDate();
            details = expense.getDescription().isEmpty() ? expense.getCategory() : expense.getDescription();
        } else if (item instanceof HealthEntry) {
            HealthEntry health = (HealthEntry) item;
            type = "HealthEntry";
            module = "Health";
            details = health.getValue().stripTrailingZeros().toPlainString() + " " + health.getUnit();
            amount = health.getValue().stripTrailingZeros().toPlainString();
        } else if (item instanceof Habit) {
            Habit habit = (Habit) item;
            type = "Habit";
            module = "Habits";
            details = habit.getCadence();
        } else if (item instanceof QuickParser.ParsedEntry) {
            QuickParser.ParsedEntry parsed = (QuickParser.ParsedEntry) item;
            type = parsed.getModule();
            module = switch (type) {
                case "Meal" -> "Meals";
                case "Goal" -> "Goals";
                case "Eco" -> "Ecological footprint";
                case "HealthEntry" -> "Health";
                default -> "Notes";
            };
            details = parsed.getDetails();
            date = parsed.getDate().isEmpty() ? date : parsed.getDate();
            if (parsed.getAmount() != null) amount = parsed.getAmount().toPlainString();
            currency = parsed.getCurrency();
        } else {
            type = "Note";
            module = "Notes";
            details = "";
        }
        String title = item.getTitle();
        if (item instanceof HealthEntry && "Sleep".equals(title)) module = "Sleep";
        if (item instanceof HealthEntry) title = "Sleep";
        return new Capture(type, title, details, module + " - " + title + " - " + details,
                module, amount, currency, date);
    }

    // EXPORT: Downloads the signed-in user's captures as CSV.
    private static void exportCsv(HttpExchange exchange) throws IOException, SQLException {
        if (!requireMethod(exchange, "GET")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to export captures.\"}");
            return;
        }
        StringBuilder csv = new StringBuilder("Type,Title,Details,Completed\r\n");
        for (Database.CaptureRecord capture : DATABASE.listCaptures(userId)) {
            csv.append(csvValue(capture.getType())).append(',')
                    .append(csvValue(capture.getTitle())).append(',')
                    .append(csvValue(capture.getDetails())).append(',')
                    .append(capture.isCompleted()).append("\r\n");
        }
        exchange.getResponseHeaders().set("Content-Type", "text/csv; charset=utf-8");
        exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"lumen-captures.csv\"");
        byte[] content = csv.toString().getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(200, content.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(content);
        }
    }

    // BACKUP: Creates a downloadable copy of the SQLite database.
    private static void backup(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "GET")) return;
        if (currentUser(exchange) == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to create a backup.\"}");
            return;
        }
        Path databaseFile = Path.of("data", "lumen.db");
        if (!Files.isRegularFile(databaseFile)) {
            send(exchange, 404, "{\"error\":\"No database backup is available.\"}");
            return;
        }
        exchange.getResponseHeaders().set("Content-Type", "application/x-sqlite3");
        exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"lumen-backup.db\"");
        byte[] content = Files.readAllBytes(databaseFile);
        exchange.sendResponseHeaders(200, content.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(content);
        }
    }

    private static String csvValue(String value) {
        String escaped = value.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }

    // PAGES: Serves static resources and protects the dashboard with a session check.
    private static void servePage(HttpExchange exchange) throws IOException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            send(exchange, 405, "Method not allowed");
            return;
        }
        String path = exchange.getRequestURI().getPath();
        String name = path.equals("/") ? "index.html" : path.substring(1);
        if (!WEB_FILES.contains(name)) {
            send(exchange, 404, "Not found");
            return;
        }
        if (name.equals("app.html") && currentUser(exchange) == null) {
            exchange.getResponseHeaders().set("Location", "/login.html");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
            return;
        }
        try (var input = Main.class.getResourceAsStream("/web/" + name)) {
            if (input == null) {
                send(exchange, 404, "Not found");
                return;
            }
            byte[] content = input.readAllBytes();
            exchange.getResponseHeaders().set("Content-Type", contentType(name));
            if (name.equals("app.html")) exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.sendResponseHeaders(200, content.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(content);
            }
        } finally {
            exchange.close();
        }
    }

    // HTTP: Rejects requests that use the wrong method.
    private static boolean requireMethod(HttpExchange exchange, String method) throws IOException {
        if (method.equals(exchange.getRequestMethod())) return true;
        exchange.getResponseHeaders().set("Allow", method);
        send(exchange, 405, "{\"error\":\"Use " + method + " for this request.\"}");
        return false;
    }

    // FORMS: Reads small URL-encoded form submissions.
    private static Map<String, String> readForm(HttpExchange exchange) throws IOException {
        String body;
        try (var input = exchange.getRequestBody()) {
            byte[] content = input.readNBytes(16_385);
            if (content.length > 16_384) throw new IOException("Form is too large.");
            body = new String(content, StandardCharsets.UTF_8);
        }
        Map<String, String> values = new HashMap<>();
        for (String part : body.split("&")) {
            String[] pair = part.split("=", 2);
            try {
                values.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                        pair.length == 1 ? "" : URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
            } catch (IllegalArgumentException e) {
                throw new IOException("Invalid form encoding.", e);
            }
        }
        return values;
    }

    // SESSIONS: Creates a random token and sends it in an HttpOnly cookie.
    private static void sendWithSession(HttpExchange exchange, int status, String userId) throws IOException {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        SESSIONS.put(token, userId);
        exchange.getResponseHeaders().add("Set-Cookie",
                "lumen_session=" + token + "; Path=/; HttpOnly; SameSite=Strict");
        send(exchange, status, "{\"ok\":true}");
    }

    // SESSIONS: Looks up the current user's ID from the request cookie.
    private static String currentUser(HttpExchange exchange) {
        String token = sessionToken(exchange);
        if (token == null) return null;
        return SESSIONS.get(token);
    }

    // SESSIONS: Reads the Lumen token from the Cookie header.
    private static String sessionToken(HttpExchange exchange) {
        String cookie = exchange.getRequestHeaders().getFirst("Cookie");
        if (cookie == null) return null;
        for (String part : cookie.split(";")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length == 2 && pair[0].equals("lumen_session")) return pair[1];
        }
        return null;
    }

    // PAGES: Selects a content type from the static file name.
    private static String contentType(String name) {
        if (name.endsWith(".html")) return "text/html; charset=utf-8";
        if (name.endsWith(".css")) return "text/css; charset=utf-8";
        return "text/javascript; charset=utf-8";
    }

    // JSON: Writes a response body and closes its output stream.
    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] content = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, content.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(content);
        }
    }

    // JSON: Escapes a message before adding it to a JSON response.
    private static String jsonError(String message) {
        return "{\"error\":\"" + escape(message) + "\"}";
    }

    private static String jsonValue(Object value) {
        if (value == null) return "null";
        if (value instanceof String) return "\"" + escape((String) value) + "\"";
        if (value instanceof Boolean) return value.toString();
        if (value instanceof Number) {
            if (value instanceof Double && !Double.isFinite((Double) value)) return "null";
            return value.toString();
        }
        if (value instanceof Map<?, ?>) {
            StringBuilder json = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                if (!first) json.append(',');
                first = false;
                json.append(jsonValue(String.valueOf(entry.getKey()))).append(':')
                        .append(jsonValue(entry.getValue()));
            }
            return json.append('}').toString();
        }
        if (value instanceof Iterable<?>) {
            StringBuilder json = new StringBuilder("[");
            boolean first = true;
            for (Object item : (Iterable<?>) value) {
                if (!first) json.append(',');
                first = false;
                json.append(jsonValue(item));
            }
            return json.append(']').toString();
        }
        return jsonValue(String.valueOf(value));
    }

    // JSON: Escapes characters that are special inside JSON strings.
    private static String escape(String value) {
        StringBuilder escaped = new StringBuilder();
        for (char character : value.toCharArray()) {
            if (character == '\\') escaped.append("\\\\");
            else if (character == '"') escaped.append("\\\"");
            else if (character == '\n') escaped.append("\\n");
            else if (character == '\r') escaped.append("\\r");
            else if (character < 0x20) escaped.append(String.format("\\u%04x", (int) character));
            else escaped.append(character);
        }
        return escaped.toString();
    }

    private static final class ModuleEntry extends Item {
        private ModuleEntry(String title) {
            super(title);
        }
    }

    // DATA MODEL: Holds preview text for one parsed capture.
    private static final class Capture {
        private final String type;
        private final String title;
        private final String details;
        private final String summary;
        private final String module;
        private final String amount;
        private final String currency;
        private final String date;

        // DATA MODEL: Creates preview fields for the HTTP response.
        private Capture(String type, String title, String details, String summary,
                        String module, String amount, String currency, String date) {
            this.type = type;
            this.title = title;
            this.details = details;
            this.summary = summary;
            this.module = module;
            this.amount = amount;
            this.currency = currency;
            this.date = date;
        }

        // DATA MODEL: Returns the capture type.
        private String getType() {
            return type;
        }

        // DATA MODEL: Returns the capture title.
        private String getTitle() {
            return title;
        }

        // DATA MODEL: Returns the capture details.
        private String getDetails() {
            return details;
        }

        // DATA MODEL: Returns the human-readable preview.
        private String getSummary() {
            return summary;
        }

        private String getModule() { return module; }
        private String getAmount() { return amount; }
        private String getCurrency() { return currency; }
        private String getDate() { return date; }
    }
}
