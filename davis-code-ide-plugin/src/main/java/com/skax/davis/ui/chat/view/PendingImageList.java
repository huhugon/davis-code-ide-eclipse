package com.skax.davis.ui.chat.view;

import java.util.ArrayList;
import java.util.List;

import com.skax.davis.ui.chat.model.ImageAttachmentItem;

/**
 * 입력창에 첨부한 이미지 목록. 순수 로직 — static 로거 금지(AGENTS.md 함정 11).
 *
 * <p>UI 스레드(붙여넣기·삭제·전송·대기열 추가)와 WebSocket 리더 스레드(턴 종료 뒤 대기열 자동 전송·복원)가
 * 함께 바꾼다. 모든 연산은 목록 자체를 락으로 잡고, 확인과 변경·복사와 비우기를 한 락 안에서 한다.
 * 락 안에서는 목록만 다룬다 — 브라우저·UI 호출(syncExec)은 호출자가 락 밖에서 한다(교착 방지).</p>
 */
final class PendingImageList {
	private final List<ImageAttachmentItem> items;

	PendingImageList() {
		this(new ArrayList<>());
	}

	/** 시험용 — 락은 전달한 목록 자체에 건다. */
	PendingImageList(List<ImageAttachmentItem> backing) {
		this.items = backing;
	}

	void add(ImageAttachmentItem image) {
		synchronized (items) {
			items.add(image);
		}
	}

	void addAll(List<ImageAttachmentItem> images) {
		synchronized (items) {
			items.addAll(images);
		}
	}

	/** 범위 안이면 지우고 true. 범위 확인과 삭제를 한 락 안에서 한다. */
	boolean removeAt(int index) {
		synchronized (items) {
			if (index < 0 || index >= items.size()) {
				return false;
			}
			items.remove(index);
			return true;
		}
	}

	/** 전부 꺼내고 비운다 — 그 사이 추가된 이미지가 꺼내지지 않은 채 지워지지 않는다. */
	List<ImageAttachmentItem> takeAll() {
		synchronized (items) {
			List<ImageAttachmentItem> taken = new ArrayList<>(items);
			items.clear();
			return taken;
		}
	}

	/**
	 * 목록을 주어진 이미지로 바꾼다(교체 전 목록은 버린다). 교체 도중 다른 스레드가 추가하려는 이미지는
	 * 락을 기다렸다가 교체가 끝난 뒤에 들어가므로, 비우기와 채우기 사이에 끼어 지워지지 않는다.
	 */
	void replaceWith(List<ImageAttachmentItem> images) {
		synchronized (items) {
			items.clear();
			items.addAll(images);
		}
	}

	/** 락 안에서 뜬 복사본. 원본과 독립이라 락 없이 순회해도 된다. */
	List<ImageAttachmentItem> snapshot() {
		synchronized (items) {
			return new ArrayList<>(items);
		}
	}
}
