package com.skax.davis.ui.chat.view;

import java.util.List;

import com.skax.davis.ui.chat.model.ImageAttachmentItem;

/**
 * 응답 중 입력 대기열 항목 (불변). 순수 로직 — static 로거 금지(AGENTS.md 함정 11).
 *
 * <p>턴 도중 입력(ADR-071)으로 즉시 전송된 항목은 {@code midTurnReqId} 를 가지며, Runtime 이 접수하면
 * {@code delivered} 가 된다. 서버 큐는 종단 턴 종료 때 버려지므로 그때 {@link #resetMidTurnState}.</p>
 */
final class QueuedChatMessage {
	final int id;
	final String wire;
	final List<ImageAttachmentItem> images;
	/** 즉시 전송한 요청 id. 미전송이면 null. */
	final String midTurnReqId;
	final boolean delivered;

	QueuedChatMessage(int id, String wire, List<ImageAttachmentItem> images) {
		this(id, wire, images, null, false);
	}

	private QueuedChatMessage(int id, String wire, List<ImageAttachmentItem> images,
			String midTurnReqId, boolean delivered) {
		this.id = id;
		this.wire = wire;
		this.images = images;
		this.midTurnReqId = midTurnReqId;
		this.delivered = delivered;
	}

	QueuedChatMessage withMidTurnReqId(String reqId) {
		return new QueuedChatMessage(id, wire, images, reqId, delivered);
	}

	QueuedChatMessage asDelivered() {
		return new QueuedChatMessage(id, wire, images, midTurnReqId, true);
	}

	/** 서버로 즉시 전송된 항목 — 서버 큐에서 뺄 수 없다. */
	boolean isSentMidTurn() {
		return midTurnReqId != null;
	}

	QueuedChatMessage withoutMidTurnState() {
		return new QueuedChatMessage(id, wire, images, null, false);
	}

	/** 목록 전체의 즉시 전송·전달됨 상태를 제자리에서 초기화한다(항목은 새 인스턴스로 교체). */
	static void resetMidTurnState(List<QueuedChatMessage> queue) {
		for (int i = 0; i < queue.size(); i++) {
			QueuedChatMessage q = queue.get(i);
			if (q.isSentMidTurn() || q.delivered) {
				queue.set(i, q.withoutMidTurnState());
			}
		}
	}
}
