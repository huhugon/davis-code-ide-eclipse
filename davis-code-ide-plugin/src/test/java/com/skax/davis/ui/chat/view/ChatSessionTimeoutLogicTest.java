package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.chat.view.ChatSessionTimeoutLogic.Action;

/**
 * 채팅 세션 요청 타임아웃 판정.
 *
 * <p>응답이 유실됐을 때 재요청이 실제로 나가는지를 이 표로 고정한다.</p>
 */
@DisplayName("채팅 세션 요청 타임아웃 판정")
class ChatSessionTimeoutLogicTest {

	private static final int MAX = 3;

	@Nested
	@DisplayName("기다리는 중이 아니면")
	class NotPending {

		@Test
		@DisplayName("이미 응답을 받았으면 아무것도 하지 않는다")
		void answeredAlready() {
			assertEquals(Action.NONE, ChatSessionTimeoutLogic.decide(false, 0, MAX, true));
		}

		@Test
		@DisplayName("기다리지 않는다면 한도·연결 상태와 무관하다")
		void pendingWinsOverEverything() {
			assertEquals(Action.NONE, ChatSessionTimeoutLogic.decide(false, MAX, MAX, false));
			assertEquals(Action.NONE, ChatSessionTimeoutLogic.decide(false, 0, MAX, false));
		}
	}

	@Nested
	@DisplayName("기다리는 중이고 한도가 남았으면")
	class Pending {

		@Test
		@DisplayName("연결이 살아 있으면 재요청한다")
		void retriesWhileConnected() {
			assertEquals(Action.RETRY, ChatSessionTimeoutLogic.decide(true, 0, MAX, true));
			assertEquals(Action.RETRY, ChatSessionTimeoutLogic.decide(true, MAX - 1, MAX, true));
		}

		@Test
		@DisplayName("연결이 끊겼으면 재요청 없이 기다림만 푼다")
		void releasesWhileDisconnected() {
			assertEquals(Action.RELEASE, ChatSessionTimeoutLogic.decide(true, 0, MAX, false));
			assertEquals(Action.RELEASE, ChatSessionTimeoutLogic.decide(true, MAX - 1, MAX, false));
		}
	}

	@Nested
	@DisplayName("재시도 한도")
	class Limit {

		@Test
		@DisplayName("한도에 닿으면 연결과 무관하게 포기한다")
		void givesUpAtLimit() {
			assertEquals(Action.GIVE_UP, ChatSessionTimeoutLogic.decide(true, MAX, MAX, true));
			assertEquals(Action.GIVE_UP, ChatSessionTimeoutLogic.decide(true, MAX, MAX, false));
		}

		@Test
		@DisplayName("한도를 넘겨도 포기한다")
		void givesUpBeyondLimit() {
			assertEquals(Action.GIVE_UP, ChatSessionTimeoutLogic.decide(true, MAX + 5, MAX, true));
		}

		@Test
		@DisplayName("한도가 0 이면 첫 타임아웃에 바로 포기한다")
		void zeroLimitNeverRetries() {
			assertEquals(Action.GIVE_UP, ChatSessionTimeoutLogic.decide(true, 0, 0, true));
		}
	}
}
