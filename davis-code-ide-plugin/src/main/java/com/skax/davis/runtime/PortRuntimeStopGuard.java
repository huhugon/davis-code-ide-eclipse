package com.skax.davis.runtime;

import java.util.Map;

/**
 * 프로세스 핸들 없이 포트로만 알고 있는 런타임을 강제 정지해도 되는지 판정한다.
 *
 * <p>포트에 답하는 프로세스가 이 클라이언트의 런타임이라는 보장은 없다 — 핸들을 잃은 뒤 같은 포트에
 * VS Code·IntelliJ·CLI 가 띄운 런타임이 떠 있을 수 있다. 그래서 포트만 보고 종료 요청·kill 을 하지 않고,
 * 아래를 모두 확인한 경우에만 허용한다.</p>
 * <ol>
 *   <li>그 포트의 인스턴스 기록(runtime.json)이 있다</li>
 *   <li>기록의 controller 가 이 클라이언트다</li>
 *   <li>기록에 pid 가 있다</li>
 *   <li>그 포트를 잡은 프로세스가 기록의 pid 다 ({@link RecordPortBinding})</li>
 * </ol>
 *
 * <p>파일 시스템·네트워크·프로세스를 쓰지 않는 순수 판정이다. 포트 점유 확인은 호출자가 {@link Binding} 으로 넘긴다.</p>
 */
final class PortRuntimeStopGuard {

	/** 판정 결과. {@link #ALLOWED} 만 정지를 허용한다. */
	enum Verdict {
		ALLOWED,
		/** 인스턴스 기록이 없거나 읽지 못했다. */
		NO_RECORD,
		/** 기록의 controller 가 이 클라이언트가 아니다(없는 경우 포함). */
		OTHER_CONTROLLER,
		/** 기록에 쓸 수 있는 pid 가 없다. */
		NO_PID,
		/** 그 포트를 잡은 프로세스가 기록의 pid 가 아니다. */
		NOT_BOUND
	}

	/** 기록의 pid 가 그 포트를 실제로 잡고 있는지 확인한다 — 호출자가 네트워크·프로세스 조회로 구현한다. */
	interface Binding {
		boolean matches(long recordPid, Map<String, Object> record);
	}

	private PortRuntimeStopGuard() {
	}

	/**
	 * @param record        그 포트의 runtime.json 내용 (없거나 못 읽으면 null)
	 * @param ownController 이 클라이언트의 controller 값 (Eclipse 는 "eclipse")
	 * @param binding       포트 점유 확인. 기록 확인을 통과한 경우에만 호출한다
	 */
	static Verdict decide(Map<String, Object> record, String ownController, Binding binding) {
		if (record == null) {
			return Verdict.NO_RECORD;
		}
		if (!ownController.equals(record.get("controller"))) {
			return Verdict.OTHER_CONTROLLER;
		}
		long pid = recordPid(record);
		if (pid <= 0) {
			return Verdict.NO_PID;
		}
		return binding.matches(pid, record) ? Verdict.ALLOWED : Verdict.NOT_BOUND;
	}

	/** 기록의 pid. 숫자가 아니거나 없으면 -1. */
	static long recordPid(Map<String, Object> record) {
		Object pid = record.get("pid");
		return pid instanceof Number ? ((Number) pid).longValue() : -1L;
	}
}
