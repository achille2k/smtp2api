package ratesboard;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Zero-dependency Servlet for persisting configuration and reverse-proxying internal APIs.
 * Endpoints:
 *   GET  /api/config   -> returns public config JSON
 *   POST /api/auth     -> verifies SHA-256 password and returns a session token
 *   POST /api/config   -> requires X-Auth-Token header; saves updated config JSON to disk
 *   GET  /api/tygia    -> reverse proxy to configured tygiaApiUrl (server-to-server)
 *   GET  /api/laisuat  -> reverse proxy to configured laisuatApiUrl (server-to-server)
 */
public class ConfigServlet extends HttpServlet {
    private static final long serialVersionUID = 1L;
    private static final long TOKEN_TTL_MS = 2L * 60L * 60L * 1000L; // 2 hours
    private static final int PROXY_CONNECT_TIMEOUT_MS = 10000;
    private static final int PROXY_READ_TIMEOUT_MS = 15000;

    private static final String DEFAULT_TYGIA_API = "https://rates-api.achille2k.workers.dev/tygia";
    private static final String DEFAULT_LAISUAT_API = "https://rates-api.achille2k.workers.dev/laisuat";

    // SHA-256 hash of default admin password
    private static final String DEFAULT_PASSWORD_SHA256 =
            "0e9b19cf5d45df84fc729e4d1937bc2688e571d33b7038dfe2e7b8dc343da369";

    private static final Map<String, Long> ACTIVE_TOKENS = new ConcurrentHashMap<String, Long>();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Object FILE_LOCK = new Object();

    private Path configFilePath;
    private Path authFilePath;

    @Override
    public void init() throws ServletException {
        Path baseDir = resolveStorageDir();
        try {
            Files.createDirectories(baseDir);
        } catch (IOException e) {
            throw new ServletException("Cannot create config directory: " + baseDir, e);
        }
        this.configFilePath = baseDir.resolve("rates-board-config.json");
        this.authFilePath = baseDir.resolve("rates-board-auth.txt");

        synchronized (FILE_LOCK) {
            try {
                if (!Files.exists(authFilePath)) {
                    String initialPwd = System.getProperty("rates.config.password");
                    if (initialPwd == null || initialPwd.trim().isEmpty()) {
                        initialPwd = System.getenv("RATES_CONFIG_PASSWORD");
                    }
                    String initialHash = (initialPwd == null || initialPwd.trim().isEmpty())
                            ? DEFAULT_PASSWORD_SHA256
                            : sha256Hex(initialPwd);
                    Files.write(authFilePath, initialHash.getBytes(StandardCharsets.UTF_8));
                }
                if (!Files.exists(configFilePath)) {
                    Files.write(configFilePath, getDefaultConfigJson().getBytes(StandardCharsets.UTF_8));
                }
            } catch (IOException e) {
                throw new ServletException("Failed to initialize config files", e);
            }
        }
    }

    private Path resolveStorageDir() {
        String customDir = System.getProperty("rates.config.dir");
        if (customDir != null && !customDir.trim().isEmpty()) {
            return Paths.get(customDir.trim());
        }
        String envDir = System.getenv("RATES_CONFIG_DIR");
        if (envDir != null && !envDir.trim().isEmpty()) {
            return Paths.get(envDir.trim());
        }
        String catalinaBase = System.getProperty("catalina.base");
        if (catalinaBase != null && !catalinaBase.trim().isEmpty()) {
            return Paths.get(catalinaBase.trim(), "conf", "rates-board");
        }
        return Paths.get(System.getProperty("user.home", "."), ".rates-board");
    }

    private String getDefaultConfigJson() {
        return "{\n"
                + "  \"tygiaApiUrl\": \"" + DEFAULT_TYGIA_API + "\",\n"
                + "  \"laisuatApiUrl\": \"" + DEFAULT_LAISUAT_API + "\",\n"
                + "  \"pageIntervalSeconds\": 10,\n"
                + "  \"refreshIntervalSeconds\": 30,\n"
                + "  \"currencies\": [\n"
                + "    {\"code\": \"USD\", \"enabled\": true},\n"
                + "    {\"code\": \"EUR\", \"enabled\": true},\n"
                + "    {\"code\": \"GBP\", \"enabled\": true},\n"
                + "    {\"code\": \"JPY\", \"enabled\": true},\n"
                + "    {\"code\": \"AUD\", \"enabled\": true},\n"
                + "    {\"code\": \"SGD\", \"enabled\": true},\n"
                + "    {\"code\": \"THB\", \"enabled\": true},\n"
                + "    {\"code\": \"CAD\", \"enabled\": true},\n"
                + "    {\"code\": \"CHF\", \"enabled\": true},\n"
                + "    {\"code\": \"HKD\", \"enabled\": true},\n"
                + "    {\"code\": \"CNY\", \"enabled\": true},\n"
                + "    {\"code\": \"DKK\", \"enabled\": true},\n"
                + "    {\"code\": \"INR\", \"enabled\": true},\n"
                + "    {\"code\": \"KRW\", \"enabled\": true},\n"
                + "    {\"code\": \"KWD\", \"enabled\": true},\n"
                + "    {\"code\": \"MYR\", \"enabled\": true},\n"
                + "    {\"code\": \"NOK\", \"enabled\": true},\n"
                + "    {\"code\": \"RUB\", \"enabled\": true},\n"
                + "    {\"code\": \"SAR\", \"enabled\": true},\n"
                + "    {\"code\": \"SEK\", \"enabled\": true}\n"
                + "  ],\n"
                + "  \"interestRates\": []\n"
                + "}";
    }

