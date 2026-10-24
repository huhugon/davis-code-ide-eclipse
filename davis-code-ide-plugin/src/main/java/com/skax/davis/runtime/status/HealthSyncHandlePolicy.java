package com.skax.davis.runtime.status;

/**
 * health 확인으로 상태를 RUNNING 으로 맞출 때 남길 프로세스 핸들 판정 순수 정책 (DC-3090, IntelliJ DC-3086 패리티).
 *
 * <p>이 Eclipse 가 띄운 프로세스가 살아 있으면 health 가 본 것은 그 런타임이므로 핸들을 그대로 둔다 — 지우면
 * Eclipse 종료({@code RuntimeManager.requestShutdown}) 가 채택한 런타임으로 보고 끄지 않는다. 끝난 핸들만 버린다.</p>
 */
public final class HealthSyncHandlePolicy {

	private HealthSyncHandlePolicy() {
		// 유틸리티 클래스 — 인스턴스화 금지
	}

	/**
	 * @param current 지금 쥔 프로세스 핸들 (채택 런타임이면 null)
	 * @return 동기화 뒤 남길 핸들 — 살아 있으면 그대로, 끝났거나 없으면 null
	 */
	public static Process handleAfterHealthSync(Process current) {
		return current != null && current.isAlive() ? current : null;
	}
}
