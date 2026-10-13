package com.skax.davis.runtime;

import java.io.IOException;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * 런타임을 설치하는 순서 — 다운로드 설치와 메뉴의 업데이트({@code UpdateManager})가 같이 쓴다.
 *
 * <p>설치할 버전이 이미 완전한 설치본이면 내려받지 않고 다른 클라이언트 런타임의 종료도 묻지 않는다. 그 디렉터리를
 * 지우거나 덮어쓰지 않으므로({@link RuntimeVersionInstall}) 그 설치본으로 돌고 있는 런타임을 멈출 이유가 없다. 자기
 * 런타임만 멈추고 그 설치본을 쓰게 한다 — 다시 시작하면 그 설치본으로 뜬다. 재사용({@code .version} 시각 옮기기)을 자기 런타임
 * 정지보다 먼저 한다 — 잠금 대기 실패 등으로 재사용이 실패해도 자기 런타임이 멈춘 채 남지 않는다.
 *
 * <p>아니면 내려받기 → 다른 클라이언트 런타임 종료 동의 → 자기 런타임 정지 → 다른 클라이언트 런타임 종료 → 설치. 동의를
 * 자기 런타임을 끄기 전에 묻는 것이 핵심이다 — 거절해도 아무것도 멈추지 않는다.
 *
 * <p>Platform 의존(static 로거 등)을 두지 않는다 — 순수 단위 테스트 대상이다.
 */
public final class InstallSequence {

    @FunctionalInterface
    public interface Step {
        void run() throws Exception;
    }

    private InstallSequence() {
    }

    /**
     * @param targetInstalled  설치할 버전이 지금 완전한 설치본인가({@link RuntimeLayout#isCompleteInstall}). 내려받기 앞뒤로 본다
     * @param download         내려받고 검증한다
     * @param findForeign      설치 대상 버전 디렉터리를 잡고 있는 다른 클라이언트 런타임 — 내려받은 뒤에 찾는다
     * @param confirm          종료 동의를 묻는다 — 동의하면 true
     * @param discardDownload  설치하지 않게 됐을 때 내려받은 파일을 지운다
     * @param stopSelf         이 IDE 의 런타임을 멈춘다(실행 중일 때만)
     * @param shutdownForeign  다른 클라이언트 런타임 하나를 종료한다 — 성공하면 true
     * @param install          설치
     * @param reuseInstalled   이미 있는 설치본을 쓰게 한다({@link RuntimeVersionInstall#reuseExisting})
     * @throws ForeignRuntimeShutdownDeclined 사용자가 종료에 동의하지 않았을 때
     * @throws IOException                    다른 클라이언트 런타임을 끄지 못했을 때
     */
    public static void runOrReuse(BooleanSupplier targetInstalled,
                                  Step download,
                                  Supplier<List<ForeignRuntimeInstance>> findForeign,
                                  Predicate<List<ForeignRuntimeInstance>> confirm,
                                  Step discardDownload,
                                  Step stopSelf,
                                  Predicate<ForeignRuntimeInstance> shutdownForeign,
                                  Step install,
                                  Step reuseInstalled) throws Exception {
        if (targetInstalled.getAsBoolean()) {
            reuseInstalled.run();
            stopSelf.run();
            return;
        }
        download.run();
        // 내려받는 동안 다른 클라이언트가 같은 버전을 설치하고 그 설치본으로 런타임을 띄웠을 수 있다. 그러면 종료를 묻지
        // 않고 그 설치본을 쓴다 — 바꿀 것이 없는 설치 때문에 그 런타임을 끊지 않는다.
        if (targetInstalled.getAsBoolean()) {
            discardDownload.run();
            reuseInstalled.run();
            stopSelf.run();
            return;
        }
        run(findForeign.get(), confirm, discardDownload, stopSelf, shutdownForeign, install);
    }

    /**
     * 내려받아 검증한 런타임을 설치하기 직전의 순서.
     *
     * @param foreign          설치 대상 버전 디렉터리를 잡고 있는 다른 클라이언트 런타임
     * @param confirm          종료 동의를 묻는다 — 동의하면 true
     * @param discardDownload  거절했을 때 내려받은 파일을 지운다
     * @param stopSelf         이 IDE 의 런타임을 멈춘다(실행 중일 때만)
     * @param shutdownForeign  다른 클라이언트 런타임 하나를 종료한다 — 성공하면 true
     * @param install          설치
     * @throws ForeignRuntimeShutdownDeclined 사용자가 종료에 동의하지 않았을 때
     * @throws IOException                    다른 클라이언트 런타임을 끄지 못했을 때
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
