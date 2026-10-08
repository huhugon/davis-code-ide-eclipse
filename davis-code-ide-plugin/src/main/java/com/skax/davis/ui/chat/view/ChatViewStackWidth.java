package com.skax.davis.ui.chat.view;

/**
 * 채팅 뷰 탭 묶음이 처음 놓일 때의 폭 계산.
 *
 * <p>Eclipse 가로 분할 영역의 자식 폭은 containerData 에 든 상대 가중치다. 채팅 묶음이 같은 영역에서
 * {@link #TARGET_SHARE} 몫보다 좁으면 그 몫이 되는 가중치를 돌려주고, 이미 넓으면 그대로 둔다.
 */
public final class ChatViewStackWidth {

	/** 채팅 묶음이 속한 가로 영역에서 차지할 몫. Java·Java EE 퍼스펙티브에서 창 너비의 약 30~35% 다. */
	public static final double TARGET_SHARE = 0.45;

	private ChatViewStackWidth() {
	}

	/**
	 * @param stackWeight  채팅 묶음의 현재 가중치
	 * @param othersWeight 같은 영역에 있는 나머지 자식 가중치의 합
	 * @return 채팅 묶음에 줄 가중치. 넓힐 필요가 없거나 계산할 수 없으면 stackWeight
	 */
	public static double widenedWeight(double stackWeight, double othersWeight) {
		if (othersWeight <= 0) {
			return stackWeight;
		}
		double target = othersWeight * TARGET_SHARE / (1 - TARGET_SHARE);
		return Math.max(stackWeight, target);
	}
}
