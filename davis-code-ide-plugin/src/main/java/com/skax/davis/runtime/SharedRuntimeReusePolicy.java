package com.skax.davis.runtime;

import java.util.Map;

/**
 * 공유 런타임 재사용 판정 순수 정책.
 *
 * <p>RuntimeManager는 로거·설정을 끌어와 순수 단위 테스트에서 클래스 로딩 자체가
 * 불가능하므로, 판정만 별도 클래스로 빼서 IDE 없이 테스트한다.</p>
 */
public final class SharedRuntimeReusePolicy {

	private SharedRuntimeReusePolicy() {
		// 유틸리티 클래스 — 인스턴스화 금지
	}

	/**
	 * runtime.json 기록이 재사용 가능한지 판정.
	 *
	 * <p>공유 꺼짐: 컨트롤러가 자기 것과 같아야 재사용.
	 * 공유 켜짐: 컨트롤러를 보지 않고, 기록 버전과 설치 버전이 둘 다
	 * null·빈 문자열이 아니고, 둘 다 "manual" 이 아니며, 문자열이 같을 때만 재사용.
	 * "manual" 은 버전을 모른다는 표시이지 버전이 아니다.</p>
	 *
	 * @param recordController 기록의 controller
	 * @param recordVersion 기록의 version
	 * @param shared 공유 모드 여부 (davis.runtime.shared)
	 * @param controllerId 자기 컨트롤러 id
	 * @param installedVersion 설치 버전 (수동 설치면 "manual", 미설치면 null)
	 * @return 재사용 가능하면 true
	 */
	public static boolean isReusableRecord(
			String recordController, String recordVersion,
			boolean shared, String controllerId, String installedVersion) {
		if (!shared) {
			return controllerId.equals(recordController);
		}
		if (isBlank(recordVersion) || isBlank(installedVersion)) {
			return false;
		}
		if ("manual".equals(recordVersion) || "manual".equals(installedVersion)) {
			return false;
		}
		return recordVersion.equals(installedVersion);
	}

	/** 기대값 중 지정된 것만 기록과 비교한다. 기록에 launch 가 없으면 재사용하지 않는다. */
	public static boolean launchMatches(Map<String, String> recordLaunch,
			Map<String, String> expected) {
		if (recordLaunch == null) {
			return false;
		}
		for (Map.Entry<String, String> entry : expected.entrySet()) {
			if (entry.getValue() == null) {
				continue;
			}
			String actual = recordLaunch.get(entry.getKey());
			if (!entry.getValue().equals(actual == null ? "" : actual)) {
				return false;
			}
		}
		return true;
	}

	private static boolean isBlank(String s) {
		return s == null || s.isEmpty();
	}
}
