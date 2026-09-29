package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.chat.model.ImageAttachmentItem;

/**
 * DC-2388 — 대기열 자동 전송은 항목에 담긴 이미지만 보내고, 입력창에 첨부해 둔 이미지는 다음 입력을 위해 남긴다.
 */
@DisplayName("대기열 자동 전송 — 보낼 이미지와 입력창 첨부 이미지")
class QueuedFlushImagesTest {

	private static ImageAttachmentItem image(String name) {
		return new ImageAttachmentItem("AA==", "image/png", name);
	}

	private static List<String> names(List<ImageAttachmentItem> images) {
		List<String> names = new ArrayList<>();
		for (ImageAttachmentItem img : images) {
			names.add(img.getDisplayName());
		}
		return names;
	}

	private static PendingImageList draftWith(String... names) {
		PendingImageList draft = new PendingImageList();
		for (String name : names) {
			draft.add(image(name));
		}
		return draft;
	}

	@Test
	@DisplayName("이미지가 있는 항목을 자동 전송하면 항목 이미지만 보내고 입력창 첨부 이미지는 남는다")
	void flushWithImagesKeepsDraft() {
		PendingImageList draft = draftWith("draft");
		QueuedChatMessage flushed = new QueuedChatMessage(1, "q", Arrays.asList(image("queued")));

		List<ImageAttachmentItem> sent = QueuedChatMessage.imagesToSend(flushed, draft);

		assertEquals(Arrays.asList("queued"), names(sent));
		assertEquals(Arrays.asList("draft"), names(draft.snapshot()));
	}

	@Test
	@DisplayName("이미지가 없는 항목을 자동 전송하면 이미지 없이 보내고 입력창 첨부 이미지는 남는다")
	void flushWithoutImagesKeepsDraft() {
		PendingImageList draft = draftWith("draft");
		QueuedChatMessage flushed = new QueuedChatMessage(1, "q", Collections.emptyList());

		List<ImageAttachmentItem> sent = QueuedChatMessage.imagesToSend(flushed, draft);

		assertTrue(sent.isEmpty());
		assertEquals(Arrays.asList("draft"), names(draft.snapshot()));
	}

	@Test
	@DisplayName("보낸 이미지 목록을 바꿔도 대기열 항목의 이미지는 바뀌지 않는다")
	void sentListIsIndependentOfQueuedItem() {
		QueuedChatMessage flushed = new QueuedChatMessage(1, "q", new ArrayList<>(Arrays.asList(image("queued"))));

		QueuedChatMessage.imagesToSend(flushed, draftWith()).clear();

		assertEquals(Arrays.asList("queued"), names(flushed.images));
	}

	@Test
	@DisplayName("일반 전송은 입력창 첨부 이미지를 모두 꺼내 보낸다")
	void normalSendTakesDraft() {
		PendingImageList draft = draftWith("a", "b");

		List<ImageAttachmentItem> sent = QueuedChatMessage.imagesToSend(null, draft);

		assertEquals(Arrays.asList("a", "b"), names(sent));
		assertTrue(draft.snapshot().isEmpty());
	}

	@Test
	@DisplayName("자동 전송 항목은 같은 id 로 한 번만 가져간다 — 다른 id·일반 전송은 가져가지 못한다")
	void claimMatchesIdOnce() {
		QueuedChatMessage flushed = new QueuedChatMessage(7, "q", Collections.emptyList());
		AtomicReference<QueuedChatMessage> slot = new AtomicReference<>(flushed);

		assertNull(QueuedChatMessage.claimFlushed(slot, QueuedChatMessage.NO_QUEUED_ID));
		assertNull(QueuedChatMessage.claimFlushed(slot, 8));
		assertSame(flushed, QueuedChatMessage.claimFlushed(slot, 7));
		assertNull(QueuedChatMessage.claimFlushed(slot, 7));
		assertNull(slot.get());
	}

	@Test
	@DisplayName("전송 직전에 막힌 자동 전송 항목은 텍스트·이미지 그대로 대기열 맨 앞으로 돌아온다")
	void blockedItemReturnsToFront() {
		QueuedChatMessage blocked = new QueuedChatMessage(1, "a", Arrays.asList(image("queued")));
		List<QueuedChatMessage> queue = new ArrayList<>(Arrays.asList(
			new QueuedChatMessage(2, "b", Collections.emptyList())));

		QueuedChatMessage.requeueFront(queue, blocked);

		assertEquals(2, queue.size());
		assertSame(blocked, queue.get(0));
		assertEquals("a", queue.get(0).wire);
		assertEquals(Arrays.asList("queued"), names(queue.get(0).images));
		assertEquals("b", queue.get(1).wire);
	}

	@Test
	@DisplayName("대기열이 비어 있어도 막힌 항목이 돌아온다")
	void blockedItemReturnsToEmptyQueue() {
		QueuedChatMessage blocked = new QueuedChatMessage(1, "a", Collections.emptyList());
		List<QueuedChatMessage> queue = new ArrayList<>();

		QueuedChatMessage.requeueFront(queue, blocked);

		assertEquals(Collections.singletonList(blocked), queue);
	}
}
