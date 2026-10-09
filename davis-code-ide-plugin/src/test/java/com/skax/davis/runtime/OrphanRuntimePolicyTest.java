package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

/**
 * 이전 Eclipse 가 띄우고 남긴 런타임(고아) 판정 — 같은 controller 이고 부모가 끝났을 때만 이 Eclipse 의 것으로 본다.
 * 부모 PID 재할당은 시작 시각으로 가린다.
 */
class OrphanRuntimePolicyTest {

	private static final long RUNTIME_PID = 68954;
	private static final long PARENT_PID = 85617;
	private static final Instant RUNTIME_START = Instant.parse("2026-10-01T08:51:00Z");

	private static Map<String, Object> record(String controller, Object parentPid) {
		Map<String, Object> record = new HashMap<>();
		record.put("controller", controller);
		record.put("pid", (int) RUNTIME_PID);
		if (parentPid != null) {
			record.put("parent_pid", parentPid);
		}
		return record;
	}

	private static OrphanRuntimePolicy.Processes processes(Set<Long> alive, Map<Long, Instant> starts) {
		return new OrphanRuntimePolicy.Processes() {
			@Override
			public boolean isAlive(long pid) {
				return alive.contains(pid);
			}

			@Override
			public Optional<Instant> startInstant(long pid) {
				return Optional.ofNullable(starts.get(pid));
			}
		};
	}

	@Test
	void parentExited_isOrphan() {
		assertTrue(OrphanRuntimePolicy.isOrphan(record("eclipse", (int) PARENT_PID), "eclipse",
				processes(Set.of(RUNTIME_PID), Map.of(RUNTIME_PID, RUNTIME_START))));
	}

	@Test
	void parentAlive_heldByAnotherEclipse_notOrphan() {
		assertFalse(OrphanRuntimePolicy.isOrphan(record("eclipse", (int) PARENT_PID), "eclipse",
				processes(Set.of(RUNTIME_PID, PARENT_PID),
						Map.of(RUNTIME_PID, RUNTIME_START, PARENT_PID, RUNTIME_START.minusSeconds(600)))));
	}

	@Test
	void parentPidReassignedToLaterProcess_isOrphan() {
		// 부모 PID 가 살아 있지만 런타임보다 늦게 시작했다 — 같은 PID 를 받은 다른 프로세스다
		assertTrue(OrphanRuntimePolicy.isOrphan(record("eclipse", (long) PARENT_PID), "eclipse",
				processes(Set.of(RUNTIME_PID, PARENT_PID),
						Map.of(RUNTIME_PID, RUNTIME_START, PARENT_PID, RUNTIME_START.plusSeconds(3600)))));
	}

	@Test
	void parentStartWithinTolerance_treatedAsAlive() {
		assertFalse(OrphanRuntimePolicy.isOrphan(record("eclipse", (int) PARENT_PID), "eclipse",
				processes(Set.of(RUNTIME_PID, PARENT_PID),
						Map.of(RUNTIME_PID, RUNTIME_START,
								PARENT_PID, RUNTIME_START.plus(OrphanRuntimePolicy.START_TIME_TOLERANCE)))));
	}

	@Test
	void parentAlive_startUnknown_notOrphan() {
		assertFalse(OrphanRuntimePolicy.isOrphan(record("eclipse", (int) PARENT_PID), "eclipse",
				processes(Set.of(RUNTIME_PID, PARENT_PID), Map.of(RUNTIME_PID, RUNTIME_START))));
	}

	@Test
	void otherController_notOrphan() {
		for (String controller : new String[] {"vscode", "intellij", "axgentic-app", "desktop"}) {
			assertFalse(OrphanRuntimePolicy.isOrphan(record(controller, (int) PARENT_PID), "eclipse",
					processes(Set.of(RUNTIME_PID), Map.of())), controller);
		}
	}

	@Test
	void missingParentPid_notOrphan() {
		assertFalse(OrphanRuntimePolicy.isOrphan(record("eclipse", null), "eclipse",
				processes(Set.of(RUNTIME_PID), Map.of())));
		assertFalse(OrphanRuntimePolicy.isOrphan(record("eclipse", "85617"), "eclipse",
				processes(Set.of(RUNTIME_PID), Map.of())));
		assertFalse(OrphanRuntimePolicy.isOrphan(null, "eclipse", processes(Set.of(), Map.of())));
	}

