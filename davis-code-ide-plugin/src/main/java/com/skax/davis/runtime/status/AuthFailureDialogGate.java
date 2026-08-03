package com.skax.davis.runtime.status;

/**
 * 인증 실패 에피소드당 모달·설정 자동 오픈을 1회로 제한하는 순수 게이트 (edge-trigger).
 *
 * <p>배경: 인증 실패 이벤트마다 팝업+설정 창 오픈 핸들러가 SWT 이벤트 큐에 쌓이면,
 * 사용자가 설정 창을 닫는 순간 대기 중이던 다음 핸들러가 실행돼 팝업→설정 창이
 * 다시 열린다. "이미 열려 있음" 검사는 닫는 순간의 재오픈을 막지 못해 올바른 키
 * 입력 전까지 탈출이 불가능했다.</p>
 *
 * <p>대응: 인증 실패 에피소드(실패 시작 ~ 인증 성공 또는 핀 해제)당 모달+설정
 * 자동 오픈은 첫 1회만 허용하고, 에피소드 중 반복 실패는 상태 표시(AUTH_FAILED +
 * settings 버튼)에 위임한다. 판정·마킹은 display thread에서 모달 open 직전에
 * 이뤄져야 큐에 누적된 핸들러들이 스킵된다.</p>
 *
 * <p>스레드: 표시 판정은 display thread, reset은 백그라운드 폴러에서도 호출되므로
 * synchronized로 보호한다. SWT 비의존 — 단위 테스트 seam.</p>
 */
public final class AuthFailureDialogGate {

	private boolean shownThisEpisode = false;

	/**
	 * 이번 에피소드에 다이얼로그를 표시해야 하는지 판정.
	 * 미표시 상태면 true를 반환하며 동시에 표시됨으로 마킹한다 (check-and-mark 원자성).
	 *
	 * @return 표시해야 하면 true, 이번 에피소드에 이미 표시했으면 false
	 */
	public synchronized boolean shouldShowDialog() {
		if (shownThisEpisode) {
			return false;
		}
		shownThisEpisode = true;
		return true;
	}

	/**
	 * 에피소드 종료(인증 성공, 폴러 핀 해제 등) 시 호출 — 다음 에피소드에서
	 * 다시 1회 표시를 허용한다. 여러 번 호출해도 무해(idempotent).
	 */
	public synchronized void reset() {
		shownThisEpisode = false;
	}
}
