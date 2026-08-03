package com.skax.davis.runtime.status;

import com.skax.davis.ui.statusline.StatusLineRuntimeContribution.RuntimeStatus;

/**
 * 인증 실패(authFailed) 핀 해제 여부를 판정하는 순수 정책 클래스.
 *
 * <p>배경: 인증 실패 시 폴러가 상태를 덮어쓰지 않도록 authFailed 핀을 세우는데,
 * 런타임 프로세스 자체가 사라진 경우(유휴 타임아웃 자체 종료 등)까지 핀을 유지하면
 * IDE 상태 표시가 "인증 실패"에 고착된다. 죽은 런타임에 인증 실패 컨텍스트는
 * 무의미하므로, 런타임 부재가 확인되면 핀을 해제하고 실제 상태(STOPPED 등)를 보여준다.</p>
 *
 * <p>단, 살아있는 런타임의 일시적 health 실패(ERROR 블립)에서는 핀을 유지한다 —
 * 잘못된 키로 무한 재인증을 반복하는 것을 막는 가드 본래 목적이 깨지기 때문.</p>
 */
public final class AuthFailedStatusGate {

	private AuthFailedStatusGate() {
		// 유틸리티 클래스 — 인스턴스화 금지
	}

	/**
	 * 폴러가 판정한 상태를 기준으로 authFailed 핀을 해제해야 하는지 반환.
	 *
	 * @param determined RuntimeStatusEvaluator.determineStatus()가 판정한 상태
	 * @return 런타임 부재(STOPPED, NOT_INSTALLED)면 true — 핀 해제.
	 *         그 외(RUNNING/DEGRADED/INCOMPATIBLE/ERROR/전이상태/UNKNOWN)는 false — 핀 유지.
	 */
	public static boolean releasesAuthFailed(RuntimeStatus determined) {
		if (determined == null) {
			return false;
		}
		switch (determined) {
			case STOPPED:
			case NOT_INSTALLED:
				return true;
			default:
				return false;
		}
	}
}