	private static final RuntimeLoad IDLE = new RuntimeLoad(0, 0, 0);
	private static final RuntimeLoad CONNECTED = new RuntimeLoad(1, 0, 0);
	private static final RuntimeLoad TURN = new RuntimeLoad(0, 1, 0);
	private static final RuntimeLoad JOB = new RuntimeLoad(0, 0, 1);

	@Test
	void stopWithoutHandle_terminatesOnlyForceOrOrphan() {
		// 이 Eclipse 의 정지 대상(띄웠거나 이어받았거나 접속함)일 때 — 업데이트 교체·재시작·이어받은 고아 종료(#17)는 그대로 끈다
		assertFalse(OrphanRuntimePolicy.terminatesWithoutHandle(true, false, false));
		assertTrue(OrphanRuntimePolicy.terminatesWithoutHandle(true, false, true));
		assertTrue(OrphanRuntimePolicy.terminatesWithoutHandle(true, true, false));
	}

	@Test
	void stopWithoutHandle_neverTerminatesRuntimeThatIsNotStopTarget() {
		// 핸들 없음·미접속·이 세션 미기동인 eclipse 런타임(다른 Eclipse 가 살아서 쓰는 것 포함)은 강제 정지여도 끄지 않는다 —
		// PortRuntimeStopGuard 는 그 기록을 ALLOWED 로 보므로 여기서 막아야 한다
		assertFalse(OrphanRuntimePolicy.terminatesWithoutHandle(false, true, false));
		assertFalse(OrphanRuntimePolicy.terminatesWithoutHandle(false, false, true));
		assertFalse(OrphanRuntimePolicy.terminatesWithoutHandle(false, false, false));
	}

	@Test
	void startPath_keepsOrphanInUseOrUnknown() {
		// 시작 경로에는 사용자 확인이 없다 — 연결·작업이 있거나 모르면 끝내지 않고 재접속한다
		assertTrue(OrphanRuntimePolicy.keepWithoutConsent(CONNECTED));
		assertTrue(OrphanRuntimePolicy.keepWithoutConsent(TURN));
		assertTrue(OrphanRuntimePolicy.keepWithoutConsent(JOB));
		assertTrue(OrphanRuntimePolicy.keepWithoutConsent(null));
		assertFalse(OrphanRuntimePolicy.keepWithoutConsent(IDLE));
	}

	@Test
	void killRecheck_refusesWhenClientConnectedMeanwhile() {
		assertFalse(OrphanRuntimePolicy.killAllowedAfterRecheck(CONNECTED));
		assertFalse(OrphanRuntimePolicy.killAllowedAfterRecheck(JOB));
		assertTrue(OrphanRuntimePolicy.killAllowedAfterRecheck(IDLE));
		// 모르면(이미 내려가는 중 등) 진행한다 — kill 직전 pid·포트 확인은 PortRuntimeStopGuard 가 한다
		assertTrue(OrphanRuntimePolicy.killAllowedAfterRecheck(null));
	}

	@Test
	void afterReplaceAttempt_launchAdoptOrConflict() {
		assertEquals(StartPortDecision.Action.LAUNCH, OrphanRuntimePolicy.afterReplaceAttempt(true, null));
		assertEquals(StartPortDecision.Action.ADOPT, OrphanRuntimePolicy.afterReplaceAttempt(false, CONNECTED));
		assertEquals(StartPortDecision.Action.CONFLICT, OrphanRuntimePolicy.afterReplaceAttempt(false, IDLE));
		assertEquals(StartPortDecision.Action.CONFLICT, OrphanRuntimePolicy.afterReplaceAttempt(false, null));
	}

	@Test
	void localProcesses_seeThisJvm() {
		long self = ProcessHandle.current().pid();
		assertTrue(OrphanRuntimePolicy.LOCAL.isAlive(self));
		assertTrue(OrphanRuntimePolicy.LOCAL.startInstant(self).isPresent());
		assertFalse(OrphanRuntimePolicy.LOCAL.isAlive(-1));
	}
}
