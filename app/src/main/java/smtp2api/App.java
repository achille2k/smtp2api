package smtp2api;

import org.subethamail.smtp.helper.SimpleMessageListener;
import org.subethamail.smtp.helper.SimpleMessageListenerAdapter;
import org.subethamail.smtp.server.SMTPServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.mail.BodyPart;
import javax.mail.Multipart;
import javax.mail.Part;
import javax.mail.Session;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeMultipart;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Properties;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

public class App {
    private static final Logger logger = LoggerFactory.getLogger(App.class);
    private static Properties config;

    public static void main(String[] args) {
        try {
            // Create logs directory if it doesn't exist
            Files.createDirectories(Paths.get("logs"));
            
            // Log startup information
            String logPath = Paths.get("logs").toAbsolutePath().toString();
            System.out.println("Log directory: " + logPath);
            System.out.println("Log file: " + Paths.get("logs/smtp2api.send.log").toAbsolutePath().toString());
            
            // Load configuration
            config = loadConfig();
            
            int smtpPort = Integer.parseInt(config.getProperty("smtp.port", "1025"));
            String appName = config.getProperty("app.name", "SMTP to API");
            String appVersion = config.getProperty("app.version", "1.0.0");
            
            logger.info("========================================");
            logger.info("Starting {} v{}", appName, appVersion);
            logger.info("========================================");
            logger.info("Log directory: {}", Paths.get("logs").toAbsolutePath().toString());
            logger.info("Log file: {}", Paths.get("logs/smtp2api.log").toAbsolutePath().toString());
            
            // Create a Listener to handle incoming emails
            SimpleMessageListener myListener = new SimpleMessageListener() {
                @Override
                public boolean accept(String from, String recipient) {
                    logger.debug("Email received from: {} to: {}", from, recipient);
                    return true; // Accept all senders and recipients
                }

                @Override
                public void deliver(String from, String recipient, InputStream data) {
                    try {
                        // 1. Parse Email content
                        Session session = Session.getDefaultInstance(new Properties());
                        MimeMessage message = new MimeMessage(session, data);

                        String subject = message.getSubject();
                        String body = extractText(message);

                        logger.info("Email received from: {}", from);
                        logger.info("Recipient: {}", recipient);
                        logger.info("Subject: {}", subject);
                        logger.info("Email body length: {}", body != null ? body.length() : 0);

                        // 2. Prepare JSON data
                        Map<String, String> mailMap = new HashMap<String, String>();
                        mailMap.put("from", from);
                        mailMap.put("to", recipient);
                        mailMap.put("subject", subject);
                        mailMap.put("content", body);

                        String jsonPayload = new ObjectMapper().writeValueAsString(mailMap);
                        logger.debug("Payload: {}", jsonPayload);
                        // 3. Call REST API using HttpURLConnection (Java 8 compatible)
                        ResponseData response = callRestApi(jsonPayload);
                        if (response != null && !"00".equals(response.responseCode)) {
                            logger.warn("API call failed: code={} errorCode={} message={}", response.responseCode, response.errorCode, response.errorMessage);
                        }

                    } catch (Exception e) {
                        logger.error("Error processing email", e);
                    }
                }
            };

            // Start SMTP Server
            boolean smtpEnable = Boolean.parseBoolean(config.getProperty("smtp.enable", "true"));
            if (smtpEnable) {
                SMTPServer smtpServer = new SMTPServer(new SimpleMessageListenerAdapter(myListener));
                smtpServer.setPort(smtpPort);
                smtpServer.start();
                
                logger.info("SMTP Server is running on port {}...", smtpPort);
                logger.info("Listening for incoming emails...");
            } else {
                logger.info("SMTP Server is disabled in configuration.");
            }

            // Start HTTP Server
            boolean httpEnable = Boolean.parseBoolean(config.getProperty("http.enable", "true"));
            if (httpEnable) {
                try {
                    int httpPort = Integer.parseInt(config.getProperty("http.port", "8080"));
                    HttpServer httpServer = HttpServer.create(new InetSocketAddress(httpPort), 0);
                    httpServer.createContext("/", exchange -> {
                        if ("POST".equals(exchange.getRequestMethod())) {
                            handlePostRequest(exchange);
                        } else {
                            exchange.sendResponseHeaders(405, -1);
                            exchange.close();
                        }
                    });
                    httpServer.setExecutor(null);
                    httpServer.start();
                    logger.info("HTTP Server is running on port {}...", httpPort);
                } catch (Exception e) {
                    logger.error("Failed to start HTTP Server", e);
                }
            } else {
                logger.info("HTTP Server is disabled in configuration.");
            }
        } catch (Exception e) {
            logger.error("Failed to start SMTP Server", e);
            System.exit(1);
        }
    }

