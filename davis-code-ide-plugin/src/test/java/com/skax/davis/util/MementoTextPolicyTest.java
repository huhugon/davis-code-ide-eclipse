package com.skax.davis.util;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class MementoTextPolicyTest {

	// === isPersistable ===

	@Test
	public void isPersistable_null() {
		assertFalse(MementoTextPolicy.isPersistable(null));
	}

	@Test
	public void isPersistable_empty() {
		assertTrue(MementoTextPolicy.isPersistable(""));
	}

	@Test
	public void isPersistable_atLimit() {
		assertTrue(MementoTextPolicy.isPersistable("a".repeat(MementoTextPolicy.MAX_PERSISTED_CHARS)));
	}

	@Test
	public void isPersistable_overLimit() {
		assertFalse(MementoTextPolicy.isPersistable("a".repeat(MementoTextPolicy.MAX_PERSISTED_CHARS + 1)));
	}

	/** 코드 대량 붙여넣기 시나리오 — 이 항목이 workbench.xml 로 흘러가면 안 된다. */
	@Test
	public void isPersistable_largeCodePaste() {
		String pasted = "public void foo() { int x = 1; }\n".repeat(5000);
		assertFalse(MementoTextPolicy.isPersistable(pasted));
	}

	// === stripXmlIllegalChars ===

	@Test
	public void strip_null() {
		assertNull(MementoTextPolicy.stripXmlIllegalChars(null));
	}

	@Test
	public void strip_plainTextUnchanged() {
		String text = "안녕하세요 hello world";
		assertSame(text, MementoTextPolicy.stripXmlIllegalChars(text));
	}

	/** \t \n \r 은 XML 1.0 이 허용하므로 보존한다 (멀티라인 프롬프트가 깨지면 안 됨). */
	@Test
	public void strip_keepsTabNewlineCarriageReturn() {
		String text = "line1\n\tline2\r\nline3";
		assertEquals(text, MementoTextPolicy.stripXmlIllegalChars(text));
	}

	/** 레거시 소스에 흔한 form feed(0x0C) 는 XML 1.0 금지 문자다. */
	@Test
	public void strip_removesFormFeed() {
		String dirty = "abc" + (char) 0x0C + "def";
		assertEquals("abcdef", MementoTextPolicy.stripXmlIllegalChars(dirty));
	}

	@Test
	public void strip_removesNulAndC0Controls() {
		String dirty = "a" + (char) 0x00 + "b" + (char) 0x01 + "c"
			+ (char) 0x08 + "d" + (char) 0x0B + "e" + (char) 0x1F + "f";
		assertEquals("abcdef", MementoTextPolicy.stripXmlIllegalChars(dirty));
	}

	@Test
	public void strip_removesFFFEandFFFF() {
		String dirty = "a" + (char) 0xFFFE + (char) 0xFFFF + "b";
		assertEquals("ab", MementoTextPolicy.stripXmlIllegalChars(dirty));
	}

	/** 유효한 surrogate pair(이모지 등)는 하나의 코드포인트로 보존해야 한다. */
	@Test
	public void strip_keepsValidSurrogatePair() {
		String emoji = "start 🚀 end";
		assertEquals(emoji, MementoTextPolicy.stripXmlIllegalChars(emoji));
	}

	/** 짝 없는 surrogate 는 XML 로 직렬화할 수 없으므로 제거한다. */
	@Test
	public void strip_removesLoneSurrogates() {
		assertEquals("ab", MementoTextPolicy.stripXmlIllegalChars("a" + (char) 0xD800 + "b"));
		assertEquals("ab", MementoTextPolicy.stripXmlIllegalChars("a" + (char) 0xDC00 + "b"));
	}

	/** 결과에 금지 문자가 하나도 남지 않아야 한다 (사후 조건). */
	@Test
	public void strip_resultContainsNoIllegalChars() {
		StringBuilder dirty = new StringBuilder();
		for (int cp = 0; cp < 0x100; cp++) {
			dirty.appendCodePoint(cp);
		}
		String cleaned = MementoTextPolicy.stripXmlIllegalChars(dirty.toString());
		cleaned.codePoints().forEach(cp -> assertTrue(
			cp == 0x9 || cp == 0xA || cp == 0xD || (cp >= 0x20 && cp <= 0xD7FF)
				|| (cp >= 0xE000 && cp <= 0xFFFD) || cp >= 0x10000,
			"XML 금지 문자가 남음: 0x" + Integer.toHexString(cp)));
	}
}
