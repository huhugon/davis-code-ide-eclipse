package com.skax.davis.runtime.status;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.statusline.StatusLineRuntimeContribution.RuntimeStatus;

/**
 * 채택(adopted) 런타임 사망 down-sync 판정 순수 정책.
 *
 * <p>배경: IDE가 프로세스 핸들 없이(runtimeProcess=null) 붙은 채택 런타임 —
 * 창 리로드 후 재접속, 이전 세션이 기동한 런타임 등 — 이 죽으면 프로세스 사망
 * 감지 경로(isProcessRunning)가 동작하지 않아 내부 status가 RUNNING에 잔류한다.
 * 이때 RuntimeStatusEvaluator의 RUNNING 분기는 health 실패로 ERROR를 반환하고,
 * ERROR는 인증 실패 핀 해제 조건(STOPPED/NOT_INSTALLED)이 아니므로
 * "인증 실패" 표시가 고착된다.</p>
 *
 * <p>대응: 내부 status==RUNNING && 살아있는 관리 핸들 없음 && health 사망이
 * 이중 확인된 경우에만 내부 status를 STOPPED로 down-sync한다
 * (VSCode maybeMarkStoppedWhenRunningButHealthDown / checkHealthAndSync 패리티).</p>
 *
 * <p>이중 확인이 필수인 이유: WS 연결 여부를 포함하는 isRunning()으로 부재를
 * 판정하면 인증 실패 시 WS가 이미 끊겨 있어 살아있는 런타임까지 부재로 오판,
 * "인증 실패↔RUNNING 재인증 루프" 플리커가 생긴다. 또한 살아있는 채택 런타임의
 * 일시적 health 블립을 STOPPED로 오판하면 up-sync(syncStatusFromHealth)는
 * startedByThisSession인 경우에만 복원되므로, 짧은 간격의 health 재확인으로
 * 사망을 이중 확인한 뒤에만 down-sync해야 한다.</p>
 */
public final class AdoptedRuntimeDownSyncPolicy {

	/** down-sync 전 추가 health 재확인 횟수 (최초 실패 판정 + 이 횟수만큼 재확인). */
	public static final int CONFIRM_PROBE_COUNT = 2;

	/** health 재확인 사이 간격(ms). */
	public static final int CONFIRM_PROBE_INTERVAL_MS = 300;

	private AdoptedRuntimeDownSyncPolicy() {
		// 유틸리티 클래스 — 인스턴스화 금지
	}

	/**
	 * down-sync 후보 여부: 내부 status가 RUNNING인데 살아있는 관리 프로세스 핸들이 없는 경우.
	 * 관리 핸들이 살아있으면 프로세스 기반 사망 감지(isProcessRunning)에 맡긴다.
	 *
	 * @param internalStatus RuntimeManager 내부 상태
	 * @param hasLiveManagedHandle 살아있는 관리 프로세스 핸들 존재 여부
	 * @return 채택 런타임 down-sync 후보이면 true
	 */
	public static boolean isDownSyncCandidate(RuntimeManager.RuntimeStatus internalStatus,
			boolean hasLiveManagedHandle) {
		return internalStatus == RuntimeManager.RuntimeStatus.RUNNING && !hasLiveManagedHandle;
	}

	/**
	 * health 재확인 결과가 "사망"을 뒷받침하는지 판정.
	 * RUNNING/DEGRADED/INCOMPATIBLE은 살아있음(health 응답 수신), 그 외는 사망 근거.
	 * null은 판정 불가 — 보수적으로 false(사망 미확인)를 반환해 핀을 유지시킨다.
	 *
	 * @param healthStatus checkHealthStatus() 결과 상태
	 * @return 사망 근거이면 true
	 */
	public static boolean isDeadHealthProbe(RuntimeStatus healthStatus) {
		if (healthStatus == null) {
			return false;
		}
		switch (healthStatus) {
			case RUNNING:
			case DEGRADED:
			case INCOMPATIBLE:
				return false;
			default:
				return true;
		}
	}

	/**
	 * 폴러가 채택 런타임 사망을 health 로 이중 확인할지(그 뒤 down-sync 할지) 판정.
	 *
	 * <p>평가 결과가 ERROR 이고 내부 status 가 RUNNING 일 때, 인증 실패 핀이 걸려 있거나 health 오류 유예
	 * ("설정 중")를 다 썼으면 확인한다. 유예 중에는 하지 않는다 — 유예는 재시작·키 변경으로 잠시 응답이 없는
	 * 런타임을 위한 것이다. 관리 핸들의 생존은 여기서 보지 않는다: down-sync 쪽
	 * ({@link #isDownSyncCandidate})이 다시 확인한다.</p>
	 *
	 * <p>{@code RuntimeManager.isInternalMode()}(관리 프로세스 핸들이 있는지)를 조건에 두지 않는다. 채택 런타임은
	 * 핸들이 없어 그 값이 늘 거짓이고, 핸들이 있는 런타임은 죽으면 {@code getStatus()} 가 먼저 STOPPED 로 내린다 —
	 * 그 조건을 두면 이 판정은 어떤 상태에서도 참이 되지 않는다. 외부 런타임 모드만 뺀다: 그 모드의 평가는 내부
	 * 상태를 쓰지 않고, 죽으면 ERROR 가 아니라 STOPPED 를 낸다.</p>
	 *
	 * @param authFailed 폴러의 인증 실패 핀
	 * @param healthGraceExhausted health 오류 유예를 다 썼는지
	 * @param evaluatedStatus 이번 폴링의 평가 결과
	 * @param internalStatus RuntimeManager 내부 상태
	 * @param externalRuntimeMode 외부 런타임 모드 설정
	 * @return health 이중 확인을 시도해야 하면 true
	 */
	public static boolean shouldProbeForDownSync(boolean authFailed, boolean healthGraceExhausted,
			RuntimeStatus evaluatedStatus, RuntimeManager.RuntimeStatus internalStatus,
			boolean externalRuntimeMode) {
		return (authFailed || healthGraceExhausted)
			&& evaluatedStatus == RuntimeStatus.ERROR
			&& !externalRuntimeMode
			&& internalStatus == RuntimeManager.RuntimeStatus.RUNNING;
	}
}
