package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.chat.view.TurnLimitNoticePolicy.Kind;
import com.skax.davis.ui.chat.view.TurnLimitNoticePolicy.Notice;

/** 턴 한도 안내 판정 — VSCode 와 같은 규칙(도달 유지·임박 1회·상향 시 해제). */
class TurnLimitNoticePolicyTest {

	@Test
	@DisplayName("한도에서 멀면 안내가 없다")
	void farFromLimit_noNotice() {
		assertNull(new TurnLimitNoticePolicy().apply(3, 50));
	}

	@Test
	@DisplayName("turnUsage 가 없거나 한도가 0 이면 안내가 없다")
	void missingOrUnlimited_noNotice() {
		TurnLimitNoticePolicy policy = new TurnLimitNoticePolicy();
		assertNull(policy.apply(null, null));
		assertNull(policy.apply(49, 0));
		assertNull(policy.apply(49, null));
	}

	@Test
	@DisplayName("0.9 이상이면 임박을 한 번만 띄우고 다음 턴에는 내린다")
	void near_onceOnly() {
		TurnLimitNoticePolicy policy = new TurnLimitNoticePolicy();
		assertNull(policy.apply(44, 50));
		Notice near = policy.apply(45, 50);
		assertNotNull(near);
		assertEquals(Kind.NEAR, near.kind);
		assertEquals("이 대화의 턴이 45/50 입니다. 곧 새 채팅이 필요합니다.", near.text());
		assertEquals("near", near.kindName());
		assertNull(policy.apply(46, 50));
		assertNull(policy.apply(49, 50));
	}

	@Test
	@DisplayName("도달은 같은 값이 다시 와도 유지된다")
	void reached_persists() {
		TurnLimitNoticePolicy policy = new TurnLimitNoticePolicy();
		policy.apply(49, 50);
		Notice reached = policy.apply(50, 50);
		assertNotNull(reached);
		assertEquals(Kind.REACHED, reached.kind);
		assertEquals("이 대화는 턴 한도(50)에 도달했습니다. 새 채팅을 시작해주세요.", reached.text());
		assertEquals("reached", reached.kindName());
		assertEquals(Kind.REACHED, policy.apply(50, 50).kind);
	}

	@Test
	@DisplayName("한도 상향으로 도달이 풀리면 안내를 내리고 임박이 다시 한 번 뜬다")
	void raisedLimit_clearsAndRearmsNear() {
		TurnLimitNoticePolicy policy = new TurnLimitNoticePolicy();
		assertEquals(Kind.NEAR, policy.apply(45, 50).kind);
		assertEquals(Kind.REACHED, policy.apply(50, 50).kind);
		assertNull(policy.apply(51, 100));
		assertEquals(Kind.NEAR, policy.apply(90, 100).kind);
	}

	@Test
	@DisplayName("도달 뒤 바로 임박 구간으로 상향되면 임박이 다시 뜬다")
	void reachedThenNear_showsNearAgain() {
		TurnLimitNoticePolicy policy = new TurnLimitNoticePolicy();
		policy.apply(45, 50);
		policy.apply(50, 50);
		Notice near = policy.apply(51, 55);
		assertNotNull(near);
		assertEquals(Kind.NEAR, near.kind);
	}

	@Test
	@DisplayName("도달 뒤 turnUsage 가 빠지면(무제한) 안내를 내린다")
	void reachedThenMissing_clears() {
		TurnLimitNoticePolicy policy = new TurnLimitNoticePolicy();
		policy.apply(50, 50);
		assertNull(policy.apply(null, null));
	}

	@Test
	@DisplayName("reset 뒤에는 임박이 다시 한 번 뜬다 (새 채팅·이력 열기)")
	void reset_rearmsNear() {
		TurnLimitNoticePolicy policy = new TurnLimitNoticePolicy();
		assertEquals(Kind.NEAR, policy.apply(45, 50).kind);
		assertNull(policy.apply(46, 50));
		policy.reset();
		assertEquals(Kind.NEAR, policy.apply(45, 50).kind);
	}
}
