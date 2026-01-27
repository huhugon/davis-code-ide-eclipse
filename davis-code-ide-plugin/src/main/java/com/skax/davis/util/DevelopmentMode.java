package com.skax.davis.util;

import org.eclipse.core.runtime.Platform;

/**
 * Platform.inDevelopmentMode() 사용을 일원화하기 위한 싱글톤 클래스
 *
 * <p>getInstance()를 통해 인스턴스를 얻고, isInDevelopmentMode() 메서드를 사용하여 개발 모드 여부를 확인할 수 있습니다.
 * getInstance() 호출 시 자동으로 초기화되므로 별도의 initialize() 호출이 필요하지 않습니다.</p>
 *
 * <p>사용 예시:</p>
 * <pre>
 * // 다른 곳에서 사용
 * if (DevelopmentMode.getInstance().isInDevelopmentMode()) {
 *     // 개발 모드에서만 실행할 코드
 * }
 * </pre>
 */
public class DevelopmentMode {

	/**
	 * 싱글톤 인스턴스
	 */
	private static DevelopmentMode INSTANCE;

	/**
	 * 개발 모드 여부 (캐싱된 값)
	 */
	private boolean inDevelopmentMode;

	/**
	 * 초기화 여부
	 */
	private boolean initialized = false;

	/**
	 * Private 생성자 (싱글톤 패턴)
	 */
	private DevelopmentMode() {
		// 기본값: false
		this.inDevelopmentMode = false;
	}

	/**
	 * 싱글톤 인스턴스를 반환합니다.
	 * 초기화되지 않은 경우 자동으로 초기화합니다.
	 *
	 * @return DevelopmentMode 인스턴스
	 */
	public static synchronized DevelopmentMode getInstance() {
		if (INSTANCE == null) {
			INSTANCE = new DevelopmentMode();
			INSTANCE.initialize();
		}
		return INSTANCE;
	}

	/**
	 * 개발 모드 여부를 초기화합니다.
	 * getInstance() 호출 시 자동으로 실행됩니다.
	 */
	private void initialize() {
		if (!this.initialized) {
			this.inDevelopmentMode = Platform.inDevelopmentMode();
			this.initialized = true;
		}
	}

	/**
	 * 개발 모드 여부를 반환합니다.
	 *
	 * @return 개발 모드인 경우 true, 그렇지 않은 경우 false
	 */
	public boolean isInDevelopmentMode() {
		return this.inDevelopmentMode;
	}

	/**
	 * 초기화 여부를 반환합니다.
	 *
	 * @return 초기화된 경우 true, 그렇지 않은 경우 false
	 */
	public boolean isInitialized() {
		return this.initialized;
	}
}
