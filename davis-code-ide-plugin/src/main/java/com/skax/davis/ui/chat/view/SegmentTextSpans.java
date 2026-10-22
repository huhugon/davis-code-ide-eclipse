package com.skax.davis.ui.chat.view;

import java.util.ArrayList;
import java.util.List;

/**
 * DC-3038: 답변 누적 버퍼 안에서 text segment(말풍선) 별 구간을 도착 순서대로 기록한다.
 *
 * <p>런타임은 같은 턴 안에서 모델을 다시 불러(스트리밍 도중 실패 재시도·도구 호출 형식 오류 재요청)
 * 앞 호출의 출력을 대체하면 그 segment 를 {@code text_retract} 로 철회한다. 화면의 말풍선만 지우면
 * 누적 버퍼(외부 플러그인 결과·확정 커서 계산의 근거)에 철회된 답이 남으므로, 같은 구간을 버퍼에서도
 * 걷어낼 수 있게 구간을 기록해 둔다.</p>
 *
 * <p>segmentId 는 스트림마다 1부터 다시 매겨진다 — HIL 재개 스트림은 같은 버퍼에 이어 쓰지만 번호가
 * 재개 전 스트림과 겹친다. 그래서 구간을 스트림 세대({@link #beginStream()})로 나눠 기록하고, 철회는
 * 현재 세대 구간만 대상으로 한다. 세대가 다르면 버퍼에서 바로 이어져도(증분 렌더 모드의 도구 경계는
 * 버퍼에 아무것도 붙이지 않는다) 한 구간으로 합치지 않는다.</p>
 *
 * <p>현재 세대 안에서는 같은 segmentId 의 가장 최근 구간이 대상이다 — 화면의 철회 대상(같은 번호 래퍼
 * 중 마지막)과 같은 규칙이다. 버퍼 끝에 바로 이어지지 않은 텍스트는 새 구간으로 센다.</p>
 *
 * <p>기록은 버퍼 객체에 묶인다. 버퍼가 새 객체로 바뀌면(스트림 시작의 clearCurrentAiMessage 등)
 * 다음 기록에서 이전 구간을 버리고, 다른 버퍼로 철회를 요청하면 아무것도 하지 않는다.</p>
 */
public final class SegmentTextSpans {

	/** 버퍼 [start, end) 가 generation 세대 스트림의 segmentId 텍스트. */
	private static final class Span {
		final int generation;
		final int segmentId;
		int start;
		int end;

		Span(int generation, int segmentId, int start, int end) {
			this.generation = generation;
			this.segmentId = segmentId;
			this.start = start;
			this.end = end;
		}
	}

	private final List<Span> spans = new ArrayList<>();
	private StringBuilder owner;
	private int generation;

	/** 새 스트림 시작(HIL 재개 포함) — 이후 기록은 새 세대다. segmentId 가 1부터 다시 매겨진다. */
	public synchronized void beginStream() {
		generation++;
	}

	/**
	 * 버퍼 [start, end) 에 segmentId 텍스트가 붙었다.
	 *
	 * @param buffer    텍스트가 붙은 누적 버퍼
	 * @param segmentId 렌더에 쓴 segment. null(구버전 런타임)이면 기록하지 않는다 — 철회도 오지 않는다.
	 */
	public synchronized void recordAppend(StringBuilder buffer, Integer segmentId, int start, int end) {
		if (buffer != owner) {
			spans.clear();
			owner = buffer;
		}
		if (segmentId == null || end <= start) {
			return;
		}
		Span last = spans.isEmpty() ? null : spans.get(spans.size() - 1);
		if (last != null && last.generation == generation
				&& last.segmentId == segmentId.intValue() && last.end == start) {
			last.end = end;
		} else {
			spans.add(new Span(generation, segmentId.intValue(), start, end));
		}
	}

	/**
	 * 현재 세대에서 segmentId 의 가장 최근 구간을 버퍼에서 잘라낸다. 뒤의 구간은 잘라낸 길이만큼 당긴다.
	 *
	 * @return 잘라낸 구간 {start, end} (잘라내기 전 좌표). 맞는 구간이 없으면 null.
	 */
	public synchronized int[] retract(StringBuilder buffer, int segmentId) {
		if (buffer == null || buffer != owner) {
			return null;
		}
		for (int i = spans.size() - 1; i >= 0; i--) {
			Span span = spans.get(i);
			if (span.generation != generation || span.segmentId != segmentId) {
				continue;
			}
			int start = Math.min(span.start, buffer.length());
			int end = Math.min(span.end, buffer.length());
			buffer.delete(start, end);
			spans.remove(i);
			int removed = end - start;
			for (int j = i; j < spans.size(); j++) {
				spans.get(j).start -= removed;
				spans.get(j).end -= removed;
			}
			return new int[] { start, end };
		}
		return null;
	}

	/** 잘라낸 구간({@link #retract} 반환값)만큼 버퍼 위치(확정 커서 등)를 옮긴다. 구간 안이면 구간 시작으로. */
	public static int shiftPosition(int position, int[] removed) {
		if (removed == null || position <= removed[0]) {
			return position;
		}
		if (position >= removed[1]) {
			return position - (removed[1] - removed[0]);
		}
		return removed[0];
	}
}
