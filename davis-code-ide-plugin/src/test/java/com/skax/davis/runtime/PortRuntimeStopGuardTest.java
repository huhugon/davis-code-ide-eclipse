package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

class PortRuntimeStopGuardTest {

	private static final PortRuntimeStopGuard.Binding BOUND = (pid, record) -> true;
	private static final PortRuntimeStopGuard.Binding NOT_BOUND = (pid, record) -> false;

	private static Map<String, Object> record(String controller, Object pid) {
		Map<String, Object> record = new HashMap<>();
		if (controller != null) {
			record.put("controller", controller);
		}
		if (pid != null) {
			record.put("pid", pid);
		}
		return record;
	}

	@Test
	void ownRecord_boundToPort_allowed() {
		assertEquals(PortRuntimeStopGuard.Verdict.ALLOWED,
				PortRuntimeStopGuard.decide(record("eclipse", 4321), "eclipse", BOUND));
	}

	@Test
	void noRecord_refused_withoutAskingPort() {
		// 핸들도 기록도 없으면 포트에 답하는 프로세스가 누구인지 알 수 없다 — 다른 IDE 런타임일 수 있다
		AtomicBoolean asked = new AtomicBoolean(false);
		assertEquals(PortRuntimeStopGuard.Verdict.NO_RECORD,
				PortRuntimeStopGuard.decide(null, "eclipse", (pid, r) -> {
					asked.set(true);
					return true;
				}));
		assertFalse(asked.get());
	}

	@Test
	void otherControllerRecord_refused_evenIfBound() {
		// VS Code 가 띄워 쓰고 있는 런타임은 포트가 같아도 멈추지 않는다
		assertEquals(PortRuntimeStopGuard.Verdict.OTHER_CONTROLLER,
				PortRuntimeStopGuard.decide(record("vscode", 4321), "eclipse", BOUND));
		assertEquals(PortRuntimeStopGuard.Verdict.OTHER_CONTROLLER,
				PortRuntimeStopGuard.decide(record("cli", 4321), "eclipse", BOUND));
	}

	@Test
	void recordWithoutController_refused() {
		assertEquals(PortRuntimeStopGuard.Verdict.OTHER_CONTROLLER,
				PortRuntimeStopGuard.decide(record(null, 4321), "eclipse", BOUND));
	}

	@Test
	void ownRecordWithoutPid_refused() {
		assertEquals(PortRuntimeStopGuard.Verdict.NO_PID,
				PortRuntimeStopGuard.decide(record("eclipse", null), "eclipse", BOUND));
		assertEquals(PortRuntimeStopGuard.Verdict.NO_PID,
				PortRuntimeStopGuard.decide(record("eclipse", "4321"), "eclipse", BOUND));
		assertEquals(PortRuntimeStopGuard.Verdict.NO_PID,
				PortRuntimeStopGuard.decide(record("eclipse", 0), "eclipse", BOUND));
	}

	@Test
	void ownRecord_portHeldByAnotherProcess_refused() {
		// 기록은 Eclipse 것이지만 지금 포트를 잡은 프로세스는 기록의 pid 가 아니다(재할당·다른 클라이언트)
		assertEquals(PortRuntimeStopGuard.Verdict.NOT_BOUND,
				PortRuntimeStopGuard.decide(record("eclipse", 4321), "eclipse", NOT_BOUND));
	}

	@Test
	void binding_receivesRecordPid() {
		long[] seen = new long[1];
		PortRuntimeStopGuard.decide(record("eclipse", 4321L), "eclipse", (pid, r) -> {
			seen[0] = pid;
			return true;
		});
		assertEquals(4321L, seen[0]);
	}
}
