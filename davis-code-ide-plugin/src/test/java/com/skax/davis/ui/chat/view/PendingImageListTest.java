package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import com.skax.davis.ui.chat.model.ImageAttachmentItem;

/**
 * DC-2383 — 첨부 이미지 목록은 UI 스레드(붙여넣기·삭제·전송)와 WebSocket 리더 스레드(턴 종료 뒤 대기열
 * 자동 전송·복원)가 함께 바꾼다. 확인과 변경 사이에 다른 스레드가 끼어들면 이미지가 사라지거나 예외가 난다.
 *
 * <p>경합을 확률에 맡기지 않으려고, 목록이 확인·복사·비우기를 하는 순간 다른 스레드에서 변경을 시작하고
 * 그 변경이 끝나기를 잠시 기다린다. 락이 없으면 변경이 먼저 끝나 결과가 틀어지고, 락이 있으면 변경은
 * 현재 작업이 끝날 때까지 기다린다.</p>
 */
@DisplayName("PendingImageList — 첨부 이미지 목록 동시 변경")
class PendingImageListTest {

	/** 다른 스레드의 변경이 끝나기를 기다리는 시간. 락에 막혔는지 판정하는 데만 쓴다. */
	private static final long BLOCKED_WAIT_MS = 200;
	private static final long FINISH_WAIT_MS = 5000;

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

	/** size()(값을 읽은 직후)·toArray()·clear() 중 처음 불린 곳에서 한 번 콜백을 부르는 목록. */
	private static final class HookedList extends ArrayList<ImageAttachmentItem> {
		private static final long serialVersionUID = 1L;
		private transient Runnable hook;

		HookedList(ImageAttachmentItem... initial) {
			super(Arrays.asList(initial));
		}

		void arm(Runnable onFirstAccess) {
			this.hook = onFirstAccess;
		}

		private void fire() {
			Runnable h = hook;
			hook = null;
			if (h != null) {
				h.run();
			}
		}

		@Override
		public int size() {
			// 범위 확인은 크기를 읽은 뒤 삭제한다 — 크기를 읽은 직후가 경합 지점이다.
			int size = super.size();
			fire();
			return size;
		}

		@Override
		public Object[] toArray() {
			fire();
			return super.toArray();
		}

		@Override
		public void clear() {
			fire();
			super.clear();
		}
	}

	/** 다른 스레드가 목록의 락을 잡고 변경하게 하고, 끝나기를 잠시 기다린다. */
	private static Runnable concurrentChange(List<ImageAttachmentItem> backing,
			Consumer<List<ImageAttachmentItem>> change, Thread[] holder) {
		return () -> {
			Thread t = new Thread(() -> {
				synchronized (backing) {
					change.accept(backing);
				}
			}, "image-list-mutator");
			holder[0] = t;
			t.start();
			try {
				t.join(BLOCKED_WAIT_MS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		};
	}

	private static void awaitFinished(Thread[] holder) throws InterruptedException {
		assertNotNull(holder[0], "동시 변경이 시작되지 않았다 — 시험이 경합 지점을 거치지 않았다");
		holder[0].join(FINISH_WAIT_MS);
		assertFalse(holder[0].isAlive(), "동시 변경이 끝나지 않았다");
	}

	@Test
	@Timeout(10)
	@DisplayName("삭제는 범위 확인과 삭제를 한 번에 한다 — 확인 직후 목록이 비어도 예외가 나지 않는다")
	void removeAtSurvivesConcurrentClear() throws InterruptedException {
		HookedList backing = new HookedList(image("a"), image("b"));
		PendingImageList list = new PendingImageList(backing);
		Thread[] mutator = new Thread[1];
		backing.arm(concurrentChange(backing, List::clear, mutator));

		assertTrue(list.removeAt(1));

		awaitFinished(mutator);
		assertTrue(list.snapshot().isEmpty());
	}

	@Test
	@Timeout(10)
	@DisplayName("자동 전송의 이미지 교체 중 붙여넣은 이미지는 사라지지 않는다")
	void replaceKeepsImageAddedConcurrently() throws InterruptedException {
		HookedList backing = new HookedList(image("old"));
		PendingImageList list = new PendingImageList(backing);
		Thread[] mutator = new Thread[1];
		backing.arm(concurrentChange(backing, l -> l.add(image("pasted")), mutator));

		list.replaceWith(Arrays.asList(image("queued")));

		awaitFinished(mutator);
		assertEquals(Arrays.asList("queued", "pasted"), names(list.snapshot()));
	}

	@Test
	@Timeout(10)
	@DisplayName("전송·대기열 추가의 이미지 꺼내기 중 붙여넣은 이미지는 다음 전송을 위해 남는다")
	void takeAllKeepsImageAddedConcurrently() throws InterruptedException {
		HookedList backing = new HookedList(image("a"));
		PendingImageList list = new PendingImageList(backing);
		Thread[] mutator = new Thread[1];
		backing.arm(concurrentChange(backing, l -> l.add(image("pasted")), mutator));

		List<ImageAttachmentItem> taken = list.takeAll();

		assertEquals(Arrays.asList("a"), names(taken));
		awaitFinished(mutator);
		assertEquals(Arrays.asList("pasted"), names(list.snapshot()));
	}

	@Test
	@DisplayName("복사본은 원본과 독립이다 — 복사본을 바꿔도 목록은 그대로다")
	void snapshotIsIndependent() {
		PendingImageList list = new PendingImageList();
		list.add(image("a"));

		List<ImageAttachmentItem> copy = list.snapshot();
		copy.clear();

		assertEquals(Arrays.asList("a"), names(list.snapshot()));
		assertFalse(list.removeAt(5));
		assertFalse(list.removeAt(-1));
	}
}
