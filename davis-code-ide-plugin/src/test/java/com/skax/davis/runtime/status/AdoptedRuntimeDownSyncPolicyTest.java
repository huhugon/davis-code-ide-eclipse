package com.skax.davis.runtime.status;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.statusline.StatusLineRuntimeContribution.RuntimeStatus;

/**
 * AdoptedRuntimeDownSyncPolicy — 채택 런타임 사망 down-sync 판정 검증.
 *
 * <p>버그: 프로세스 핸들 없이(runtimeProcess=null) 붙은 채택 런타임이 죽으면
 * 내부 status가 RUNNING에 잔류하고 evaluator RUNNING 분기가 health 실패로
 * ERROR를 반환 → 인증 실패 핀 해제 조건(STOPPED/NOT_INSTALLED)에 걸리지 않아
 * "인증 실패" 표시가 고착. 창 리로드 후 재접속, 이전 세션 기동 런타임이 해당.</p>
 *
 * <p>기대: 내부 RUNNING + 살아있는 관리 핸들 없음일 때만 down-sync 후보.
 * health 재확인은 RUNNING/DEGRADED/INCOMPATIBLE(응답 수신)이면 생존으로 보고
 * down-sync를 중단해야 한다 — 일시 블립을 STOPPED로 오판하면 up-sync가
 * startedByThisSession인 경우에만 복원되므로 오판 비용이 크다.</p>
 */
class AdoptedRuntimeDownSyncPolicyTest {

	// ---- isDownSyncCandidate ----

	@Test
	@DisplayName("내부 RUNNING + 관리 핸들 없음 — down-sync 후보")
	void runningWithoutHandle_isCandidate() {
		assertTrue(AdoptedRuntimeDownSyncPolicy.isDownSyncCandidate(
			RuntimeManager.RuntimeStatus.RUNNING, false));
	}

	@Test
	@DisplayName("내부 RUNNING + 살아있는 관리 핸들 — 후보 아님 (프로세스 감지에 맡김)")
	void runningWithLiveHandle_isNotCandidate() {
		assertFalse(AdoptedRuntimeDownSyncPolicy.isDownSyncCandidate(
			RuntimeManager.RuntimeStatus.RUNNING, true));
	}

	@Test
	@DisplayName("내부 status null — 후보 아님 (방어)")
	void nullInternalStatus_isNotCandidate() {
		assertFalse(AdoptedRuntimeDownSyncPolicy.isDownSyncCandidate(null, false));
	}

	@Test
	@DisplayName("전수 검증 — RUNNING+핸들없음 조합만 후보")
	void exhaustive_onlyRunningWithoutHandleIsCandidate() {
		for (RuntimeManager.RuntimeStatus internal : RuntimeManager.RuntimeStatus.values()) {
			for (boolean hasHandle : new boolean[] { true, false }) {
				boolean expected = internal == RuntimeManager.RuntimeStatus.RUNNING && !hasHandle;
				if (expected) {
					assertTrue(AdoptedRuntimeDownSyncPolicy.isDownSyncCandidate(internal, hasHandle),
						"후보여야 함: " + internal + ", hasHandle=" + hasHandle);
				} else {
					assertFalse(AdoptedRuntimeDownSyncPolicy.isDownSyncCandidate(internal, hasHandle),
						"후보가 아니어야 함: " + internal + ", hasHandle=" + hasHandle);
				}
			}
		}
	}

	// ---- isDeadHealthProbe ----

	@Test
	@DisplayName("health 응답 수신(RUNNING/DEGRADED/INCOMPATIBLE) — 생존, 사망 근거 아님")
	void aliveProbes_areNotDead() {
		assertFalse(AdoptedRuntimeDownSyncPolicy.isDeadHealthProbe(RuntimeStatus.RUNNING));
		assertFalse(AdoptedRuntimeDownSyncPolicy.isDeadHealthProbe(RuntimeStatus.DEGRADED));
		assertFalse(AdoptedRuntimeDownSyncPolicy.isDeadHealthProbe(RuntimeStatus.INCOMPATIBLE));
	}

	@Test
	@DisplayName("health 실패(ERROR) — 사망 근거")
	void errorProbe_isDead() {
		assertTrue(AdoptedRuntimeDownSyncPolicy.isDeadHealthProbe(RuntimeStatus.ERROR));
	}

	@Test
	@DisplayName("null probe — 판정 불가, 보수적으로 사망 미확인(false)")
	void nullProbe_isNotDead() {
		assertFalse(AdoptedRuntimeDownSyncPolicy.isDeadHealthProbe(null));
	}

