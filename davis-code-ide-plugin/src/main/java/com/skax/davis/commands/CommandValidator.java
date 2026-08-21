package com.skax.davis.commands;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class CommandValidator {
    private static final Logger logger = createLogger();
    private static final String VALIDATION_FAILURE_MESSAGE =
        "명령을 검증할 수 없어 실행하지 않았습니다. Runtime 연결을 확인해주세요.";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private final Set<String> pending = java.util.Collections.synchronizedSet(new HashSet<>());

    public CommandValidationDecision validate(
            String runtimeHttpUrl,
            String sessionId,
            String command,
            String executionMode,
            String projectName) {
        if (isBlank(command) || isBlank(runtimeHttpUrl)) {
            logger.warn(
                "[CommandValidator] Validation skipped: commandBlank={}, runtimeHttpUrlBlank={}, mode={}, project={}",
                isBlank(command),
                isBlank(runtimeHttpUrl),
                executionMode,
                projectName
            );
            return denyFallback();
        }

        // sessionId가 아직 수신되지 않은 경우(연결 직후), 폴백 ID로 요청해 Runtime의 DefaultPolicyProvider가 처리하도록 함
        String effectiveSessionId = isBlank(sessionId) ? "eclipse-no-session" : sessionId;
        if (isBlank(sessionId)) {
            logger.warn(
                "[CommandValidator] sessionId not yet received; using fallback id for validate call, mode={}, project={}",
                executionMode, projectName
            );
        }

        String key = effectiveSessionId + "|" + executionMode + "|" + (projectName != null ? projectName : "") + "|" + command;
        if (!pending.add(key)) {
            return null;
        }

        try {
            URL url = new URL(stripTrailingSlash(runtimeHttpUrl) + "/api/runtime/command/validate");
            String body = buildBody(effectiveSessionId, command, executionMode, projectName);
            byte[] bodyBytes = body.getBytes(StandardCharsets.UTF_8);
            logger.debug(
                "[CommandValidator] Validation request: url={}, session={}..., mode={}, project={}, commandLength={}",
                url,
                abbreviate(effectiveSessionId, 8),
                executionMode,
                projectName,
                command.length()
            );

            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(1000); // total budget ~3 s (connect 1s + read 2s), matching VSCode AbortController(3000)
            connection.setReadTimeout(2000);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("Accept", "application/json");
            connection.setDoOutput(true);
            try (OutputStream os = connection.getOutputStream()) {
                os.write(bodyBytes);
            }

            int status = connection.getResponseCode();
            String responseBody = readBody(connection, status);
            if (status < 200 || status >= 300) {
                logger.warn("[CommandValidator] Validation request failed with HTTP {}: {}", status, responseBody);
                return denyFallback();
            }

            JsonNode node = OBJECT_MAPPER.readTree(responseBody);
            String decision = text(node, "decision");
            String message = text(node, "message");
            if (!"allow".equals(decision) && !"ask".equals(decision) && !"deny".equals(decision)) {
                logger.warn("[CommandValidator] Runtime returned a malformed validation response");
                return denyFallback();
            }
            return new CommandValidationDecision(decision, message);
        } catch (Exception e) {
            logger.warn("[CommandValidator] Validation request failed: {}", e.getMessage());
            return denyFallback();
        } finally {
            pending.remove(key);
        }
    }

    private String buildBody(String sessionId, String command, String executionMode, String projectName) throws Exception {
        ObjectNode node = OBJECT_MAPPER.createObjectNode();
        node.put("session_id", sessionId);
        node.put("command", command);
        node.put("execution_mode", executionMode);
        if (!isBlank(projectName)) {
            node.put("project", projectName);
        }
        return OBJECT_MAPPER.writeValueAsString(node);
    }

    private static String readBody(HttpURLConnection connection, int status) {
        try {
            java.io.InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            if (stream == null) return "";
            try (java.io.InputStream in = stream;
                 java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
                byte[] buffer = new byte[1024];
                int read;
                while ((read = in.read(buffer)) >= 0) {
                    out.write(buffer, 0, read);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            return "";
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node != null ? node.get(field) : null;
        return value != null && !value.isNull() ? value.asText() : null;
    }

    private static String stripTrailingSlash(String value) {
        return value.replaceAll("/+$", "");
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String abbreviate(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static CommandValidationDecision denyFallback() {
        return new CommandValidationDecision("deny", VALIDATION_FAILURE_MESSAGE);
    }

    private static Logger createLogger() {
        try {
            return LoggerFactory.getLogger(CommandValidator.class);
        } catch (RuntimeException | LinkageError e) {
            return NoOpLogger.INSTANCE;
        }
    }

    private enum NoOpLogger implements Logger {
        INSTANCE;

        @Override public void debug(String message) {}
        @Override public void debug(String format, Object arg) {}
        @Override public void debug(String format, Object arg1, Object arg2) {}
        @Override public void debug(String format, Object... arguments) {}
        @Override public void debug(String message, Throwable t) {}
        @Override public void info(String message) {}
        @Override public void info(String format, Object arg) {}
        @Override public void info(String format, Object arg1, Object arg2) {}
        @Override public void info(String format, Object... arguments) {}
        @Override public void info(String message, Throwable t) {}
        @Override public void warn(String message) {}
        @Override public void warn(String format, Object arg) {}
        @Override public void warn(String format, Object arg1, Object arg2) {}
        @Override public void warn(String format, Object... arguments) {}
        @Override public void warn(String message, Throwable t) {}
        @Override public void error(String message) {}
        @Override public void error(String format, Object arg) {}
        @Override public void error(String format, Object arg1, Object arg2) {}
        @Override public void error(String format, Object... arguments) {}
        @Override public void error(String message, Throwable t) {}
        @Override public boolean isDebugEnabled() { return false; }
        @Override public boolean isInfoEnabled() { return false; }
        @Override public boolean isWarnEnabled() { return false; }
        @Override public boolean isErrorEnabled() { return false; }
    }
}
