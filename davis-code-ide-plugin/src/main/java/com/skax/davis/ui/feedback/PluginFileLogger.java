package com.skax.davis.ui.feedback;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import org.eclipse.core.runtime.Platform;
import org.osgi.framework.FrameworkUtil;

/**
 * VSCode PluginLogger.ts에 대응하는 Eclipse 파일 로거.
 * plugin-YYYY-MM-DD.log 형식으로 플러그인 상태 로그를 기록하고
 * FeedbackService가 오늘 날짜 로그를 읽어 plugin_log 필드로 전송한다.
 */
public class PluginFileLogger {

    private static final PluginFileLogger INSTANCE = new PluginFileLogger();
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'");

    private Path logDir;
    private boolean initialized = false;

    private PluginFileLogger() {
        try {
            var bundle = FrameworkUtil.getBundle(PluginFileLogger.class);
            if (bundle != null) {
                Path stateDir = Platform.getStateLocation(bundle).toFile().toPath();
                logDir = stateDir.resolve("logs");
                Files.createDirectories(logDir);
                initialized = true;
            }
        } catch (Exception e) {
            // 로그 디렉토리 생성 실패 시 파일 로깅 비활성화
        }
    }

    public static PluginFileLogger getInstance() {
        return INSTANCE;
    }

    private Path getLogFilePath() {
        String date = LocalDate.now().format(DATE_FMT);
        return logDir.resolve("plugin-" + date + ".log");
    }

    private void write(String level, String message) {
        if (!initialized) return;
        try {
            String ts = LocalDateTime.now().format(TS_FMT);
            String line = ts + " [" + level + "] " + message + System.lineSeparator();
            Files.writeString(getLogFilePath(), line,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND);
        } catch (IOException e) {
            // 파일 쓰기 실패는 무시
        }
    }

    public void info(String message) {
        write("INFO", message);
    }

    public void warn(String message) {
        write("WARN", message);
    }

    public void error(String message) {
        write("ERROR", message);
    }

    public String readTodayLog() {
        if (!initialized) return null;
        try {
            Path logPath = getLogFilePath();
            if (!Files.exists(logPath)) return null;
            return Files.readString(logPath, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }
}
