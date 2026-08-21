package com.skax.davis.util;

/**
 * 워크벤치 메멘토({@code IMemento})에 문자열을 저장하기 전에 적용하는 정책.
 *
 * <p>메멘토는 워크스페이스의 {@code .metadata/.plugins/org.eclipse.ui.workbench/workbench.xml}
 * 로 직렬화돼 다음 실행에서 다시 파싱된다. 따라서 두 가지가 보장돼야 한다.</p>
 *
 * <ul>
 *   <li>XML 1.0 이 허용하지 않는 문자가 섞이지 않을 것 — 섞이면 파일이 깨져 상태 복원이 실패한다.</li>
 *   <li>항목 크기에 상한이 있을 것 — 없으면 코드 대량 붙여넣기 한 번으로 workbench.xml 이
 *       수 MB 로 불어난다.</li>
 * </ul>
 *
 * <p>둘 다 워크스페이스 상태 파일을 직접 지우기 전까지 IDE 재시작·플러그인 재설치로 복구되지
 * 않으므로, 저장 시점에 차단한다.</p>
 *
 * <p>Eclipse Platform 의존 static 필드를 두지 않아 순수 단위 테스트가 가능하다.</p>
 */
public final class MementoTextPolicy {

	/** 항목 하나를 메멘토에 저장할 수 있는 최대 문자 수. */
	public static final int MAX_PERSISTED_CHARS = 4096;

	private MementoTextPolicy() {
	}

	/**
	 * 메멘토에 저장해도 되는 크기인지 판정한다.
	 *
	 * <p>상한 초과분은 잘라 저장하지 않고 저장 자체를 건너뛴다 — 잘린 코드 조각이 다음 세션의
	 * "최근 메시지"로 되살아나 그대로 입력창에 삽입되는 편이 누락보다 나쁘다.</p>
	 *
	 * @param text 검사할 문자열
	 * @return 저장 가능하면 true, null 이거나 상한 초과면 false
	 */
	public static boolean isPersistable(String text) {
		return text != null && text.length() <= MAX_PERSISTED_CHARS;
	}

	/**
	 * XML 1.0 이 허용하지 않는 문자를 제거한다.
	 *
	 * <p>허용 범위(XML 1.0 §2.2 Char): {@code #x9 | #xA | #xD | [#x20-#xD7FF] |
	 * [#xE000-#xFFFD] | [#x10000-#x10FFFF]}. 유효한 surrogate pair 는 하나의 코드포인트로
	 * 취급해 보존하고, 짝이 없는 surrogate 는 제거한다.</p>
	 *
	 * @param text 대상 문자열
	 * @return 금지 문자를 제거한 문자열. 입력이 null 이면 null, 제거할 문자가 없으면 원본 그대로
	 */
	public static String stripXmlIllegalChars(String text) {
		if (text == null) {
			return null;
		}
		final int length = text.length();
		StringBuilder cleaned = null;
		int i = 0;
		while (i < length) {
			int codePoint = text.codePointAt(i);
			int width = Character.charCount(codePoint);
			if (isXmlChar(codePoint)) {
				if (cleaned != null) {
					cleaned.appendCodePoint(codePoint);
				}
			} else if (cleaned == null) {
				// 첫 위반 문자를 만난 시점에만 버퍼를 만든다 (정상 입력은 복사 비용 0).
				cleaned = new StringBuilder(length).append(text, 0, i);
			}
			i += width;
		}
		return cleaned == null ? text : cleaned.toString();
	}

	private static boolean isXmlChar(int codePoint) {
		return codePoint == 0x9
			|| codePoint == 0xA
			|| codePoint == 0xD
			|| (codePoint >= 0x20 && codePoint <= 0xD7FF)
			|| (codePoint >= 0xE000 && codePoint <= 0xFFFD)
			|| (codePoint >= 0x10000 && codePoint <= 0x10FFFF);
	}
}