    private String readConfigJson() throws IOException {
        synchronized (FILE_LOCK) {
            if (Files.exists(configFilePath)) {
                return new String(Files.readAllBytes(configFilePath), StandardCharsets.UTF_8);
            }
            return getDefaultConfigJson();
        }
    }

    @Override
    protected void doOptions(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        addCommonHeaders(resp);
        resp.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        addCommonHeaders(resp);
        String servletPath = req.getServletPath();

        if ("/api/config".equals(servletPath)) {
            writeJson(resp, HttpServletResponse.SC_OK, readConfigJson());
            return;
        }

        if ("/api/tygia".equals(servletPath)) {
            handleReverseProxy(req, resp, "tygiaApiUrl", DEFAULT_TYGIA_API);
            return;
        }

        if ("/api/laisuat".equals(servletPath)) {
            handleReverseProxy(req, resp, "laisuatApiUrl", DEFAULT_LAISUAT_API);
            return;
        }

        writeJson(resp, HttpServletResponse.SC_NOT_FOUND, "{\"error\":\"Not Found\"}");
    }

    private void handleReverseProxy(HttpServletRequest req, HttpServletResponse resp, String configKey, String defaultUrl)
            throws IOException {
        String targetBaseUrl = null;

        // Allow authenticated admin in config.htm to test an unsaved URL via X-Proxy-Url
        String overrideUrl = req.getHeader("X-Proxy-Url");
        if (overrideUrl != null && !overrideUrl.trim().isEmpty() && isValidToken(req.getHeader("X-Auth-Token"))) {
            String candidate = overrideUrl.trim();
            if (candidate.startsWith("http://") || candidate.startsWith("https://")) {
                targetBaseUrl = candidate;
            }
        }

        if (targetBaseUrl == null) {
            String cfgJson = readConfigJson();
            targetBaseUrl = extractJsonString(cfgJson, configKey);
        }
        if (targetBaseUrl == null || targetBaseUrl.trim().isEmpty()) {
            targetBaseUrl = defaultUrl;
        }

        String cacheBuster = req.getParameter("t");
        if (cacheBuster == null || cacheBuster.trim().isEmpty()) {
            cacheBuster = Long.toString(System.currentTimeMillis());
        }
        String sep = targetBaseUrl.indexOf('?') == -1 ? "?" : "&";
        String fullTargetUrl = targetBaseUrl + sep + "t=" + URLEncoder.encode(cacheBuster, "UTF-8");

        HttpURLConnection conn = null;
        try {
            URL url = new URL(fullTargetUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(PROXY_CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(PROXY_READ_TIMEOUT_MS);
            conn.setUseCaches(false);
            conn.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36");
            conn.setRequestProperty("Accept", "application/json, text/plain, */*");
            conn.setRequestProperty("Cache-Control", "no-cache");

            int status = conn.getResponseCode();
            InputStream stream = (status >= 200 && status < 400) ? conn.getInputStream() : conn.getErrorStream();
            byte[] responseBytes = readAllBytes(stream);

            String contentType = conn.getContentType();
            if (contentType == null || contentType.trim().isEmpty()) {
                contentType = "application/json; charset=UTF-8";
            }

            resp.setStatus(status);
            resp.setContentType(contentType);
            resp.setContentLength(responseBytes.length);
            try (OutputStream os = resp.getOutputStream()) {
                os.write(responseBytes);
            }
        } catch (Exception ex) {
            String msg = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            writeJson(resp, HttpServletResponse.SC_BAD_GATEWAY,
                    "{\"error\":\"Upstream API unavailable\",\"detail\":\"" + escapeJson(msg) + "\"}");
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        addCommonHeaders(resp);
        String servletPath = req.getServletPath();
        String body = readBody(req);

        if ("/api/auth".equals(servletPath)) {
            String password = extractJsonString(body, "password");
            if (password == null || !verifyPassword(password)) {
                writeJson(resp, HttpServletResponse.SC_UNAUTHORIZED, "{\"ok\":false,\"error\":\"Mật khẩu không đúng\"}");
                return;
            }
            String token = generateToken();
            ACTIVE_TOKENS.put(token, System.currentTimeMillis() + TOKEN_TTL_MS);
            cleanupExpiredTokens();
            writeJson(resp, HttpServletResponse.SC_OK, "{\"ok\":true,\"token\":\"" + token + "\"}");
            return;
        }

        if ("/api/change-password".equals(servletPath)) {
            String token = req.getHeader("X-Auth-Token");
            if (!isValidToken(token)) {
                writeJson(resp, HttpServletResponse.SC_UNAUTHORIZED,
                        "{\"ok\":false,\"error\":\"Phiên đăng nhập hết hạn hoặc chưa xác thực\"}");
                return;
            }
            String currentPassword = extractJsonString(body, "currentPassword");
            String newPassword = extractJsonString(body, "newPassword");
            if (currentPassword == null || !verifyPassword(currentPassword)) {
                writeJson(resp, HttpServletResponse.SC_BAD_REQUEST,
                        "{\"ok\":false,\"error\":\"Mật khẩu hiện tại không đúng\"}");
                return;
            }
            if (newPassword == null || newPassword.trim().length() < 6) {
                writeJson(resp, HttpServletResponse.SC_BAD_REQUEST,
                        "{\"ok\":false,\"error\":\"Mật khẩu mới phải có ít nhất 6 ký tự\"}");
                return;
            }
            synchronized (FILE_LOCK) {
                Files.write(authFilePath, sha256Hex(newPassword.trim()).getBytes(StandardCharsets.UTF_8));
            }
            writeJson(resp, HttpServletResponse.SC_OK, "{\"ok\":true}");
            return;
        }

        if ("/api/config".equals(servletPath)) {
            String token = req.getHeader("X-Auth-Token");
            if (!isValidToken(token)) {
                writeJson(resp, HttpServletResponse.SC_UNAUTHORIZED,
                        "{\"ok\":false,\"error\":\"Phiên đăng nhập hết hạn hoặc chưa xác thực\"}");
                return;
            }

            String trimmed = body == null ? "" : body.trim();
            if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
                writeJson(resp, HttpServletResponse.SC_BAD_REQUEST,
                        "{\"ok\":false,\"error\":\"Dữ liệu JSON không hợp lệ\"}");
                return;
            }

            String newPassword = req.getHeader("X-New-Password");
            synchronized (FILE_LOCK) {
                Path tmp = configFilePath.resolveSibling("rates-board-config.json.tmp");
                Files.write(tmp, trimmed.getBytes(StandardCharsets.UTF_8));
                Files.move(tmp, configFilePath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);

                if (newPassword != null && !newPassword.trim().isEmpty()) {
                    Files.write(authFilePath, sha256Hex(newPassword.trim()).getBytes(StandardCharsets.UTF_8));
                }
            }
            writeJson(resp, HttpServletResponse.SC_OK, "{\"ok\":true}");
            return;
        }

        writeJson(resp, HttpServletResponse.SC_NOT_FOUND, "{\"error\":\"Not Found\"}");
    }

    private boolean verifyPassword(String password) throws IOException {
        String storedHash;
        synchronized (FILE_LOCK) {
            storedHash = new String(Files.readAllBytes(authFilePath), StandardCharsets.UTF_8).trim();
        }
        String candidateHash = sha256Hex(password);
        return MessageDigest.isEqual(
                storedHash.getBytes(StandardCharsets.UTF_8),
                candidateHash.getBytes(StandardCharsets.UTF_8));
    }

    private boolean isValidToken(String token) {
        if (token == null || token.trim().isEmpty()) {
            return false;
        }
        Long expiry = ACTIVE_TOKENS.get(token.trim());
        if (expiry == null) {
            return false;
        }
        if (System.currentTimeMillis() > expiry) {
            ACTIVE_TOKENS.remove(token.trim());
            return false;
        }
        ACTIVE_TOKENS.put(token.trim(), System.currentTimeMillis() + TOKEN_TTL_MS);
        return true;
    }

    private void cleanupExpiredTokens() {
        long now = System.currentTimeMillis();
        ACTIVE_TOKENS.entrySet().removeIf(e -> e.getValue() < now);
    }

    private String generateToken() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private byte[] readAllBytes(InputStream is) throws IOException {
        if (is == null) {
            return new byte[0];
        }
        try (InputStream in = is; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int len;
            while ((len = in.read(buf)) != -1) {
                out.write(buf, 0, len);
            }
            return out.toByteArray();
        }
    }

    private String readBody(HttpServletRequest req) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(req.getInputStream(), StandardCharsets.UTF_8))) {
            char[] buf = new char[2048];
            int len;
            while ((len = reader.read(buf)) != -1) {
                sb.append(buf, 0, len);
                if (sb.length() > 512 * 1024) {
                    throw new IOException("Request payload too large");
                }
            }
        }
        return sb.toString();
    }

    private String extractJsonString(String json, String key) {
        if (json == null) return null;
        Pattern p = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");
        Matcher m = p.matcher(json);
        if (!m.find()) return null;
        return m.group(1)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\t", "\t");
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "")
                .replace("\n", " ");
    }

    private void addCommonHeaders(HttpServletResponse resp) {
        resp.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        resp.setHeader("Pragma", "no-cache");
        resp.setHeader("Access-Control-Allow-Origin", "*");
        resp.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        resp.setHeader("Access-Control-Allow-Headers", "Content-Type, X-Auth-Token, X-New-Password, X-Proxy-Url");
    }

    private void writeJson(HttpServletResponse resp, int status, String json) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json; charset=UTF-8");
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        resp.setContentLength(bytes.length);
        try (OutputStream os = resp.getOutputStream()) {
            os.write(bytes);
        }
    }
}
