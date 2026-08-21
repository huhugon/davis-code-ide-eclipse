package com.skax.davis.runtime.status;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.statusline.StatusLineRuntimeContribution.RuntimeStatus;

/**
 * AuthFailedStatusGate — 인증 실패 핀 해제 정책 검증.
 *
 * <p>버그: 인증 실패(authFailed) 후 런타임이 유휴 타임아웃으로 자체 종료되면
 * IDE 상태 표시가 "인증 실패"에 고착. 폴러의 {@code if (authFailed) return;}이
 * 상태 판정 자체를 건너뛰고, authFailed 해제가 인증 성공 경로에만 있어
 * 프로세스 사망으로는 절대 풀리지 않았다.</p>
 *
 * <p>재현: 잘못된 라이선스 키로 인증 실패 → 런타임 유휴 타임아웃 자체 종료 →
 * 상태 표시가 STOPPED로 바뀌지 않고 "인증 실패" 유지.</p>
 *
 * <p>기대: 런타임 부재(STOPPED, NOT_INSTALLED)가 판정되면 핀 해제(true).
 * 살아있는 런타임의 상태(RUNNING/DEGRADED/INCOMPATIBLE/ERROR/전이상태/UNKNOWN)에서는
 * 핀 유지(false) — ERROR 블립에서 풀리면 무한 재인증 방지 가드가 깨진다.</p>
 */
class AuthFailedStatusGateTest {

	@Test
	@DisplayName("STOPPED — 런타임 부재, 핀 해제")
	void stopped_releases() {
		assertTrue(AuthFailedStatusGate.releasesAuthFailed(RuntimeStatus.STOPPED));
	}

	@Test
	@DisplayName("NOT_INSTALLED — 런타임 부재, 핀 해제")
	void notInstalled_releases() {
		assertTrue(AuthFailedStatusGate.releasesAuthFailed(RuntimeStatus.NOT_INSTALLED));
	}

	@Test
	@DisplayName("RUNNING — 살아있는 런타임, 핀 유지")
	void running_keepsPin() {
		assertFalse(AuthFailedStatusGate.releasesAuthFailed(RuntimeStatus.RUNNING));
	}

	@Test
	@DisplayName("DEGRADED — 살아있는 런타임, 핀 유지")
	void degraded_keepsPin() {
		assertFalse(AuthFailedStatusGate.releasesAuthFailed(RuntimeStatus.DEGRADED));
	}

	@Test
	@DisplayName("ERROR — 일시적 health 실패 블립, 핀 유지 (무한 재인증 방지)")
	void error_keepsPin() {
		assertFalse(AuthFailedStatusGate.releasesAuthFailed(RuntimeStatus.ERROR));
	}

	@Test
	@DisplayName("전이 상태(STARTING/STOPPING/RESTARTING/CONFIGURING) — 핀 유지")
	void transitionalStates_keepPin() {
		assertFalse(AuthFailedStatusGate.releasesAuthFailed(RuntimeStatus.STARTING));
		assertFalse(AuthFailedStatusGate.releasesAuthFailed(RuntimeStatus.STOPPING));
		assertFalse(AuthFailedStatusGate.releasesAuthFailed(RuntimeStatus.RESTARTING));
		assertFalse(AuthFailedStatusGate.releasesAuthFailed(RuntimeStatus.CONFIGURING));
	}

	@Test
	@DisplayName("UNKNOWN / INCOMPATIBLE / AUTH_FAILED — 핀 유지")
	void otherStates_keepPin() {
		assertFalse(AuthFailedStatusGate.releasesAuthFailed(RuntimeStatus.UNKNOWN));
		assertFalse(AuthFailedStatusGate.releasesAuthFailed(RuntimeStatus.INCOMPATIBLE));
		assertFalse(AuthFailedStatusGate.releasesAuthFailed(RuntimeStatus.AUTH_FAILED));
	}

	@Test
	@DisplayName("null — 방어적으로 핀 유지")
	void nullStatus_keepsPin() {
		assertFalse(AuthFailedStatusGate.releasesAuthFailed(null));
	}

	@Test
	@DisplayName("전수 검증 — STOPPED/NOT_INSTALLED만 true, 나머지 전부 false")
	void exhaustive_onlyAbsentStatesRelease() {
		EnumSet<RuntimeStatus> releasing = EnumSet.of(RuntimeStatus.STOPPED, RuntimeStatus.NOT_INSTALLED);
		for (RuntimeStatus status : RuntimeStatus.values()) {
			if (releasing.contains(status)) {
				assertTrue(AuthFailedStatusGate.releasesAuthFailed(status),
					"핀 해제여야 함: " + status);
			} else {
				assertFalse(AuthFailedStatusGate.releasesAuthFailed(status),
					"핀 유지여야 함: " + status);
			}
		}
	}
}
