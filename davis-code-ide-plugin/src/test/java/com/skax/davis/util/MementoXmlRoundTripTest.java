package com.skax.davis.util;

import static org.junit.jupiter.api.Assertions.*;

import java.io.StringReader;
import java.io.StringWriter;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

/**
 * DC-1600 재현 테스트 — 워크벤치 memento 저장이 실패하는 조건을 고정한다.
 *
 * <p>증상: 코드를 대량 붙여넣은 뒤 IDE 를 재시작하면 채팅 전송이 되지 않고,
 * 재시작·재설치로 복구되지 않으며 워크스페이스 상태 파일을 지워야만 복구됐다.</p>
 *
 * <p>원인: {@code ChatView.saveState()} 가 최근 입력 메시지를 memento 에 넣고,
 * 이것이 {@code workbench.xml} 로 직렬화된다. 붙여넣은 코드에 XML 1.0 이 허용하지 않는
 * 제어문자가 섞이면 <b>저장 자체가 예외로 실패</b>한다. {@code workbench.xml} 은 모든 뷰의
 * 상태를 한 DOM 에 모아 한 번에 쓰므로, 문자열 하나가 워크벤치 전체 저장을 무너뜨린다.</p>
 *
 * <p>테스트 환경 주의 — 이 레포의 테스트는 maven-surefire 로 OSGi 밖 plain JVM 에서 돈다
 * (davis-code-ide-plugin/pom.xml). 따라서 Eclipse {@code XMLMemento} 를 직접 쓸 수 없다.
 * 대신 {@code XMLMemento} 가 내부적으로 사용하는 것과 같은 스택(javax.xml DOM +
 * Transformer → DocumentBuilder)으로 저장·복원 왕복을 재현한다.</p>
 *
 * <p><b>JDK 별로 실패 지점이 다르다.</b> 같은 입력이 JDK 21 에서는 저장(Transformer)
 * 단계에서 예외로 끊기고, CI 의 JDK 17 에서는 저장이 통과한 뒤 복원 단계에서 깨진다.
 * 그러므로 "저장이 예외를 던진다" 같은 구현 세부에 기대어 단정하면 안 된다 — 실제로
 * 그렇게 작성했다가 로컬(21) 통과·CI(17) 실패를 겪었다. 이 테스트가 고정하는 불변식은
 * <b>가드를 거치지 않은 제어문자는 저장·복원 왕복을 온전히 통과하지 못한다</b> 하나이며,
 * 어느 단계에서 끊기는지는 묻지 않는다.</p>
 */
class MementoXmlRoundTripTest {

	private static final String KEY = "recentRequestMessage_0";

	/**
	 * Java 컴파일러는 소스의 {@code \}{@code uXXXX} 를 토큰화 이전에 치환하므로
	 * 제어문자를 리터럴로 쓰지 않고 런타임에 만든다.
	 */
	private static String ch(int codePoint) {
		return String.valueOf((char) codePoint);
	}

	/** memento 저장 상당 — 실패 시 TransformerException 을 던진다. */
	private static String saveToXml(String value) throws Exception {
		DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
		Document doc = builder.newDocument();
		Element root = doc.createElement("view");
		root.setAttribute(KEY, value);
		doc.appendChild(root);

		StringWriter writer = new StringWriter();
		Transformer transformer = TransformerFactory.newInstance().newTransformer();
		transformer.transform(new DOMSource(doc), new StreamResult(writer));
		return writer.toString();
	}

	/** memento 복원 상당. */
	private static String readBack(String xml) throws Exception {
		DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
		Document doc = builder.parse(new InputSource(new StringReader(xml)));
		return doc.getDocumentElement().getAttribute(KEY);
	}

	// === 재현: 가드가 없으면 왕복이 깨진다 ===

	/** 저장·복원 왕복을 온전히 통과했는지와, 통과하지 못했다면 어느 단계에서 끊겼는지. */
	private static String roundTripOutcome(String value) {
		String xml;
		try {
			xml = saveToXml(value);
		} catch (Exception e) {
			return "저장 단계 실패: " + e.getClass().getSimpleName();
		}
		String restored;
		try {
			restored = readBack(xml);
		} catch (Exception e) {
			return "복원 단계 실패: " + e.getClass().getSimpleName();
		}
		return restored.equals(value) ? OK : "복원값 불일치";
	}

	private static final String OK = "왕복 성공";

	/**
	 * 가드를 거치지 않은 제어문자는 workbench.xml 왕복을 통과하지 못한다.
	 * 이것이 DC-1600 의 근본 원인이다.
	 *
	 * <p>끊기는 단계(저장 예외 / 복원 예외 / 값 불일치)는 JDK 구현에 따라 다르므로
	 * 특정하지 않는다 — 클래스 javadoc 참조. 실패 시 어느 단계였는지는 메시지에 남는다.</p>
	 */
	@Test
	public void rawControlChar_doesNotSurviveWorkbenchXmlRoundTrip() {
		int[] controlChars = { 0x01, 0x08, 0x0B, 0x0C, 0x1F };

		for (int cp : controlChars) {
			String pasted = "public void foo() {" + ch(cp) + " int x = 1; }";
			String outcome = roundTripOutcome(pasted);

			assertNotEquals(OK, outcome,
				String.format("U+%04X 는 가드 없이 왕복을 통과하면 안 된다 (관측: %s)", cp, outcome));
		}
	}

	// === 수정 검증: 가드를 거치면 저장·복원이 성립한다 ===

	/** stripXmlIllegalChars 를 거치면 같은 입력이 정상 저장·복원된다. */
	@Test
	public void strippedControlChar_savesAndRestores() throws Exception {
		int[] controlChars = { 0x01, 0x08, 0x0B, 0x0C, 0x1F };

		for (int cp : controlChars) {
			String pasted = "public void foo() {" + ch(cp) + " int x = 1; }";
			String guarded = MementoTextPolicy.stripXmlIllegalChars(pasted);

			String restored = readBack(saveToXml(guarded));

			assertEquals("public void foo() { int x = 1; }", restored,
				String.format("U+%04X 만 제거되고 나머지는 보존돼야 한다", cp));
		}
	}

	/**
	 * 과도 제거 방지 — 코드에 흔한 탭·개행은 XML 이 허용하므로 살아남아야 한다.
	 * 이걸 지우면 최근 메시지가 한 줄로 뭉개진다.
	 */
	@Test
	public void plainCodeWithTabsAndNewlines_survivesRoundTrip() throws Exception {
		String pasted = "public void foo() {\n\tint x = 1;\r\n}";
		String guarded = MementoTextPolicy.stripXmlIllegalChars(pasted);

		assertEquals(pasted, guarded, "탭·개행은 제거 대상이 아니다");
		assertDoesNotThrow(() -> saveToXml(guarded));
	}

	/** 한글·이모지(surrogate pair)도 저장·복원을 통과해야 한다. */
	@Test
	public void multilingualText_survivesRoundTrip() throws Exception {
		String pasted = "주문 처리 로직 고쳐줘 🚀";
		String guarded = MementoTextPolicy.stripXmlIllegalChars(pasted);

		assertEquals(pasted, readBack(saveToXml(guarded)));
	}
}
