package com.skax.davis.ui.chat.view;

/**
 * 대화 턴 한도 안내 판정 — VSCode ChatContext 와 같은 규칙이다.
 *
 * <p>도달(turnCount ≥ maxTurns)은 올 때마다 다시 띄우고, 임박(비율 ≥ 0.9)은 채팅당 한 번만 띄운다.
 * 한도 상향으로 도달·임박이 풀리면 임박 플래그를 되돌린다. turnUsage 가 없으면(무제한·구버전 런타임)
 * 안내 없음이고 플래그도 되돌린다. 채팅 단위 상태라 새 채팅·이력 열기에서 {@link #reset()} 한다.
 * 컨텍스트 경고의 래치와는 별개다.
 */
public final class TurnLimitNoticePolicy {

	public static final double NEAR_RATIO = 0.9;

	public enum Kind {
		NEAR, REACHED
	}

	public static final class Notice {
		public final Kind kind;
		public final int turnCount;
		public final int maxTurns;

		Notice(Kind kind, int turnCount, int maxTurns) {
			this.kind = kind;
			this.turnCount = turnCount;
			this.maxTurns = maxTurns;
		}

		public String text() {
			return kind == Kind.REACHED
				? "이 대화는 턴 한도(" + maxTurns + ")에 도달했습니다. 새 채팅을 시작해주세요."
				: "이 대화의 턴이 " + turnCount + "/" + maxTurns + " 입니다. 곧 새 채팅이 필요합니다.";
		}

		/** JS 로 넘기는 종류 표식. */
		public String kindName() {
			return kind == Kind.REACHED ? "reached" : "near";
		}
	}

	private boolean nearShown;

	/** 종단 stream_end 마다 부른다. 돌려주는 값이 null 이면 안내를 내린다. */
	public synchronized Notice apply(Integer turnCount, Integer maxTurns) {
		if (turnCount == null || maxTurns == null || maxTurns <= 0) {
			nearShown = false;
			return null;
		}
		if (turnCount >= maxTurns) {
			nearShown = false;
			return new Notice(Kind.REACHED, turnCount, maxTurns);
		}
		if ((double) turnCount / maxTurns >= NEAR_RATIO) {
			if (nearShown) {
				return null;
			}
			nearShown = true;
			return new Notice(Kind.NEAR, turnCount, maxTurns);
		}
		nearShown = false;
		return null;
	}

	/** 새 채팅·이력 열기 — 임박 플래그를 되돌린다. */
	public synchronized void reset() {
		nearShown = false;
	}
}
