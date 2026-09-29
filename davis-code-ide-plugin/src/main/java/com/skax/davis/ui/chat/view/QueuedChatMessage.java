package com.skax.davis.ui.chat.view;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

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

	/**
	 * ack 결과를 요청 id(reqId)가 맞는 항목에 반영한다(항목은 새 인스턴스로 교체). 접수(queued=true)면
	 * 전달됨으로 표시하고, 거부면 즉시 전송 상태를 풀어 로컬 대기로 되돌린다 — 서버 큐에 없으므로 ✕ 로
	 * 지울 수 있어야 하고, 턴 종료 뒤 일반 요청으로 보낸다. 맞는 항목이 없으면 false.
	 */
	static boolean applyMidTurnAck(List<QueuedChatMessage> queue, String reqId, boolean queued) {
		for (int i = 0; i < queue.size(); i++) {
			QueuedChatMessage q = queue.get(i);
			if (q.midTurnReqId != null && q.midTurnReqId.equals(reqId)) {
				queue.set(i, queued ? q.asDelivered() : q.withoutMidTurnState());
				return true;
			}
		}
		return false;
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

	/**
	 * 턴 종료 자동 전송할 선두 항목을 꺼낸다. 비었으면 null. 대기열은 UI 스레드(칩 ✕)와 리더 스레드가 함께
	 * 바꾸므로 비었는지를 꺼내기와 같은 락 안에서 확인한다. 서버 큐는 종단 턴 종료로 버려졌으므로 남은
	 * 항목의 즉시 전송·전달됨 상태도 함께 초기화한다(첫 항목만 재전송되고 나머지가 "전달됨" 으로 남지 않게).
	 */
	static QueuedChatMessage pollForFlush(List<QueuedChatMessage> queue) {
		synchronized (queue) {
			if (queue.isEmpty()) {
				return null;
			}
			resetMidTurnState(queue);
			return queue.remove(0);
		}
	}

	/** 자동 전송이 아닌 일반 전송의 대기열 항목 id. */
	static final int NO_QUEUED_ID = -1;

	/**
	 * 자동 전송 중인 항목을 id 로 가져가고 자리를 비운다. id 가 다르거나 자리가 비었으면 null — 일반 전송이거나
	 * 이미 가져간 항목이다. 자동 전송은 JS 의 슬래시 판정을 거쳐 비동기로 돌아오므로 id 로 짝을 맞춘다.
	 */
	static QueuedChatMessage claimFlushed(AtomicReference<QueuedChatMessage> slot, int id) {
		QueuedChatMessage current = slot.get();
		if (current == null || current.id != id) {
			return null;
		}
		return slot.compareAndSet(current, null) ? current : null;
	}

	/**
	 * 이번 전송에 실을 이미지. 자동 전송이면 대기열 항목의 이미지(복사본)만 보내고 입력창 첨부 목록은 건드리지
	 * 않는다 — 사용자가 다음 입력용으로 첨부해 둔 이미지다. 일반 전송이면 첨부 목록을 전부 꺼낸다.
	 */
	static List<ImageAttachmentItem> imagesToSend(QueuedChatMessage flushed, PendingImageList draft) {
		if (flushed != null) {
			return new ArrayList<>(flushed.images);
		}
		return draft.takeAll();
	}

	/** 자동 전송이 전송 직전에 막혀 항목을 대기열에 되돌렸을 때의 안내. */
	static final String BLOCKED_NOTICE = "채팅 세션이 준비되지 않아 대기 중인 입력을 보내지 못했습니다. 대기열 맨 앞에 되돌렸습니다";

	/**
	 * 전송 직전에 막힌 자동 전송 항목을 대기열 맨 앞에 되돌린다 — 텍스트·이미지를 그대로 가진 항목이다.
	 * 대기열은 리더 스레드도 바꾸므로 락 안에서 넣는다. 다음 자동 전송 조건이 오면 기존 규칙대로 다시 보낸다.
	 */
	static void requeueFront(List<QueuedChatMessage> queue, QueuedChatMessage blocked) {
		synchronized (queue) {
			queue.add(0, blocked);
		}
	}
}
