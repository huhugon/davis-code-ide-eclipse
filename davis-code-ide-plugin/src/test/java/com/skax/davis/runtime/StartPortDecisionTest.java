package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import com.skax.davis.runtime.StartPortDecision.Action;
import com.skax.davis.runtime.StartPortDecision.Occupant;

class StartPortDecisionTest {

	private static final PortRuntimeStopGuard.Binding BOUND = (pid, record) -> true;
	private static final PortRuntimeStopGuard.Binding NOT_BOUND = (pid, record) -> false;

	private static Map<String, Object> record(String controller, Object pid, String version) {
		Map<String, Object> record = new HashMap<>();
		record.put("controller", controller);
		if (pid != null) {
			record.put("pid", pid);
		}
		record.put("version", version);
		return record;
	}

	// ----- 시작 포트 결정 -----

	@Test
	void auto_portInUseWithoutHandle_picksFreePort() {
		assertEquals(Action.PICK_FREE_PORT, StartPortDecision.decide(false, true, false, null));
	}

	@Test
	void fixed_portInUse_ownCompatibleRuntime_adopts() {
		assertEquals(Action.ADOPT, StartPortDecision.decide(true, true, false, Occupant.OWN_COMPATIBLE));
	}

	@Test
	void fixed_portInUse_otherOccupant_conflict_neverPicksAnotherPort() {
		for (Occupant o : new Occupant[] { Occupant.NO_RECORD, Occupant.OTHER_CONTROLLER,
				Occupant.INCOMPATIBLE, Occupant.UNIDENTIFIED }) {
			assertEquals(Action.CONFLICT, StartPortDecision.decide(true, true, false, o), o.name());
		}
	}

	@Test
	void freePort_launches_inBothModes() {
		assertEquals(Action.LAUNCH, StartPortDecision.decide(true, false, false, null));
		assertEquals(Action.LAUNCH, StartPortDecision.decide(false, false, false, null));
	}

	@Test
	void withProcessHandle_launches_asBefore() {
		assertEquals(Action.LAUNCH, StartPortDecision.decide(true, true, true, Occupant.UNIDENTIFIED));
		assertEquals(Action.LAUNCH, StartPortDecision.decide(false, true, true, Occupant.UNIDENTIFIED));
	}

	// ----- 포트 점유자 확인 -----

	@Test
	void identify_ownRecord_sameVersion_launchMatches_bound_isOwnCompatible() {
		assertEquals(Occupant.OWN_COMPATIBLE,
				StartPortDecision.identify(record("eclipse", 4321, "3.5.0"), "eclipse", "3.5.0", true, BOUND));
	}

	@Test
	void identify_noRecord_withoutAskingPort() {
		AtomicBoolean asked = new AtomicBoolean(false);
		assertEquals(Occupant.NO_RECORD, StartPortDecision.identify(null, "eclipse", "3.5.0", true, (p, r) -> {
			asked.set(true);
			return true;
		}));
		assertFalse(asked.get());
	}

	@Test
	void identify_otherClientRecord() {
		assertEquals(Occupant.OTHER_CONTROLLER,
				StartPortDecision.identify(record("vscode", 4321, "3.5.0"), "eclipse", "3.5.0", true, BOUND));
	}

	@Test
	void identify_ownRecord_differentVersionOrLaunch_incompatible() {
		assertEquals(Occupant.INCOMPATIBLE,
				StartPortDecision.identify(record("eclipse", 4321, "3.4.0"), "eclipse", "3.5.0", true, BOUND));
		assertEquals(Occupant.INCOMPATIBLE,
				StartPortDecision.identify(record("eclipse", 4321, "3.5.0"), "eclipse", null, true, BOUND));
		assertEquals(Occupant.INCOMPATIBLE,
				StartPortDecision.identify(record("eclipse", 4321, "3.5.0"), "eclipse", "3.5.0", false, BOUND));
	}

	@Test
	void identify_ownRecord_notBoundOrNoPid_unidentified() {
		assertEquals(Occupant.UNIDENTIFIED,
				StartPortDecision.identify(record("eclipse", 4321, "3.5.0"), "eclipse", "3.5.0", true, NOT_BOUND));
		assertEquals(Occupant.UNIDENTIFIED,
				StartPortDecision.identify(record("eclipse", null, "3.5.0"), "eclipse", "3.5.0", true, BOUND));
	}

	// ----- 충돌 안내 -----

	@Test
	void conflictMessage_namesPortStateAndActions() {
		String msg = StartPortDecision.conflictMessage(8012, Occupant.OTHER_CONTROLLER, "vscode");
		assertTrue(msg.contains("8012"), msg);
		assertTrue(msg.contains("vscode"), msg);
		assertTrue(msg.contains("종료"), msg);
		assertTrue(msg.contains("다른 포트"), msg);
		assertTrue(msg.contains("자동"), msg);
	}

	// ----- 다른 클라이언트(다른 HOME·다른 IDE)의 Runtime -----

	@Test
	void isRuntimeHealth_onlyForAxgenticRuntimeHealthBody() {
		Map<String, Object> runtime = new HashMap<>();
		runtime.put("status", "ok");
		runtime.put("service", "DAVIS Code Runtime");
		Map<String, Object> other = new HashMap<>();
		other.put("status", "ok");
		other.put("service", "some-web-app");

		assertTrue(StartPortDecision.isRuntimeHealth(runtime));
		assertFalse(StartPortDecision.isRuntimeHealth(other));
		assertFalse(StartPortDecision.isRuntimeHealth(null));
	}

	@Test
	void conflictMessage_foreignRuntime_saysAnotherClientsRuntimeAndAsksForAnotherPort() {
		String msg = StartPortDecision.conflictMessage(8070, Occupant.FOREIGN_RUNTIME, null);
		assertTrue(msg.contains("8070"), msg);
		assertTrue(msg.contains("다른 클라이언트(IDE)의 AXGentic Runtime"), msg);
		assertFalse(msg.contains("아닌 다른 프로그램"), msg);
		assertTrue(msg.contains("다른 포트"), msg);
		assertFalse(msg.contains("프로그램을 종료한 뒤"), "다른 클라이언트가 쓰는 Runtime 을 끄라고 안내하지 않는다: " + msg);
	}

	@Test
	void conflictMessage_noRecordNonRuntime_keepsOtherProgramWording() {
		String msg = StartPortDecision.conflictMessage(8070, Occupant.NO_RECORD, null);
		assertTrue(msg.contains("AXGentic Runtime 이 아닌 다른 프로그램"), msg);
	}
}
