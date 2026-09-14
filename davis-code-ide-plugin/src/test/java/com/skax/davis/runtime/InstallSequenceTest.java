package com.skax.davis.runtime;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
}
