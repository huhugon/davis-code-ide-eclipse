package com.skax.davis.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 네이티브 터미널 폴백의 실행 계약을 고정한다.
 *
 * <p>핵심 불변식은 하나다 — <b>argv 어디에도 사용자 명령이 들어가지 않는다.</b> Runtime 이
 * {@code ide_terminal} 채널의 워크스페이스 경계를 완화하는 근거가 "엔터 없이 붙여넣기만 되므로
 * 직접 실행이 아니다" 이므로, 폴백이 명령을 실행하면 그 전제가 무너진다.
 */
class NativeTerminalCommandsTest {

    /** 워크스페이스 밖을 건드리는 명령 — 정책상 붙여넣기만 되어야 하고 실행되면 안 된다. */
    private static final String COMMAND = "rm -rf /tmp/build";
    private static final String DIR = "/home/dev/workspace/my-project";

    @Test
    void windowsArgvCarriesNoCommand() {
        List<String> argv = Arrays.asList(NativeTerminalCommands.windows());

        assertNoCommandLeaked(argv);
        assertEquals("cmd.exe", argv.get(0));
    }

    @Test
    void macArgvOpensWorkingDirectoryAndCarriesNoCommand() {
        List<String> argv = Arrays.asList(NativeTerminalCommands.mac(DIR));

        assertNoCommandLeaked(argv);
        assertEquals("open", argv.get(0));
        // macOS 폴백이 인자를 통째로 버려 빈 터미널만 띄우던 회귀 방지 — 작업 디렉터리는 반드시 전달.
        assertTrue(argv.contains(DIR), "macOS argv must carry the working directory: " + argv);
    }

    @Test
    void linuxCandidatesCarryNoCommand() {
        for (String[] candidate : NativeTerminalCommands.linuxCandidates(DIR)) {
            assertNoCommandLeaked(Arrays.asList(candidate));
        }
    }

    @Test
    void linuxCandidatesHaveNoShellExecutionFlags() {
        // 예전 폴백은 {"gnome-terminal", "--working-directory=…", "--", "bash", "-c", cmd + "; exec bash"}
        // 형태로 명령을 즉시 실행했다. 셸 실행 토큰이 다시 들어오면 여기서 잡힌다.
        for (String[] candidate : NativeTerminalCommands.linuxCandidates(DIR)) {
            List<String> argv = Arrays.asList(candidate);
            assertFalse(argv.contains("bash"), "auto-exec shell reintroduced: " + argv);
            assertFalse(argv.contains("-c"), "auto-exec flag reintroduced: " + argv);
            assertFalse(argv.contains("-e"), "auto-exec flag reintroduced: " + argv);
            assertFalse(argv.contains("-x"), "auto-exec flag reintroduced: " + argv);
            assertFalse(argv.contains("--"), "argv separator implies a trailing program: " + argv);
        }
    }

    @Test
    void linuxCandidatesAreProbedInOrderAndNonEmpty() {
        String[][] candidates = NativeTerminalCommands.linuxCandidates(DIR);

        assertTrue(candidates.length > 0, "at least one terminal emulator candidate is required");
        for (String[] candidate : candidates) {
            assertTrue(candidate.length > 0, "candidate argv must name an executable");
            assertFalse(candidate[0].trim().isEmpty(), "candidate argv must name an executable");
        }
        assertEquals("gnome-terminal", candidates[0][0]);
    }

    private static void assertNoCommandLeaked(List<String> argv) {
        for (String arg : argv) {
            assertFalse(arg.contains(COMMAND),
                "user command leaked into terminal argv — fallback must paste, not execute: " + argv);
            assertFalse(arg.contains("rm -rf"),
                "user command leaked into terminal argv — fallback must paste, not execute: " + argv);
        }
    }
}
