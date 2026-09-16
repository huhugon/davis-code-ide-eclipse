package com.skax.davis.runtime;

/**
 * 인스턴스 기록(runtime.json)이 그 기록의 포트를 실제로 잡고 있는 프로세스의 것인지 판정한다.
 *
 * <p>재사용 후보 기록의 PID 가 살아 있다고 해서 그 포트가 여전히 그 런타임의 것은 아니다 —
 * 기록이 오래 묵으면 PID 가 재할당되어 다른 프로세스가 그 포트를 잡고 있을 수 있다.
 * IntelliJ 플러그인의 같은 판정 규칙을 따른다.</p>
 *
 * <p>판정 순서:</p>
 * <ol>
 *   <li>포트 점유자가 확인되면 그 결과가 우선한다 — 점유자 PID 가 기록 PID 와 일치하는지만 본다.
 *       health 응답은 보지 않는다.</li>
 *   <li>점유자를 확인하지 못했고 health 도 답하지 않으면 false.
 *       점유자 조회 도구가 없으면(에어갭 설치에서 흔하다) 그 포트에 답하는 프로세스에게
 *       직접 묻는다 — 점유자 없음과 같이 다루면 재사용이 조용히 전부 막힌다.</li>
 *   <li>health 가 PID 를 싣고 있으면 그 PID 가 기록 PID 와 일치해야 한다.</li>
 *   <li>health 가 PID 를 싣지 않으면(구버전 런타임) 약하게 대조한다 — 버전이 다르면 false,
 *       프로파일이 둘 다 있고 다르면 false. 같은 빌드·같은 프로파일의 다른 인스턴스는
 *       가려지지 않는다는 한계가 있다.</li>
 * </ol>
 *
 * <p>파일 시스템·네트워크·프로세스를 쓰지 않는 순수 판정이다.</p>
 */
final class RecordPortBinding {

	private RecordPortBinding() {
	}

	/**
	 * @param recordPid       기록의 pid
	 * @param recordVersion   기록의 version (없으면 null)
	 * @param recordProfile   기록 launch.davis_runtime_profile (없으면 null)
	 * @param ownerDetermined 포트 점유자 조회가 됐는가
	 * @param ownerPid        조회된 점유자 pid (없으면 null)
	 * @param healthAnswered  그 포트의 /health 가 200 으로 답했는가
	 * @param healthPid       health 응답의 pid (없으면 null)
	 * @param healthVersion   health 응답의 version (없으면 null)
	 * @param healthProfile   health 응답의 admin.profile (없으면 null)
	 * @return 기록이 그 포트의 프로세스와 일치하는지
	 */
	static boolean matches(long recordPid, String recordVersion, String recordProfile,
			boolean ownerDetermined, String ownerPid,
			boolean healthAnswered, Long healthPid, String healthVersion, String healthProfile) {
		if (ownerDetermined) {
			return ownerPid != null && ownerPid.trim().equals(String.valueOf(recordPid));
		}
		if (!healthAnswered) {
			return false;
		}
		if (healthPid != null) {
			return healthPid == recordPid;
		}
		if (healthVersion == null || recordVersion == null || !healthVersion.equals(recordVersion)) {
			return false;
		}
		if (healthProfile != null && recordProfile != null && !healthProfile.equals(recordProfile)) {
			return false;
		}
		return true;
	}
}