    /**
     * Load configuration from application.properties file
     */
    private static Properties loadConfig() {
        Properties properties = new Properties();
        try {
            // First, try to load from file in current directory
            String configPath = "application.properties";
            if (Files.exists(Paths.get(configPath))) {
                properties.load(Files.newInputStream(Paths.get(configPath)));
                logger.info("Configuration loaded from file: {}", new File(configPath).getAbsolutePath());
            } else {
                // If not found, try to load from classpath (inside JAR)
                try (InputStream is = App.class.getClassLoader().getResourceAsStream("application.properties")) {
                    if (is != null) {
                        properties.load(is);
                        logger.info("Configuration loaded from classpath (JAR)");
                    } else {
                        logger.warn("Configuration file not found in classpath");
                        logger.warn("Using default values");
                    }
                }
            }
        } catch (IOException e) {
            logger.warn("Failed to load configuration file", e);
        }
        return properties;
    }

    private static String extractText(Part part) throws Exception {
        if (part == null) {
            return "";
        }
        if (part.isMimeType("text/plain")) {
            return readStream(part.getInputStream());
        } else if (part.isMimeType("text/html")) {
            return readStream(part.getInputStream());
        } else if (part.isMimeType("multipart/*")) {
            Object content = part.getContent();
            if (content instanceof Multipart) {
                Multipart mp = (Multipart) content;
                StringBuilder plainText = new StringBuilder();
                StringBuilder htmlText = new StringBuilder();
                for (int i = 0; i < mp.getCount(); i++) {
                    BodyPart bp = mp.getBodyPart(i);
                    if (bp.isMimeType("text/plain")) {
                        plainText.append(readStream(bp.getInputStream())).append('\n');
                    } else if (bp.isMimeType("text/html")) {
                        htmlText.append(readStream(bp.getInputStream())).append('\n');
                    } else if (bp.isMimeType("multipart/*")) {
                        String nested = extractText(bp);
                        if (nested != null && !nested.isEmpty()) {
                            plainText.append(nested).append('\n');
                        }
                    }
                }
                if (plainText.length() > 0) {
                    return plainText.toString().trim();
                }
                return htmlText.toString().trim();
            }
        }
        
        // Fallback
        Object content = part.getContent();
        if (content instanceof String) {
            return (String) content;
        }
        if (content instanceof InputStream) {
            return readStream((InputStream) content);
        }
        return content != null ? content.toString() : "";
    }

    private static class ResponseData {
        public String responseCode;
        public String errorCode;
        public String errorMessage;
        public Map<String, Object> data;
    }

    private static class ApiError {
        public String ErrorCode;
        public String Message;
    }

