package com.skax.davis.ui.preference;

/**
 * Runtime 포트와 포트 모드(자동·고정)를 판정한다.
 *
 * <ul>
 *   <li>시스템 속성(-Ddavis.runtime.port)·환경 변수(DAVIS_RUNTIME_PORT)로 지정하면 고정이다.</li>
 *   <li>저장된 모드가 fixed 면 저장된 포트(키가 없으면 기본값 8000)로 고정한다. 기본값과 같은 8000 은
 *       저장소에 키가 남지 않으므로 숫자만으로는 명시 여부를 알 수 없다 — 그래서 모드를 따로 저장한다.</li>
 *   <li>저장된 모드가 auto 면 선호 포트 8000 으로 자동 선택한다. 저장된 포트는 보지 않는다.</li>
 *   <li>모드가 없는 기존 설정은 포트 키가 저장돼 있으면 사용자가 넣은 값으로 보고 고정, 없으면 자동이다.</li>
 *   <li>숫자가 아니거나 범위를 벗어난 값은 자동 8000 으로 처리한다(이전 동작과 같은 기본값).</li>
 * </ul>
 *
 * <p>Eclipse 플랫폼에 의존하지 않는 순수 판정이다. 값 읽기는 {@link DavisPreferenceUtil} 이 한다.</p>
 */
public final class RuntimePortSetting {

	public static final int DEFAULT_PORT = 8000;
	public static final String MODE_AUTO = "auto";
	public static final String MODE_FIXED = "fixed";

	private final int port;
	private final boolean fixed;
	private final String source;

	private RuntimePortSetting(int port, boolean fixed, String source) {
		this.port = port;
		this.fixed = fixed;
		this.source = source;
	}

	/**
	 * @param sysProp    -Ddavis.runtime.port 값 (없으면 null)
	 * @param env        DAVIS_RUNTIME_PORT 값 (없으면 null)
	 * @param storedMode 저장된 포트 모드 (없으면 null)
	 * @param storedPort 저장소에 실제로 저장된 포트 값 — 기본값으로 돌아간 경우 null
	 */
	public static RuntimePortSetting resolve(String sysProp, String env, String storedMode, String storedPort) {
		if (!isBlank(sysProp)) {
			return fixed(sysProp, "system property");
		}
		if (!isBlank(env)) {
			return fixed(env, "environment variable");
		}
		if (MODE_FIXED.equals(storedMode)) {
			return isBlank(storedPort) ? new RuntimePortSetting(DEFAULT_PORT, true, "preference")
					: fixed(storedPort, "preference");
		}
		if (MODE_AUTO.equals(storedMode) || isBlank(storedPort)) {
			return new RuntimePortSetting(DEFAULT_PORT, false, "default");
		}
		return fixed(storedPort, "preference (migrated)");
	}

	private static RuntimePortSetting fixed(String value, String source) {
		try {
			int port = Integer.parseInt(value.trim());
			if (port > 0 && port <= 65535) {
				return new RuntimePortSetting(port, true, source);
			}
		} catch (NumberFormatException e) {
			// 아래에서 기본값으로 처리
		}
		return new RuntimePortSetting(DEFAULT_PORT, false, "invalid " + source + " '" + value + "'");
	}

	private static boolean isBlank(String s) {
		return s == null || s.isBlank();
	}

	public int getPort() {
		return port;
	}

	public boolean isFixed() {
		return fixed;
	}

	/** 판정 근거 (로그용). */
	public String getSource() {
		return source;
	}
}
