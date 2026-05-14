package com.skax.davis.ui.feedback;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.stream.Collectors;

import org.eclipse.core.runtime.Platform;
import org.osgi.framework.FrameworkUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;

public class FeedbackService {

    private static final Logger logger = LoggerFactory.getLogger(FeedbackService.class);
    private static final ObjectMapper mapper = new ObjectMapper();

    public static class EnvInfo {
        public final String hostname;
        public final String os;
        public final String ideVersion;
        public final String pluginVersion;
        public final String runtimeVersion;

        public EnvInfo(String hostname, String os, String ideVersion, String pluginVersion, String runtimeVersion) {
            this.hostname = hostname;
            this.os = os;
            this.ideVersion = ideVersion;
            this.pluginVersion = pluginVersion;
            this.runtimeVersion = runtimeVersion;
        }
    }

    public static class FeedbackResult {
        public final boolean ok;
        public final String error;

        public FeedbackResult(boolean ok, String error) {
            this.ok = ok;
            this.error = error;
        }
    }

    public static EnvInfo collectEnvInfo() {
        String hostname = "unknown";
        try {
            hostname = InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            logger.warn("hostname 조회 실패");
        }

        String osName = System.getProperty("os.name", "");
        String osVersion = System.getProperty("os.version", "");
        String osArch = System.getProperty("os.arch", "");
        String osInfo = osName + " " + osVersion + " (" + osArch + ")";

        String eclipseVersion = "unknown";
        try {
            var bundle = Platform.getBundle("org.eclipse.platform");
            if (bundle != null) {
                eclipseVersion = bundle.getVersion().toString();
            }
        } catch (Exception e) {
            logger.warn("Eclipse 버전 조회 실패");
        }
        String ideVersion = "Eclipse " + eclipseVersion;

        String pluginVersion = "unknown";
        try {
            var bundle = FrameworkUtil.getBundle(FeedbackService.class);
            if (bundle != null) {
                pluginVersion = bundle.getVersion().toString();
            }
        } catch (Exception e) {
            logger.warn("플러그인 버전 조회 실패");
        }

        String runtimeVersion = null;
        try {
            runtimeVersion = RuntimeManager.getInstance().getInstalledVersion();
        } catch (Exception e) {
            logger.warn("런타임 버전 조회 실패");
        }

        return new EnvInfo(hostname, osInfo, ideVersion, pluginVersion, runtimeVersion);
    }

    private static String normalizeAdminUrl(String adminUrl) {
        String normalized = adminUrl.replaceAll("/+$", "");
        if (!normalized.endsWith("/api")) {
            normalized = normalized + "/api";
        }
        return normalized;
    }

    private static String collectRuntimeLog() {
        try {
            Path instanceDir = RuntimeManager.getInstance().getInstanceDir();
            if (instanceDir == null) return null;
            Path logPath = instanceDir.resolve("logs").resolve("davis-runtime.log");
            if (!Files.exists(logPath)) return null;
            String today = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));
            String content = Files.readString(logPath, StandardCharsets.UTF_8);
            String filtered = content.lines()
                .filter(line -> line.contains(today))
                .collect(Collectors.joining("\n"));
            return filtered.isEmpty() ? null : filtered;
        } catch (Exception e) {
            logger.warn("runtime_log 수집 실패");
            return null;
        }
    }

    public static FeedbackResult submit(String feedbackJson) {
        String adminUrl = DavisPreferenceUtil.getAdminBackendUrl();
        if (adminUrl == null || adminUrl.isBlank()) {
            String msg = "Admin Backend URL이 설정되지 않았습니다.";
            return new FeedbackResult(false, msg);
        }

        try {
            ObjectNode data = (ObjectNode) mapper.readTree(feedbackJson);
            EnvInfo env = collectEnvInfo();
            String runtimeLog = collectRuntimeLog();

            data.put("os_info", env.os);
            data.put("plugin_version", env.pluginVersion);
            data.put("runtime_version", env.runtimeVersion != null ? env.runtimeVersion : "");
            data.put("hostname", env.hostname);
            data.put("ide_version", env.ideVersion);
            if (runtimeLog != null) data.put("runtime_log", runtimeLog);

            String jsonBody = mapper.writeValueAsString(data);
            String baseUrl = normalizeAdminUrl(adminUrl);
            URL url = new URL(baseUrl + "/feedback/");

            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("Content-Type", "application/json");

            String licenseKey = DavisPreferenceUtil.getLicenseKey();
            if (licenseKey != null && !licenseKey.isBlank()) {
                conn.setRequestProperty("X-License-Key", licenseKey);
            }

            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
            }

            int status = conn.getResponseCode();
            conn.disconnect();

            if (status >= 200 && status < 300) {
                logger.info("피드백 전송 성공: HTTP {}", status);
                return new FeedbackResult(true, null);
            } else {
                String msg = "HTTP " + status;
                logger.warn("피드백 전송 실패: {}", msg);
                return new FeedbackResult(false, msg);
            }

        } catch (IOException e) {
            logger.error("피드백 전송 중 네트워크 오류", e);
            return new FeedbackResult(false, e.getMessage());
        } catch (Exception e) {
            logger.error("피드백 전송 중 오류", e);
            return new FeedbackResult(false, e.getMessage());
        }
    }
}