    private static ResponseData callRestApi(String json) {
        ResponseData responseData = new ResponseData();
        String apiEndpoint = config.getProperty("api.send.endpoint", "https://your-api-endpoint.com/webhook");
        int timeout = Integer.parseInt(config.getProperty("api.send.timeout.seconds", "30")) * 1000;
        boolean retryEnabled = Boolean.parseBoolean(config.getProperty("api.send.retry.enabled", "false"));
        int retryAttempts = 1;
        try {
            retryAttempts = Integer.parseInt(config.getProperty("api.send.retry.attempts", "3"));
        } catch (NumberFormatException ex) {
            logger.warn("Invalid api.send.retry.attempts value, using default=3");
            retryAttempts = 3;
        }
        if (retryAttempts < 1) {
            retryAttempts = 1;
        }

        int attempt = 1;
        while (attempt <= retryAttempts) {
            HttpURLConnection connection = null;
            try {
                logger.info("Calling REST API endpoint: {} (attempt {}/{})", apiEndpoint, attempt, retryAttempts);
                URL url = new URL(apiEndpoint);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setRequestProperty("Accept", "application/json; charset=utf-8");

                String basicAuth = config.getProperty("api.send.auth", "");
                if (!basicAuth.isEmpty()) {
                    String encoded = java.util.Base64.getEncoder().encodeToString(basicAuth.getBytes(StandardCharsets.US_ASCII));
                    connection.setRequestProperty("Authorization", "Basic " + encoded);
                }

                // String sessionId = config.getProperty("api.send.session.id", "");
                // if (!sessionId.isEmpty()) {
                //     connection.setRequestProperty("X-Session-Id", sessionId);
                // }

                connection.setConnectTimeout(timeout);
                connection.setReadTimeout(timeout);
                connection.setDoOutput(true);

                try (OutputStream os = connection.getOutputStream()) {
                    os.write(json.getBytes(StandardCharsets.UTF_8));
                }

                int status = connection.getResponseCode();
                String responseText = readStream(status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream());

                Map<String, Object> responseMap = null;
                try {
                    responseMap = new ObjectMapper().readValue(responseText, Map.class);
                } catch (Exception ex) {
                    logger.warn("Unable to parse API response JSON", ex);
                }

                String errorCode = extractString(responseMap, "ErrorCode", "errorCode");
                String errorMessage = extractString(responseMap, "ErrorMessage", "Message", "message");
                responseData.data = responseMap;

                if (status >= 200 && status < 300) {
                    if ("000".equals(errorCode)) {
                        responseData.responseCode = "00";
                        responseData.errorCode = errorCode;
                        return responseData;
                    }
                    responseData.responseCode = "99";
                    responseData.errorCode = errorCode != null ? errorCode : "99";
                    responseData.errorMessage = errorMessage != null ? errorMessage : "Business error";
                    return responseData;
                }

                responseData.responseCode = Integer.toString(status);
                responseData.errorCode = errorCode != null ? errorCode : responseData.responseCode;
                responseData.errorMessage = errorMessage != null ? errorMessage : ("HTTP " + status);
                if (!retryEnabled) {
                    return responseData;
                }
            } catch (IOException ex) {
                logger.error("Error calling REST API on attempt {}/{}", attempt, retryAttempts, ex);
                responseData.responseCode = "99";
                responseData.errorCode = "NO_RESPONSE";
                responseData.errorMessage = "CAN NOT CALL API: " + ex.getMessage();
                if (!retryEnabled) {
                    return responseData;
                }
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }

            if (attempt < retryAttempts) {
                try {
                    int sleepMs = 1000 * attempt;
                    logger.info("Retrying API call in {} ms", sleepMs);
                    Thread.sleep(sleepMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    logger.warn("Retry sleep interrupted", ie);
                    break;
                }
            }
            attempt++;
        }

        if (responseData.responseCode == null) {
            responseData.responseCode = "99";
            responseData.errorCode = "NO_RESPONSE";
            responseData.errorMessage = "CAN NOT CALL API: No response received from API.";
        }
        return responseData;
    }

    private static String readStream(InputStream inputStream) throws IOException {
        if (inputStream == null) {
            return "";
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            StringBuilder builder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line).append('\n');
            }
            String result = builder.toString();
            return result.isEmpty() ? result : result.substring(0, result.length() - 1);
        }
    }

    private static String extractString(Map<String, Object> data, String... keys) {
        if (data == null) {
            return null;
        }
        for (String key : keys) {
            Object value = data.get(key);
            if (value instanceof String) {
                return (String) value;
            }
            if (value != null) {
                return value.toString();
            }
        }
        return null;
    }

    private static void handlePostRequest(HttpExchange exchange) {
        try {
            InputStream is = exchange.getRequestBody();
            String requestBody = readStream(is);
            logger.debug("HTTP POST received: {}", requestBody);

            ObjectMapper mapper = new ObjectMapper();
            Map<String, Object> jsonMap = mapper.readValue(requestBody, Map.class);

            String endpoint = (String) jsonMap.remove("endpoint");
            if (endpoint == null || endpoint.trim().isEmpty()) {
                String error = "{\"error\": \"Missing endpoint field\"}";
                byte[] responseBytes = error.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
                exchange.sendResponseHeaders(400, responseBytes.length);
                exchange.getResponseBody().write(responseBytes);
                exchange.getResponseBody().close();
                return;
            }

            String methodEndpoint = (String) jsonMap.remove("methodEndpoint");
            if (methodEndpoint == null || methodEndpoint.trim().isEmpty()) {
                methodEndpoint = "POST";
            }

            Object rawNumFields = jsonMap.remove("formattedNumberFields");
            Object rawPctFields = jsonMap.remove("formattedPercentFields");
            Object rawRemoveFields = jsonMap.remove("removeFields");

            String payloadToForward = mapper.writeValueAsString(jsonMap);

            // Call endpoint
            String responseFromEndpoint = callEndpoint(endpoint, methodEndpoint, payloadToForward);

            // Parse response
            Map<String, Object> responseMap = null;
            try {
                responseMap = mapper.readValue(responseFromEndpoint, Map.class);
            } catch (Exception e) {
                // Not a JSON object, return as is
                byte[] rawResponse = responseFromEndpoint.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "text/plain; charset=utf-8");
                exchange.sendResponseHeaders(200, rawResponse.length);
                exchange.getResponseBody().write(rawResponse);
                exchange.getResponseBody().close();
                return;
            }

            // Extract overriding properties
            String numFields = "";
            if (rawNumFields instanceof List) {
                numFields = String.join(",", (List<String>) rawNumFields);
            } else if (rawNumFields instanceof String) {
                numFields = (String) rawNumFields;
            }

            String pctFields = "";
            if (rawPctFields instanceof List) {
                pctFields = String.join(",", (List<String>) rawPctFields);
            } else if (rawPctFields instanceof String) {
                pctFields = (String) rawPctFields;
            }

            List<String> removeFieldsList = null;
            if (rawRemoveFields instanceof List) {
                removeFieldsList = (List<String>) rawRemoveFields;
            } else if (rawRemoveFields instanceof String) {
                removeFieldsList = java.util.Arrays.asList(((String) rawRemoveFields).split(","));
            }

            // Format fields
            formatFields(responseMap, numFields, pctFields);

            // Remove fields
            if (removeFieldsList != null && !removeFieldsList.isEmpty()) {
                removeFieldsFromMap(responseMap, removeFieldsList);
            }

            String finalResponse = mapper.writeValueAsString(responseMap);
            byte[] responseBytes = finalResponse.getBytes(StandardCharsets.UTF_8);

            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, responseBytes.length);
            exchange.getResponseBody().write(responseBytes);
            exchange.getResponseBody().close();

        } catch (Exception e) {
            logger.error("Error handling POST request", e);
            try {
                String error = "{\"error\": \"Internal server error\"}";
                byte[] responseBytes = error.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
                exchange.sendResponseHeaders(500, responseBytes.length);
                exchange.getResponseBody().write(responseBytes);
                exchange.getResponseBody().close();
            } catch (IOException ioException) {
                // ignore
            }
        }
    }

    private static String callEndpoint(String endpoint, String method, String jsonPayload) throws IOException {
        URL url = new URL(endpoint);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod(method.toUpperCase());
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        connection.setRequestProperty("Accept", "application/json; charset=utf-8");
        connection.setConnectTimeout(30000);
        connection.setReadTimeout(30000);
        
        if (!"GET".equalsIgnoreCase(method)) {
            connection.setDoOutput(true);
            try (OutputStream os = connection.getOutputStream()) {
                os.write(jsonPayload.getBytes(StandardCharsets.UTF_8));
            }
        }

        int status = connection.getResponseCode();
        return readStream(status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream());
    }

    private static void formatFields(Map<String, Object> map, String numFieldsStr, String pctFieldsStr) {
        String[] numFields = numFieldsStr.split(",");
        String[] pctFields = pctFieldsStr.split(",");

        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.US);
        DecimalFormat numFormat = new DecimalFormat("#,##0.00", symbols);
        DecimalFormat pctFormat = new DecimalFormat("#,##0.##", symbols);

        for (String key : numFields) {
            key = key.trim();
            if (key.isEmpty()) continue;
            processMapFormatting(map, key, "number", numFormat, pctFormat);
        }
        for (String key : pctFields) {
            key = key.trim();
            if (key.isEmpty()) continue;
            processMapFormatting(map, key, "percent", numFormat, pctFormat);
        }
    }

    @SuppressWarnings("unchecked")
    private static void removeFieldsFromMap(Map<String, Object> map, List<String> fieldsToRemove) {
        java.util.Iterator<Map.Entry<String, Object>> iterator = map.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Object> entry = iterator.next();
            String key = entry.getKey();
            Object value = entry.getValue();

            if (fieldsToRemove.contains(key)) {
                iterator.remove();
            } else if (value instanceof Map) {
                removeFieldsFromMap((Map<String, Object>) value, fieldsToRemove);
            } else if (value instanceof List) {
                for (Object item : (List<?>) value) {
                    if (item instanceof Map) {
                        removeFieldsFromMap((Map<String, Object>) item, fieldsToRemove);
                    }
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void processMapFormatting(Map<String, Object> map, String targetKey, String type, DecimalFormat numFormat, DecimalFormat pctFormat) {
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();

            if (key.equals(targetKey)) {
                try {
                    if (value instanceof Number) {
                        double val = ((Number) value).doubleValue();
                        entry.setValue(formatValue(val, type, numFormat, pctFormat));
                    } else if (value instanceof String) {
                        double val = Double.parseDouble((String) value);
                        entry.setValue(formatValue(val, type, numFormat, pctFormat));
                    }
                } catch (Exception e) {
                    // Ignore format errors
                }
            } else if (value instanceof Map) {
                processMapFormatting((Map<String, Object>) value, targetKey, type, numFormat, pctFormat);
            } else if (value instanceof List) {
                for (Object item : (List<?>) value) {
                    if (item instanceof Map) {
                        processMapFormatting((Map<String, Object>) item, targetKey, type, numFormat, pctFormat);
                    }
                }
            }
        }
    }

    private static String formatValue(double val, String type, DecimalFormat numFormat, DecimalFormat pctFormat) {
        if ("number".equals(type)) {
            return numFormat.format(val);
        } else if ("percent".equals(type)) {
            return pctFormat.format(val * 100) + "%";
        }
        return String.valueOf(val);
    }
}
