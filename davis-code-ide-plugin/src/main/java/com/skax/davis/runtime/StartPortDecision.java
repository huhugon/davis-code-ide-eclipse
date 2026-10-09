package com.skax.davis.runtime;

import java.util.Map;

/**
 * Runtime 시작 시 설정 포트가 사용 중일 때의 처리를 판정한다.
 *
 * <ul>
 *   <li>자동 모드: 이전과 같이 빈 포트를 골라 띄운다.</li>
 *   <li>고정 모드: 그 포트의 Runtime 이 이 Eclipse 가 재사용할 수 있는 것으로 확인되면 재접속하고,
 *       아니면 포트 충돌로 중단한다. 다른 포트로 바꾸지 않고 점유 프로세스를 종료하지 않는다.</li>
 * </ul>
 *
 * <p>파일 시스템·네트워크·프로세스를 쓰지 않는 순수 판정이다. 기록 읽기·포트 점유 확인은 호출자가 넘긴다.</p>
 */
final class StartPortDecision {

	enum Action {
		/** 설정 포트에 새로 띄운다. */
		LAUNCH,
		/** 자동 모드 — 빈 포트를 골라 띄운다. */
		PICK_FREE_PORT,
		/** 고정 모드 — 그 포트의 이 Eclipse Runtime 에 재접속한다. */
		ADOPT,
		/** 고정 모드 — 포트 충돌로 중단한다. */
		CONFLICT
	}

	/** 사용 중인 포트의 점유 상태. */
	enum Occupant {
		/** 이 Eclipse 의 Runtime 이고 버전·기동 설정이 같으며 기록의 pid 가 포트를 잡고 있다. */
		OWN_COMPATIBLE,
		/** 인스턴스 기록이 없다 — Runtime 이 아닌 프로그램일 수 있다. */
		NO_RECORD,
		/** 다른 클라이언트(VS Code·IntelliJ·CLI 등)의 Runtime 이다. */
		OTHER_CONTROLLER,
		/** 이 HOME 에 기록은 없지만 포트가 AXGentic Runtime 으로 응답한다 — 다른 HOME·다른 IDE 의 Runtime 이다. */
		FOREIGN_RUNTIME,
		/** Eclipse 의 Runtime 이지만 버전이나 기동 설정이 다르다. */
		INCOMPATIBLE,
		/** 기록의 pid 가 포트를 잡고 있는지 확인하지 못했다. */
		UNIDENTIFIED
	}

	private StartPortDecision() {
	}

	/**
	 * @param fixed            고정 모드인가
	 * @param portInUse        설정 포트가 사용 중인가
	 * @param hasProcessHandle 이 세션이 Runtime 프로세스 핸들을 갖고 있는가
	 * @param occupant         점유 상태 ({@link #identify}) — 고정 모드에서 포트가 사용 중이고 핸들이 없을 때만 필요하다
	 */
	static Action decide(boolean fixed, boolean portInUse, boolean hasProcessHandle, Occupant occupant) {
		if (!portInUse || hasProcessHandle) {
			return Action.LAUNCH;
		}
		if (!fixed) {
			return Action.PICK_FREE_PORT;
		}
		return occupant == Occupant.OWN_COMPATIBLE ? Action.ADOPT : Action.CONFLICT;
	}

	/**
	 * 사용 중인 포트의 점유 상태를 판정한다. 기록 확인은 {@link PortRuntimeStopGuard} 와 같은 규칙이고,
	 * 버전·기동 설정이 같아야 재사용한다. 포트 점유 확인(binding)은 기록 확인을 통과한 경우에만 호출한다.
	 *
	 * @param record           그 포트의 runtime.json 내용 (없거나 못 읽으면 null)
	 * @param ownController    이 클라이언트의 controller 값
	 * @param installedVersion 현재 설치 버전 (모르면 null)
	 * @param launchMatches    기록의 기동 설정이 이 Eclipse 의 기동 설정과 같은가
	 * @param binding          기록의 pid 가 포트를 잡고 있는지 확인
	 */
	static Occupant identify(Map<String, Object> record, String ownController, String installedVersion,
			boolean launchMatches, PortRuntimeStopGuard.Binding binding) {
		if (record != null && ownController.equals(record.get("controller"))) {
			boolean sameVersion = installedVersion != null && !installedVersion.isEmpty()
					&& installedVersion.equals(record.get("version"));
			if (!sameVersion || !launchMatches) {
				return Occupant.INCOMPATIBLE;
			}
		}
		switch (PortRuntimeStopGuard.decide(record, ownController, binding)) {
			case ALLOWED:
				return Occupant.OWN_COMPATIBLE;
			case NO_RECORD:
				return Occupant.NO_RECORD;
			case OTHER_CONTROLLER:
				return Occupant.OTHER_CONTROLLER;
			default:
				return Occupant.UNIDENTIFIED;
		}
	}

	/** 포트의 /health 응답 본문이 AXGentic Runtime 의 것인가. 기록이 없는 점유자를 가릴 때 쓴다. */
	static boolean isRuntimeHealth(Map<String, Object> health) {
		return health != null && "DAVIS Code Runtime".equals(health.get("service"));
	}

	/** 고정 포트 충돌 안내. 포트 번호, 점유 상태, 할 일을 적는다. */
	static String conflictMessage(int port, Occupant occupant, String controller) {
		String state;
		switch (occupant) {
			case NO_RECORD:
				state = "AXGentic Runtime 이 아닌 다른 프로그램이 사용 중입니다.";
				break;
			case OTHER_CONTROLLER:
				return otherClientRuntimeMessage(port,
						controller == null || controller.isEmpty() ? "IDE" : controller);
			case FOREIGN_RUNTIME:
				return otherClientRuntimeMessage(port, "IDE");
			case INCOMPATIBLE:
				state = "버전 또는 기동 설정이 다른 Eclipse Runtime 이 사용 중입니다.";
				break;
			default:
				state = "사용 중이지만 어떤 프로세스인지 확인할 수 없습니다.";
				break;
		}
		return "고정 포트 " + port + "번을 사용할 수 없습니다.\n"
				+ state + "\n\n"
				+ "포트를 고정해 두었으므로 다른 포트로 바꾸지 않고 시작을 중단했습니다.\n"
				+ "다음 중 하나를 진행하세요.\n"
				+ "1. " + port + "번 포트를 쓰는 프로그램을 종료한 뒤 Runtime 을 다시 시작\n"
				+ "2. Preferences > AXGentic Code 에서 다른 포트를 지정\n"
				+ "3. 같은 화면에서 '포트 고정'을 해제해 자동 선택으로 전환";
	}

	/** 다른 클라이언트가 쓰는 Runtime 은 끄라고 안내하지 않는다 — 그 클라이언트의 대화가 끊긴다(ADR-063). 다른 포트를 쓰게 한다. */
	private static String otherClientRuntimeMessage(int port, String client) {
		return "고정 포트 " + port + "번을 사용할 수 없습니다.\n"
				+ "다른 클라이언트(" + client + ")의 AXGentic Runtime 이 이 포트를 쓰고 있습니다.\n\n"
				+ "그 Runtime 은 다른 클라이언트가 쓰고 있으므로 종료하지 않고 시작을 중단했습니다.\n"
				+ "다음 중 하나를 진행하세요.\n"
				+ "1. Preferences > AXGentic Code 에서 다른 포트를 지정\n"
				+ "2. 같은 화면에서 '포트 고정'을 해제해 자동 선택으로 전환";
	}
}
