package com.skax.davis.ui.chat.view;

/**
 * 채팅 세션(chat_id) 요청이 제 시간에 답을 받지 못했을 때 무엇을 할지 고르는 판정.
 *
 * <p>상태를 바꾸지 않는 순수 함수라 화면 없이 시험할 수 있다. {@code ChatContentView} 는 SWT
 * 위젯이라 headless 시험에서 띄울 수 없어 판정만 이것으로 빼 고정한다. 호출부는 고른
 * 결과대로 상태를 바꾸고 재요청을 보낸다.</p>
 */
final class ChatSessionTimeoutLogic {

	/** 타임아웃 시점에 할 일. */
	enum Action {
		/** 이미 응답을 받았거나 회수됐다 — 할 일 없음. */
		NONE,
		/** 재시도 한도를 넘었다 — 포기하고 다음 트리거를 기다린다. */
		GIVE_UP,
		/** 아직 기다리는 중이고 연결도 살아 있다 — 다시 요청한다. */
		RETRY,
		/** 연결이 끊겼다 — 재요청하지 않고 기다림만 푸다. */
		RELEASE
	}

	private ChatSessionTimeoutLogic() {
	}

	/**
	 * @param requestPending 아직 응답을 기다리는지
	 * @param retryCount 지금까지 보낸 재요청 횟수
	 * @param maxRetries 재요청 한도
	 * @param connected WebSocket 연결이 살아 있는지
	 */
	static Action decide(boolean requestPending, int retryCount, int maxRetries, boolean connected) {
		if (!requestPending) {
			return Action.NONE;
		}
		if (retryCount >= maxRetries) {
			return Action.GIVE_UP;
		}
		return connected ? Action.RETRY : Action.RELEASE;
	}
}
