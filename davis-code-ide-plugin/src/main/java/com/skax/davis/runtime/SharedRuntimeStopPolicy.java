package com.skax.davis.runtime;

import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 다른 클라이언트가 함께 쓰는 Runtime 을 멈출지 정한다 (ADR-063).
 *
 * <p>Platform 의존(static 로거 등)을 두지 않는다 — 순수 단위 테스트 대상이다.
 */
final class SharedRuntimeStopPolicy {

    /** 종료 경로(Eclipse 종료·플러그인 정지·JVM 종료 훅)의 판정. */
    enum ExitAction {
        /** 종전처럼 멈춘다. */
        STOP,
        /** 멈추지 않고 프로세스 핸들만 놓는다. */
        DETACH
    }

    private SharedRuntimeStopPolicy() {
    }

    /**
     * 종료 경로 판정. load 를 읽었고 다른 연결이나 백그라운드 잡이 있으면 멈추지 않는다 — 남은 정리는
     * Runtime 의 연결 유휴 종료가 맡는다. load 를 모르면(옛 Runtime·무응답) 종전처럼 멈춘다.
     *
     * @param ownConnections 아직 열려 있는 이 클라이언트의 연결 수 (먼저 닫았으면 0)
     */
    static ExitAction onExit(RuntimeLoad load, int ownConnections) {
        if (load == null) {
            return ExitAction.STOP;
        }
        return otherConnections(load, ownConnections) > 0 || load.activeJobs > 0
                ? ExitAction.DETACH : ExitAction.STOP;
    }

    /**
     * 방금 닫은 자기 연결이 Runtime 에서 빠질 때까지 짧게 다시 조회한다. 다른 연결이 0 이 되거나 전체 상한에
     * 닿으면 멈추고 마지막으로 읽은 load 를 돌려준다. 첫 조회부터 load 를 모르면 다시 묻지 않고 null.
     *
     * @param probe          {@code /health} 한 번 조회 — 요청마다 자체 타임아웃을 둔다
     * @param budgetMillis   전체 대기 상한 (진행 중인 조회는 끊지 않는다)
     * @param intervalMillis 재조회 간격
     */
    static RuntimeLoad awaitOwnDisconnect(Supplier<RuntimeLoad> probe, int ownConnections,
            long budgetMillis, long intervalMillis) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(budgetMillis);
        RuntimeLoad last = null;
        for (RuntimeLoad load = probe.get(); load != null; load = probe.get()) {
            last = load;
            boolean outOfTime = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(intervalMillis) > deadline;
            if (otherConnections(load, ownConnections) == 0 || outOfTime) {
                break;
            }
            try {
                Thread.sleep(intervalMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return last;
    }

    /**
     * 종료 순서 — 자기 연결이 빠지길 잠깐 기다린 뒤 판정해 {@code stop} 또는 {@code detach} 하나만 부른다.
     * detach 에는 판정 근거가 된 load 를 넘긴다(로그용).
     */
    static void runExit(Supplier<RuntimeLoad> probe, int ownConnections, long budgetMillis, long intervalMillis,
            Runnable stop, Consumer<RuntimeLoad> detach) {
        RuntimeLoad load = awaitOwnDisconnect(probe, ownConnections, budgetMillis, intervalMillis);
        if (onExit(load, ownConnections) == ExitAction.DETACH) {
            detach.accept(load);
        } else {
            stop.run();
        }
    }

    /**
     * 지금 포트의 런타임이 이 Eclipse 의 정지 대상인가. 이 Eclipse 가 띄웠거나(프로세스 핸들) 이번 세션에 띄우거나
     * 이어받았거나(startedByThisSession) 지금 그 포트에 접속해 있을 때만 대상이다. 포트의 /health 응답·점유·인스턴스
     * 기록만으로는 대상이 아니다(ADR-063) — 다른 클라이언트의 런타임은 멈추지도, 멈출지 묻지도 않는다.
     *
     * @param ownConnections 그 포트에 붙어 있는 이 Eclipse 의 WebSocket 연결 수
     */
    static boolean isStopTarget(boolean hasProcessHandle, boolean startedByThisSession, int ownConnections) {
        return hasProcessHandle || startedByThisSession || ownConnections > 0;
    }

    /**
     * 명시적 정지·재시작 전 확인 문구. 다른 연결(연결 수 - 자기 연결 수)이나 진행 중인 작업(턴 + 잡)이 있으면
     * 숫자를 담은 문구를, 없거나 load 를 모르면(옛 Runtime — 종전 절차) null 을 돌려준다.
     */
    static String confirmation(RuntimeLoad load, int ownConnections) {
        if (load == null) {
            return null;
        }
        int others = otherConnections(load, ownConnections);
        int work = load.activeTurns + load.activeJobs;
        if (others == 0 && work == 0) {
            return null;
        }
        String subject;
        if (others > 0 && work > 0) {
            subject = "다른 연결 " + others + "개와 진행 중인 작업 " + work + "개가";
        } else if (others > 0) {
            subject = "다른 연결 " + others + "개가";
        } else {
            subject = "진행 중인 작업 " + work + "개가";
        }
        return subject + " 끊깁니다. 계속할까요?";
    }

    private static int otherConnections(RuntimeLoad load, int ownConnections) {
        return Math.max(0, load.connections - Math.max(0, ownConnections));
    }
}
