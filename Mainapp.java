import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpExchange;
import java.io.*;
import java.net.InetSocketAddress;
import java.sql.*;
import java.util.*;
import java.util.stream.Collectors;

public class Mainapp {

    public static void main(String[] args) {
        try {
            System.out.println("Starting Fixed Consolidated Grocery Backend...");
            System.out.println("Database User: root, Password: varshitha");
            RestServer.start();
        } catch (Exception e) {
            System.err.println("Fatal Error: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public static class RestServer {
        private static DBHandler db = new DBHandler();

        public static void start() throws IOException {
            HttpServer server = HttpServer.create(new InetSocketAddress(8082), 0);
            
            // 1. Products Handler
            HttpHandler productHandler = (exchange) -> {
                handleCORS(exchange);
                if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(204, -1);
                    exchange.getResponseBody().close();
                    return;
                }
                if ("GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                    try {
                        List<Map<String, Object>> products = db.getAllProducts();
                        sendResponse(exchange, toJson(products), 200);
                    } catch (Exception e) {
                        sendResponse(exchange, "{\"error\":\"" + e.getMessage() + "\"}", 500);
                    }
                } else {
                    exchange.sendResponseHeaders(405, -1);
                    exchange.getResponseBody().close();
                }
            };
            server.createContext("/products", productHandler);
            server.createContext("/api/products", productHandler);

            // 2. Login Handler
            server.createContext("/api/login", (exchange) -> {
                handleCORS(exchange);
                if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(204, -1);
                    exchange.getResponseBody().close();
                    return;
                }
                if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                    try {
                        String body = getRequestBody(exchange);
                        String email = extractJson(body, "email");
                        String password = extractJson(body, "password");
                        
                        Map<String, Object> user = db.login(email, password, "ADMIN");
                        if (user == null) user = db.login(email, password, "USER");

                        if (user != null) {
                            user.put("otp", String.valueOf(1000 + new Random().nextInt(9000)));
                            sendResponse(exchange, toJson(user), 200);
                        } else {
                            sendResponse(exchange, "{\"error\":\"Invalid credentials\"}", 401);
                        }
                    } catch (Exception e) {
                        sendResponse(exchange, "{\"error\":\"" + e.getMessage() + "\"}", 500);
                    }
                }
            });

            // 3. Register Handler
            server.createContext("/api/register", (exchange) -> {
                handleCORS(exchange);
                if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(204, -1);
                    exchange.getResponseBody().close();
                    return;
                }
                if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                    try {
                        String body = getRequestBody(exchange);
                        boolean success = db.register(
                            extractJson(body, "name"), extractJson(body, "email"),
                            extractJson(body, "password"), extractJson(body, "address"),
                            extractJson(body, "phone")
                        );
                        if (success) sendResponse(exchange, "{\"message\":\"Registered\"}", 200);
                        else sendResponse(exchange, "{\"error\":\"Failed\"}", 400);
                    } catch (Exception e) {
                        sendResponse(exchange, "{\"error\":\"" + e.getMessage() + "\"}", 500);
                    }
                }
            });

            System.out.println("JDBC REST Server started on http://localhost:8082");
            server.start();
        }

        private static void handleCORS(HttpExchange exchange) {
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS, PUT, DELETE");
            exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, Authorization");
            exchange.getResponseHeaders().set("Access-Control-Max-Age", "3600");
        }

        private static void sendResponse(HttpExchange exchange, String response, int code) throws IOException {
            byte[] bytes = response.getBytes("UTF-8");
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(code, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) { 
                os.write(bytes); 
            }
        }

        private static String getRequestBody(HttpExchange exchange) throws IOException {
            return new BufferedReader(new InputStreamReader(exchange.getRequestBody())).lines().collect(Collectors.joining("\n"));
        }

        private static String extractJson(String json, String key) {
            String pV = "\"" + key + "\":\"";
            int s = json.indexOf(pV);
            if (s != -1) return json.substring(s + pV.length(), json.indexOf("\"", s + pV.length()));
            
            String pN = "\"" + key + "\":";
            s = json.indexOf(pN);
            if (s != -1) {
                int e = json.indexOf(",", s);
                if (e == -1) e = json.indexOf("}", s);
                if (e == -1) return json.substring(s + pN.length()).trim();
                return json.substring(s + pN.length(), e).trim();
            }
            return "";
        }

        private static String toJson(Object obj) {
            if (obj instanceof List) return "[" + ((List<?>) obj).stream().map(RestServer::toJson).collect(Collectors.joining(",")) + "]";
            if (obj instanceof Map) {
                Map<?, ?> map = (Map<?, ?>) obj;
                return "{" + map.entrySet().stream()
                        .map(e -> "\"" + e.getKey() + "\":" + (e.getValue() instanceof String ? "\"" + e.getValue() + "\"" : e.getValue()))
                        .collect(Collectors.joining(",")) + "}";
            }
            return String.valueOf(obj);
        }
    }

    public static class DBHandler {
        private String url = "jdbc:mysql://localhost:3306/grocery";
        private String user = "root";
        private String pass = "varshitha";

        private Connection getCon() throws Exception {
            Class.forName("com.mysql.cj.jdbc.Driver");
            return DriverManager.getConnection(url, user, pass);
        }

        public Map<String, Object> login(String email, String password, String role) throws Exception {
            try (Connection c = getCon()) {
                PreparedStatement ps = c.prepareStatement("SELECT * FROM users WHERE email=? AND password=? AND role=?");
                ps.setString(1, email); ps.setString(2, password); ps.setString(3, role);
                ResultSet rs = ps.executeQuery();
                if (rs.next()) {
                    Map<String, Object> m = new HashMap<>();
                    m.put("id", rs.getInt("id")); m.put("name", rs.getString("name"));
                    m.put("email", rs.getString("email")); m.put("role", rs.getString("role"));
                    return m;
                }
                return null;
            }
        }

        public boolean register(String n, String e, String p, String a, String ph) throws Exception {
            try (Connection c = getCon()) {
                PreparedStatement ps = c.prepareStatement("INSERT INTO users(name,email,password,address,phone,role) VALUES(?,?,?,?,?,'USER')");
                ps.setString(1, n); ps.setString(2, e); ps.setString(3, p); ps.setString(4, a); ps.setString(5, ph);
                return ps.executeUpdate() > 0;
            }
        }

        public List<Map<String, Object>> getAllProducts() throws Exception {
            List<Map<String, Object>> l = new ArrayList<>();
            try (Connection c = getCon()) {
                ResultSet rs = c.createStatement().executeQuery("SELECT * FROM products");
                while (rs.next()) {
                    Map<String, Object> m = new HashMap<>();
                    m.put("id", rs.getInt("id")); m.put("name", rs.getString("name"));
                    m.put("price", rs.getDouble("price"));
                    l.add(m);
                }
            }
            return l;
        }
    }
}