	@Test
	@DisplayName("전수 검증 — RUNNING/DEGRADED/INCOMPATIBLE 외 전부 사망 근거")
	void exhaustive_onlyAliveStatusesAreNotDead() {
		for (RuntimeStatus probe : RuntimeStatus.values()) {
			boolean alive = probe == RuntimeStatus.RUNNING
				|| probe == RuntimeStatus.DEGRADED
				|| probe == RuntimeStatus.INCOMPATIBLE;
			if (alive) {
				assertFalse(AdoptedRuntimeDownSyncPolicy.isDeadHealthProbe(probe),
					"생존이어야 함: " + probe);
			} else {
				assertTrue(AdoptedRuntimeDownSyncPolicy.isDeadHealthProbe(probe),
					"사망 근거여야 함: " + probe);
			}
		}
	}

	// ---- 상수 정합성 ----

	@Test
	@DisplayName("재확인 파라미터 — 최소 1회 이상 재확인, 간격 양수")
	void confirmParameters_areSane() {
		assertTrue(AdoptedRuntimeDownSyncPolicy.CONFIRM_PROBE_COUNT >= 1);
		assertTrue(AdoptedRuntimeDownSyncPolicy.CONFIRM_PROBE_INTERVAL_MS > 0);
	}

	// ---- shouldProbeForDownSync ----
	// 채택 런타임은 프로세스 핸들이 없다(isInternalMode()==false). 죽으면 내부 RUNNING 그대로 평가가 ERROR 가 된다.

	private static boolean probe(boolean authFailed, boolean graceExhausted, RuntimeStatus evaluated,
			RuntimeManager.RuntimeStatus internal, boolean internalMode, boolean external) {
		return AdoptedRuntimeDownSyncPolicy.shouldProbeForDownSync(authFailed, graceExhausted, evaluated, internal,
			internalMode, external);
	}

	@Test
	@DisplayName("채택 런타임 사망 — 유예를 다 쓴 ERROR 면 확인한다")
	void adoptedDead_afterGrace_probes() {
		assertTrue(probe(false, true, RuntimeStatus.ERROR, RuntimeManager.RuntimeStatus.RUNNING, false, false));
	}

	@Test
	@DisplayName("채택 런타임 사망 — 인증 실패 핀 상태의 ERROR 면 유예 중이어도 확인한다")
	void adoptedDead_authFailed_probes() {
		assertTrue(probe(true, false, RuntimeStatus.ERROR, RuntimeManager.RuntimeStatus.RUNNING, false, false));
	}

	@Test
	@DisplayName("관리 핸들이 있어도 확인한다 — 핸들 생존은 down-sync 쪽이 다시 본다")
	void managedHandle_probesAndLeavesLivenessToDownSync() {
		assertTrue(probe(false, true, RuntimeStatus.ERROR, RuntimeManager.RuntimeStatus.RUNNING, true, false));
	}

	@Test
	@DisplayName("유예 중(인증 실패 아님)에는 확인하지 않는다 — 재시작·키 변경 중일 수 있다")
	void withinGrace_doesNotProbe() {
		assertFalse(probe(false, false, RuntimeStatus.ERROR, RuntimeManager.RuntimeStatus.RUNNING, false, false));
	}

	@Test
	@DisplayName("평가가 ERROR 가 아니면 확인하지 않는다")
	void notError_doesNotProbe() {
		for (RuntimeStatus evaluated : new RuntimeStatus[] {RuntimeStatus.RUNNING, RuntimeStatus.CONFIGURING,
				RuntimeStatus.STOPPED, RuntimeStatus.STARTING}) {
			assertFalse(probe(true, true, evaluated, RuntimeManager.RuntimeStatus.RUNNING, false, false),
				evaluated.name());
		}
	}

	@Test
	@DisplayName("내부 status 가 RUNNING 이 아니면 확인하지 않는다")
	void internalNotRunning_doesNotProbe() {
		for (RuntimeManager.RuntimeStatus internal : new RuntimeManager.RuntimeStatus[] {
				RuntimeManager.RuntimeStatus.STOPPED, RuntimeManager.RuntimeStatus.STARTING,
				RuntimeManager.RuntimeStatus.RESTARTING, RuntimeManager.RuntimeStatus.STOPPING}) {
			assertFalse(probe(true, true, RuntimeStatus.ERROR, internal, false, false), internal.name());
		}
	}

	@Test
	@DisplayName("외부 런타임 모드에서는 확인하지 않는다 — 내부 상태를 쓰지 않는다")
	void externalRuntimeMode_doesNotProbe() {
		assertFalse(probe(true, true, RuntimeStatus.ERROR, RuntimeManager.RuntimeStatus.RUNNING, false, true));
	}
}
