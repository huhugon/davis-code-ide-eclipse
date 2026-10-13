package com.skax.davis.runtime;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.LongPredicate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ForeignRuntimeScanner} 검증 (DC-1743).
 *
 * <p>버그: Runtime 설치 디렉토리(~/.davis-code/runtime)는 모든 IDE가 공유하는데
 * Eclipse 는 업데이트 시 자기 포트의 런타임만 종료했다. VSCode 가 다른 포트로 띄운
 * 런타임이 살아남아 davis-runtime.exe 를 잠그고, 설치 단계의 삭제가
 * AccessDeniedException 으로 거부됐다.</p>
 *
 * <p>기대: 설치 전 스캐너가 자기 포트가 아닌 살아있는 인스턴스를 전부 찾아낸다.
 * controller 로 거르지 않는다 — 다른 Eclipse 인스턴스의 런타임도 똑같이 exe 를 잠근다.
 * 판정 기준은 heartbeat 신선도가 아니라 PID 생존이다.</p>
 */
class ForeignRuntimeScannerTest {

    private static final LongPredicate ALL_ALIVE = pid -> true;
    private static final LongPredicate NONE_ALIVE = pid -> false;

    private static void writeInstance(Path instancesDir, int port, String json) throws IOException {
        Path dir = instancesDir.resolve(String.valueOf(port));
        Files.createDirectories(dir);
        Files.write(dir.resolve("runtime.json"), json.getBytes(StandardCharsets.UTF_8));
    }

    private static String runtimeJson(long pid, String controller) {
        return "{\"pid\": " + pid + ", \"controller\": \"" + controller + "\"}";
    }

    private static String runtimeJson(long pid, String controller, Path executable) {
        return "{\"pid\": " + pid + ", \"controller\": \"" + controller
                + "\", \"executable\": \"" + executable.toString().replace("\\", "\\\\") + "\"}";
    }

    @Test
    @DisplayName("instances 디렉토리가 없으면 빈 목록")
    void missingInstancesDir_returnsEmpty(@TempDir Path tmp) {
        List<ForeignRuntimeInstance> found =
            ForeignRuntimeScanner.scan(tmp.resolve("nope"), 8000, ALL_ALIVE);

        assertTrue(found.isEmpty());
    }

    @Test
    @DisplayName("자기 포트는 제외 — 자기 런타임은 stop() 이 담당한다")
    void ownPort_excluded(@TempDir Path tmp) throws IOException {
        writeInstance(tmp, 8000, runtimeJson(1111L, "eclipse"));

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, ALL_ALIVE);

