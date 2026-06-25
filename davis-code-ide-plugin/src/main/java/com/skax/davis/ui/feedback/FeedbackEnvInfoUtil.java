package com.skax.davis.ui.feedback;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * VSCode Node os.format과 동일: {@code `${os.type()} ${os.release()} (${os.arch()})`} (DC-1009)
 */
public final class FeedbackEnvInfoUtil {

    private static final Pattern WINDOWS_VER_PATTERN =
        Pattern.compile("Version\\s+(\\d+\\.\\d+\\.\\d+)", Pattern.CASE_INSENSITIVE);

    private FeedbackEnvInfoUtil() {
    }

    public static String buildOsInfo() {
        return normalizeOsType() + " " + resolveOsRelease() + " (" + normalizeArch() + ")";
    }

    static String normalizeOsType() {
        String name = System.getProperty("os.name", "").toLowerCase();
        if (name.contains("windows")) {
            return "Windows_NT";
        }
        if (name.contains("mac") || name.contains("darwin")) {
            return "Darwin";
        }
        if (name.contains("linux")) {
            return "Linux";
        }
        if (name.contains("freebsd")) {
            return "FreeBSD";
        }
        if (name.contains("openbsd")) {
            return "OpenBSD";
        }
        if (name.contains("sunos") || name.contains("solaris")) {
            return "SunOS";
        }
        return System.getProperty("os.name", "unknown");
    }

    static String resolveOsRelease() {
        if (isWindows()) {
            String fromVer = readWindowsReleaseFromVer();
            if (fromVer != null && !fromVer.isEmpty()) {
                return fromVer;
            }
        }
        return System.getProperty("os.version", "");
    }

    static String parseWindowsVerOutput(String output) {
        if (output == null || output.isEmpty()) {
            return null;
        }
        Matcher matcher = WINDOWS_VER_PATTERN.matcher(output);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }

    static String normalizeArch() {
        String arch = System.getProperty("os.arch", "").toLowerCase();
        switch (arch) {
            case "amd64":
            case "x86_64":
                return "x64";
            case "aarch64":
                return "arm64";
            case "x86":
            case "i386":
            case "i686":
                return "ia32";
            case "arm":
                return "arm";
            default:
                return System.getProperty("os.arch", "unknown");
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("windows");
    }

    private static String readWindowsReleaseFromVer() {
        Process process = null;
        try {
            process = new ProcessBuilder("cmd", "/c", "ver")
                .redirectErrorStream(true)
                .start();
            try (InputStream in = process.getInputStream()) {
                String output = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                int exit = process.waitFor();
                if (exit == 0) {
                    return parseWindowsVerOutput(output);
                }
            }
        } catch (Exception ignored) {
            // fallback to os.version
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
        return null;
    }
}
