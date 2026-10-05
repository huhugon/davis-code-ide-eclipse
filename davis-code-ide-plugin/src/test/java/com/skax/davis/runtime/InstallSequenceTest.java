package com.skax.davis.runtime;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 설치 직전 순서 — 다른 IDE 런타임 동의는 자기 런타임을 끄기 전에 묻고, 거절하면 아무것도 멈추지 않는다.
 */
class InstallSequenceTest {

    private final List<String> calls = new ArrayList<>();
    private final ForeignRuntimeInstance vscode = new ForeignRuntimeInstance(8001, 11L, "vscode", "/x/davis-runtime");
    private final ForeignRuntimeInstance intellij = new ForeignRuntimeInstance(8002, 12L, "intellij", "/x/davis-runtime");

    private void run(List<ForeignRuntimeInstance> foreign, boolean consent, boolean shutdownOk) throws Exception {
        InstallSequence.run(foreign,
                instances -> {
                    calls.add("confirm:" + instances.size());
                    return consent;
                },
                () -> calls.add("discardDownload"),
                () -> calls.add("stopSelf"),
                instance -> {
                    calls.add("shutdown:" + instance.getPort());
                    return shutdownOk;
                },
                () -> calls.add("install"));
    }

    @Test
    @DisplayName("동의 → 자기 런타임 정지 → 다른 IDE 런타임 종료 → 설치 순서다")
    void consentComesBeforeStoppingAnything() throws Exception {
        run(List.of(vscode, intellij), true, true);

        assertEquals(List.of("confirm:2", "stopSelf", "shutdown:8001", "shutdown:8002", "install"), calls);
    }

    @Test
    @DisplayName("거절하면 내려받은 파일만 지우고 정지·설치를 하지 않는다")
    void declineStopsNothing() {
        assertThrows(ForeignRuntimeShutdownDeclined.class, () -> run(List.of(vscode), false, true));

        assertEquals(List.of("confirm:1", "discardDownload"), calls);
    }

    @Test
    @DisplayName("잡고 있는 다른 IDE 런타임이 없으면 묻지 않고 설치한다")
    void noForeignSkipsConsent() throws Exception {
        run(List.of(), false, true);

        assertEquals(List.of("stopSelf", "install"), calls);
    }

    @Test
    @DisplayName("다른 IDE 런타임을 끄지 못하면 설치하지 않는다")
    void failedShutdownBlocksInstall() {
        assertThrows(IOException.class, () -> run(List.of(vscode), true, false));

        assertEquals(List.of("confirm:1", "stopSelf", "shutdown:8001"), calls);
    }

    /**
     * 설치할 버전이 이미 완전한 설치본이고 CLI 가 그 설치본으로 런타임을 띄워 두었다. 그 디렉터리를 지우거나 덮어쓰지
     * 않으므로 내려받지 않고, 그 런타임의 종료도 묻지 않는다. 자기 런타임만 멈추고 그 설치본을 쓰게 한다.
     */
    @Test
    @DisplayName("이미 설치된 같은 버전이면 내려받지 않고 그 설치본을 쓰는 다른 클라이언트 런타임에 종료를 묻지 않는다")
    void installedTargetSkipsDownloadAndForeignShutdown(@TempDir Path home) throws Exception {
        RuntimeLayout layout = new RuntimeLayout(home, false);
        Path dir = Files.createDirectories(layout.versionDir("3.6.0"));
        Path exe = Files.writeString(dir.resolve(layout.executableName()), "running");
        Files.writeString(dir.resolve(RuntimeLayout.VERSION_FILE), "3.6.0");
        FileTime old = FileTime.fromMillis(System.currentTimeMillis() - 3_600_000L);
        Files.setLastModifiedTime(dir.resolve(RuntimeLayout.VERSION_FILE), old);
        ForeignRuntimeInstance cli = new ForeignRuntimeInstance(8001, 11L, "axgentic-app", exe.toString());
        assertTrue(cli.locksInstallDir(dir), "CLI 런타임이 그 설치본으로 돌고 있다");

        InstallSequence.runOrReuse(() -> layout.isCompleteInstall(dir),
                () -> calls.add("download"),
                () -> List.of(cli),
                instances -> {
                    calls.add("confirm:" + instances.size());
                    return true;
                },
                () -> calls.add("discardDownload"),
                () -> calls.add("stopSelf"),
                instance -> {
                    calls.add("shutdown:" + instance.getPort());
                    return true;
                },
                () -> calls.add("install"),
                () -> {
                    calls.add("reuse");
                    RuntimeVersionInstall.reuseExisting(layout, "3.6.0", () -> false);
                });

        assertEquals(List.of("reuse", "stopSelf"), calls);
        assertEquals("running", Files.readString(exe));
        assertNotEquals(old, Files.getLastModifiedTime(dir.resolve(RuntimeLayout.VERSION_FILE)));
    }

    @Test
    @DisplayName("설치본이 없으면 내려받은 뒤 동의 → 자기 런타임 정지 → 다른 런타임 종료 → 설치 순서다")
    void missingTargetDownloadsThenAsks() throws Exception {
        InstallSequence.runOrReuse(() -> false,
                () -> calls.add("download"),
                () -> List.of(vscode),
                instances -> {
                    calls.add("confirm:" + instances.size());
                    return true;
                },
                () -> calls.add("discardDownload"),
                () -> calls.add("stopSelf"),
                instance -> {
                    calls.add("shutdown:" + instance.getPort());
                    return true;
                },
                () -> calls.add("install"),
                () -> calls.add("reuse"));

        assertEquals(List.of("download", "confirm:1", "stopSelf", "shutdown:8001", "install"), calls);
    }

    @Test
    @DisplayName("내려받는 동안 다른 클라이언트가 같은 버전을 설치했으면 종료를 묻지 않고 그 설치본을 쓴다")
    void targetInstalledDuringDownloadSkipsForeignShutdown() throws Exception {
        boolean[] installed = {false};

        InstallSequence.runOrReuse(() -> installed[0],
                () -> {
                    calls.add("download");
                    installed[0] = true;
                },
                () -> List.of(vscode),
                instances -> {
                    calls.add("confirm:" + instances.size());
                    return true;
                },
                () -> calls.add("discardDownload"),
                () -> calls.add("stopSelf"),
                instance -> {
                    calls.add("shutdown:" + instance.getPort());
                    return true;
                },
                () -> calls.add("install"),
                () -> calls.add("reuse"));

        assertEquals(List.of("download", "discardDownload", "reuse", "stopSelf"), calls);
    }
}