        assertTrue(found.isEmpty());
    }

    @Test
    @DisplayName("다른 포트의 살아있는 VSCode 런타임을 찾아낸다")
    void foreignVscodeInstance_found(@TempDir Path tmp) throws IOException {
        writeInstance(tmp, 8001, runtimeJson(2222L, "vscode"));

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, ALL_ALIVE);

        assertEquals(1, found.size());
        assertEquals(8001, found.get(0).getPort());
        assertEquals(2222L, found.get(0).getPid());
        assertEquals("vscode", found.get(0).getController());
        assertEquals("VS Code", found.get(0).getDisplayName());
    }

    @Test
    @DisplayName("controller 로 거르지 않는다 — 다른 Eclipse 인스턴스도 exe 를 잠근다")
    void foreignEclipseInstance_alsoFound(@TempDir Path tmp) throws IOException {
        writeInstance(tmp, 8002, runtimeJson(3333L, "eclipse"));

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, ALL_ALIVE);

        assertEquals(1, found.size());
        assertEquals(8002, found.get(0).getPort());
    }

    @Test
    @DisplayName("PID 가 죽었으면 제외 — 잠금이 없다")
    void deadPid_excluded(@TempDir Path tmp) throws IOException {
        writeInstance(tmp, 8001, runtimeJson(2222L, "vscode"));

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, NONE_ALIVE);

        assertTrue(found.isEmpty());
    }

    @Test
    @DisplayName("heartbeat 가 낡아도 PID 가 살아있으면 포함 — 잠금은 그대로다")
    void stalePidButAlive_included(@TempDir Path tmp) throws IOException {
        writeInstance(tmp, 8001,
            "{\"pid\": 2222, \"controller\": \"vscode\", \"heartbeat_at\": \"2020-01-01T00:00:00Z\"}");

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, ALL_ALIVE);

        assertEquals(1, found.size());
    }

    @Test
    @DisplayName("runtime.json 이 없는 디렉토리는 제외")
    void dirWithoutRuntimeJson_excluded(@TempDir Path tmp) throws IOException {
        Files.createDirectories(tmp.resolve("8001"));

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, ALL_ALIVE);

        assertTrue(found.isEmpty());
    }

    @Test
    @DisplayName("파싱 불가능한 runtime.json 은 건너뛴다")
    void malformedJson_skipped(@TempDir Path tmp) throws IOException {
        writeInstance(tmp, 8001, "{ not json");
        writeInstance(tmp, 8002, runtimeJson(3333L, "vscode"));

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, ALL_ALIVE);

        assertEquals(1, found.size());
        assertEquals(8002, found.get(0).getPort());
    }

    @Test
    @DisplayName("pid 필드가 없으면 제외 — 생존을 확인할 수 없다")
    void missingPid_excluded(@TempDir Path tmp) throws IOException {
        writeInstance(tmp, 8001, "{\"controller\": \"vscode\"}");

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, ALL_ALIVE);

        assertTrue(found.isEmpty());
    }

    @Test
    @DisplayName("숫자가 아닌 디렉토리 이름은 포트가 아니므로 건너뛴다")
    void nonNumericDirName_skipped(@TempDir Path tmp) throws IOException {
        Path dir = tmp.resolve("backup");
        Files.createDirectories(dir);
        Files.write(dir.resolve("runtime.json"),
            runtimeJson(4444L, "vscode").getBytes(StandardCharsets.UTF_8));

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, ALL_ALIVE);

        assertTrue(found.isEmpty());
    }

    @Test
    @DisplayName("controller 가 없으면 소유자를 단정하지 않는다")
    void unknownController_hasNeutralDisplayName(@TempDir Path tmp) throws IOException {
        writeInstance(tmp, 8001, "{\"pid\": 2222}");

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, ALL_ALIVE);

        assertEquals(1, found.size());
        assertEquals("", found.get(0).getController());
        assertEquals("알 수 없는 클라이언트", found.get(0).getDisplayName());
    }

    @Test
    @DisplayName("결과는 포트 오름차순 — 다이얼로그 목록이 흔들리지 않는다")
    void resultsSortedByPort(@TempDir Path tmp) throws IOException {
        writeInstance(tmp, 8005, runtimeJson(5L, "vscode"));
        writeInstance(tmp, 8001, runtimeJson(1L, "vscode"));
        writeInstance(tmp, 8003, runtimeJson(3L, "intellij"));

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, ALL_ALIVE);

        assertEquals(3, found.size());
        assertEquals(8001, found.get(0).getPort());
        assertEquals(8003, found.get(1).getPort());
        assertEquals(8005, found.get(2).getPort());
    }

    // ─────────────────────────────────────────────────────────────────
    // 잠금 판정 — 설치 대상 버전 디렉터리를 잡고 있는 인스턴스만 종료 대상이다
    // ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("같은 버전 디렉터리를 실행 중이면 잠금 주체다 — 재설치가 그 디렉터리를 지운다")
    void sameVersionDir_locks(@TempDir Path tmp) throws IOException {
        Path versions = tmp.resolve("runtime-versions");
        Path target = versions.resolve("3.5.2-dev.B");
        writeInstance(tmp, 8001, runtimeJson(2222L, "eclipse", target.resolve("davis-runtime")));

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, ALL_ALIVE);

        assertEquals(1, found.size());
        assertTrue(found.get(0).locksInstallDir(target));
    }

    @Test
    @DisplayName("다른 버전 디렉터리를 실행 중이면 잠금 주체가 아니다 — 종료를 요구하지 않는다")
    void otherVersionDir_doesNotLock(@TempDir Path tmp) throws IOException {
        Path versions = tmp.resolve("runtime-versions");
        Path target = versions.resolve("3.5.2-dev.B");
        Path other = versions.resolve("3.5.2-dev.A");
        writeInstance(tmp, 8002, runtimeJson(3333L, "intellij", other.resolve("davis-runtime")));

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, ALL_ALIVE);

        assertEquals(1, found.size());
        assertFalse(found.get(0).locksInstallDir(target));
    }

    @Test
    @DisplayName("실행 파일 경로를 모르면 잠금 주체로 본다 — 모르는 것을 안전하다고 읽지 않는다")
    void unknownExecutable_locks(@TempDir Path tmp) throws IOException {
        Path target = tmp.resolve("runtime-versions").resolve("3.5.2-dev.B");
        writeInstance(tmp, 8003, runtimeJson(4444L, "vscode"));

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, ALL_ALIVE);

        assertEquals(1, found.size());
        assertEquals("", found.get(0).getExecutable());
        assertTrue(found.get(0).locksInstallDir(target));
    }

    @Test
    @DisplayName("dist/ 하위 배치도 같은 버전이면 잠금 주체다 — 설치 해석이 그 자리도 후보로 본다")
    void distSubdir_locks(@TempDir Path tmp) throws IOException {
        Path target = tmp.resolve("runtime-versions").resolve("3.5.2-dev.B");
        writeInstance(tmp, 8005, runtimeJson(6666L, "eclipse",
                target.resolve("dist").resolve("davis-runtime")));

        List<ForeignRuntimeInstance> found = ForeignRuntimeScanner.scan(tmp, 8000, ALL_ALIVE);

        assertEquals(1, found.size());
        assertTrue(found.get(0).locksInstallDir(target));
    }

    @Test
    @DisplayName("IDE 가 아닌 클라이언트도 사용자가 알아볼 이름으로 보여 준다")
    void displayNameForNonIdeClients() {
        assertEquals("AXGentic Code CLI", new ForeignRuntimeInstance(8001, 1L, "axgentic-app", "").getDisplayName());
        assertEquals("AXGentic Code 데스크톱 앱", new ForeignRuntimeInstance(8001, 1L, "desktop", "").getDisplayName());
        assertEquals("알 수 없는 클라이언트", new ForeignRuntimeInstance(8001, 1L, "unknown", "").getDisplayName());
    }

    @Test
    @DisplayName("확인 창은 Windows 에서만 잠김을 말하고, 제품명은 AXGentic Code 이며 대상을 IDE 로 단정하지 않는다")
    void shutdownPromptWordingPerPlatform() {
        List<ForeignRuntimeInstance> cli = List.of(new ForeignRuntimeInstance(8001, 1L, "axgentic-app", ""));

        String windows = ForeignRuntimeScanner.shutdownPrompt(cli, true);
        String mac = ForeignRuntimeScanner.shutdownPrompt(cli, false);

        assertTrue(windows.contains("잠겨 있습니다"));
        assertFalse(mac.contains("잠겨"));
        assertTrue(mac.contains("깨질 수 있습니다"));
        assertTrue(mac.contains("AXGentic Code Runtime"));
        assertTrue(mac.contains("  - AXGentic Code CLI (포트 8001)"));
        assertFalse(mac.contains("DAVIS"));
        assertFalse(mac.contains("IDE"));
    }
}
