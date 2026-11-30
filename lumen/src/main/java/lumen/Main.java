package lumen;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

// HTTP SERVER: Starts Lumen and handles its pages and account endpoints.
public final class Main {
    private static final QuickParser PARSER = new QuickParser();
    private static final Database DATABASE;
    private static final Map<String, String> SESSIONS = Collections.synchronizedMap(new HashMap<>());
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<String> WEB_FILES = Set.of("index.html", "login.html", "app.html", "style.css", "app.js");
    private static final String[] BALANCE_AREAS = {
            "Health", "Career", "Finance", "Relationships",
            "Growth", "Fun", "Environment", "Rest"
    };

    static {
        try {
            DATABASE = new Database(Path.of("data", "lumen.db"));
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

    // HTTP API: Routes requests to the matching account or capture method.
    private static void handleApi(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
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
            } else if (path.equals("/api/capture/parse")) {
                capture(exchange, false);
            } else if (path.equals("/api/capture/confirm")) {
                capture(exchange, true);
            } else {
                send(exchange, 404, "{\"error\":\"Not found.\"}");
            }
        } catch (SQLException e) {
            send(exchange, 500, "{\"error\":\"A database error occurred. Please try again.\"}");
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
                    .append("\",\"completed\":").append(capture.isCompleted()).append("}");
        }
        send(exchange, 200, json.append("]}").toString());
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
        Insights.WeeklyData data = DATABASE.weeklyInsights(userId);
        String pace = Insights.sustainablePace(data.getOpenTasks(), data.getAverageSleep(),
                data.getRestDays(), data.getSleepDays());
        String eco = Insights.ecoSummary(data.getEcoTags());
        String correlation = Insights.sleepMoodCorrelation(data.getSleepHours(), data.getMoods());
        HashMap<String, Integer> wheel = Insights.balanceWheel(data.getBalanceCounts());
        StringBuilder json = new StringBuilder("{\"pace\":\"").append(escape(pace))
                .append("\",\"eco\":\"").append(escape(eco))
                .append("\",\"correlation\":\"").append(escape(correlation))
                .append("\",\"balance\":{");
        for (int index = 0; index < BALANCE_AREAS.length; index++) {
            if (index > 0) json.append(',');
            String area = BALANCE_AREAS[index];
            json.append('"').append(area).append("\":").append(wheel.get(area));
        }
        send(exchange, 200, json.append("}}").toString());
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
            LocalDate.parse(date);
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
            LocalDate.parse(date);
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
            LocalDate.parse(date);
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

    // QUICK CAPTURE: Parses a request and saves it only after confirmation.
    private static void capture(HttpExchange exchange, boolean confirm) throws IOException, SQLException {
        if (!requireMethod(exchange, "POST")) return;
        String userId = currentUser(exchange);
        if (userId == null) {
            send(exchange, 401, "{\"error\":\"Please sign in to save captures.\"}");
            return;
        }
        String text;
        try (var body = exchange.getRequestBody()) {
            byte[] content = body.readNBytes(16_385);
            if (content.length > 16_384) {
                send(exchange, 400, "{\"error\":\"Capture text is too long.\"}");
                return;
            }
            text = new String(content, StandardCharsets.UTF_8);
        }
        try {
            Item item = PARSER.parse(text);
            Capture capture = describe(item);
            if (confirm) DATABASE.saveCapture(userId, item, capture.getType(), capture.getDetails());
            int status = 200;
            if (confirm) status = 201;
            send(exchange, status, "{\"type\":\"" + capture.getType()
                    + "\",\"title\":\"" + escape(capture.getTitle()) + "\",\"summary\":\""
                    + escape(capture.getSummary()) + "\",\"saved\":" + confirm + "}");
        } catch (ValidationException e) {
            send(exchange, 400, jsonError(e.getMessage()));
        }
    }

    // POLYMORPHISM: Formats a supported Item subtype for the capture preview.
    private static Capture describe(Item item) {
        String type;
        String details;
        if (item instanceof Task) {
            Task task = (Task) item;
            type = "Task";
            details = task.getDueText().replace(" at ", " ") + (task.getDueText().isEmpty() ? "" : " - ")
                    + task.getPriority().name().toLowerCase() + " priority";
        } else if (item instanceof Expense) {
            Expense expense = (Expense) item;
            type = "Expense";
            details = expense.getAmount().toPlainString() + " - " + expense.getCategory();
        } else if (item instanceof HealthEntry) {
            HealthEntry health = (HealthEntry) item;
            type = "HealthEntry";
            details = health.getValue().stripTrailingZeros().toPlainString() + " " + health.getUnit();
        } else {
            type = "Habit";
            Habit habit = (Habit) item;
            details = habit.getCadence();
        }
        String title = item.getTitle();
        if (item instanceof HealthEntry) title = "Sleep";
        return new Capture(type, title, details, type + " - " + title + " - " + details);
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
            values.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                    pair.length == 1 ? "" : URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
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

    // JSON: Escapes characters that are special inside JSON strings.
    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

    // DATA MODEL: Holds preview text for one parsed capture.
    private static final class Capture {
        private final String type;
        private final String title;
        private final String details;
        private final String summary;

        // DATA MODEL: Creates preview fields for the HTTP response.
        private Capture(String type, String title, String details, String summary) {
            this.type = type;
            this.title = title;
            this.details = details;
            this.summary = summary;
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
    }
}
