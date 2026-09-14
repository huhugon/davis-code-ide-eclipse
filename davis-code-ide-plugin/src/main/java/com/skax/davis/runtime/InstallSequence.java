package com.skax.davis.runtime;

import java.io.IOException;
import java.util.List;
import java.util.function.Predicate;

/**
 * 내려받아 검증한 런타임을 설치하기 직전의 순서.
 *
 * <p>다른 IDE 런타임 종료 동의 → 자기 런타임 정지 → 다른 IDE 런타임 종료 → 설치. 동의를 자기 런타임을 끄기 전에
 * 묻는 것이 핵심이다 — 거절해도 아무것도 멈추지 않는다.
 *
 * <p>Platform 의존(static 로거 등)을 두지 않는다 — 순수 단위 테스트 대상이다.
 */
final class InstallSequence {

    @FunctionalInterface
    interface Step {
        void run() throws Exception;
    }

    private InstallSequence() {
    }

    /**
     * @param foreign          설치 대상 버전 디렉터리를 잡고 있는 다른 IDE 런타임
     * @param confirm          종료 동의를 묻는다 — 동의하면 true
     * @param discardDownload  거절했을 때 내려받은 파일을 지운다
     * @param stopSelf         이 IDE 의 런타임을 멈춘다(실행 중일 때만)
     * @param shutdownForeign  다른 IDE 런타임 하나를 종료한다 — 성공하면 true
     * @param install          설치
     * @throws ForeignRuntimeShutdownDeclined 사용자가 종료에 동의하지 않았을 때
     * @throws IOException                    다른 IDE 런타임을 끄지 못했을 때
     */
    static void run(List<ForeignRuntimeInstance> foreign,
                    Predicate<List<ForeignRuntimeInstance>> confirm,
                    Step discardDownload,
                    Step stopSelf,
                    Predicate<ForeignRuntimeInstance> shutdownForeign,
                    Step install) throws Exception {
        if (!foreign.isEmpty() && !confirm.test(foreign)) {
            discardDownload.run();
            throw new ForeignRuntimeShutdownDeclined();
        }
        stopSelf.run();
        for (ForeignRuntimeInstance instance : foreign) {
            if (!shutdownForeign.test(instance)) {
                throw new IOException(instance.getDisplayName() + "의 Runtime(포트 " + instance.getPort()
                        + ")을 종료하지 못했습니다.\n" + instance.getDisplayName() + "를 닫고 다시 시도해 주세요.");
            }
        }
        install.run();
    }
}
