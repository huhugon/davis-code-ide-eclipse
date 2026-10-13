package com.skax.davis.runtime;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * 같은 종류 클라이언트가 띄웠고 부모 프로세스가 끝난 런타임(고아)인지 판정한다.
 *
 * <p>Eclipse 가 끝날 때 다른 클라이언트가 그 런타임에 붙어 있으면 런타임을 남긴다(ADR-063). 다음에 시작한 Eclipse 는 그
 * 런타임의 프로세스 핸들이 없어 남의 것으로 보고, 업데이트·재시작 때 종료하지 못한다. 고정 포트에서는 새 버전을 띄우지 못해
 * 포트 충돌이 반복된다. 같은 controller 가 띄웠고 부모가 끝난 런타임은 이 Eclipse 의 런타임으로 본다. 다른 종류
 * 클라이언트(VS Code·IntelliJ·CLI·데스크톱)가 띄운 런타임은 고아여도 대상이 아니다.</p>
 *
 * <p>PID 는 재할당된다(런타임 AGENTS.md 인스턴스 기록 판정 규칙). 부모 PID 가 살아 있어도 그 프로세스가 런타임보다 늦게
 * 시작했으면 같은 PID 를 받은 다른 프로세스다 — 진짜 부모는 끝났다. 시작 시각을 모르면 부모가 살아 있는 것으로 본다. 잘못
 * 고아로 보면 다른 Eclipse 가 쓰는 런타임을 끝내게 된다. 런타임 PID 자체가 기록의 런타임인지는 호출자가
 * {@link PortRuntimeStopGuard}(기록의 pid 가 포트를 잡고 있는가)로 확인한다.</p>
 *
 * <p>프로세스 조회는 {@link Processes} 로 주입한다 — 순수 단위 테스트 대상이다.</p>
 */
final class OrphanRuntimePolicy {

	/** 부모와 런타임의 시작 시각 비교 허용 오차. */
	static final Duration START_TIME_TOLERANCE = Duration.ofSeconds(2);

	/** 프로세스 생존·시작 시각 조회. */
	interface Processes {
		boolean isAlive(long pid);

		/** 시작 시각. 알 수 없으면 비어 있다. */
		Optional<Instant> startInstant(long pid);
	}

	/** 이 JVM 에서 조회한다. {@link ProcessHandle} 은 Windows·macOS·Linux 에서 같게 동작한다. */
	static final Processes LOCAL = new Processes() {
		@Override
		public boolean isAlive(long pid) {
			return ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
		}

		@Override
		public Optional<Instant> startInstant(long pid) {
			return ProcessHandle.of(pid).flatMap(handle -> handle.info().startInstant());
		}
	};

	private OrphanRuntimePolicy() {
	}

	/**
	 * @param record        그 포트의 runtime.json 내용 (없으면 null)
	 * @param ownController 이 클라이언트의 controller 값
	 * @param processes     프로세스 조회
	 * @return 같은 controller 가 띄웠고 부모가 끝난 런타임이면 true
	 */
	static boolean isOrphan(Map<String, Object> record, String ownController, Processes processes) {
		if (record == null || !ownController.equals(record.get("controller"))) {
			return false;
		}
		long pid = PortRuntimeStopGuard.recordPid(record);
		Object parent = record.get("parent_pid");
		long parentPid = parent instanceof Number ? ((Number) parent).longValue() : -1L;
		if (pid <= 0 || parentPid <= 0) {
			return false;
		}
		if (!processes.isAlive(parentPid)) {
			return true;
		}
		Optional<Instant> parentStart = processes.startInstant(parentPid);
		Optional<Instant> runtimeStart = processes.startInstant(pid);
		return parentStart.isPresent() && runtimeStart.isPresent()
				&& parentStart.get().isAfter(runtimeStart.get().plus(START_TIME_TOLERANCE));
	}

	/**
	 * 핸들 없는 런타임을 정지 요청에서 종료하는가. 이 Eclipse 의 정지 대상({@link SharedRuntimeStopPolicy#isStopTarget})이고
	 * 강제 정지이거나 이어받은 고아일 때만 종료한다. 정지 대상이 아니면 강제 정지여도 끄지 않는다 — 다른 클라이언트(다른
	 * Eclipse 포함)의 런타임일 수 있어 로컬 상태만 정리한다. 종료 동의는 호출자가 받는다.
	 */
	static boolean terminatesWithoutHandle(boolean stopTarget, boolean force, boolean orphan) {
		return stopTarget && (force || orphan);
	}

	/**
	 * 사용자 확인이 없는 시작 경로에서 고아를 끝내지 않고 재접속해야 하는가. 연결·진행 중 작업이 있거나 load 를 모르면
	 * 끝내지 않는다 — 재시작·업데이트가 확인을 받은 뒤 교체한다.
	 */
	static boolean keepWithoutConsent(RuntimeLoad load) {
		return load == null || inUse(load);
	}

	/**
	 * 확인 없이 끝내는 경로의 강제 종료 직전 재확인. 연결 0 을 본 뒤 종료 사이에 다른 클라이언트가 붙었으면(런타임이
	 * 종료 요청을 거부한다) kill 하지 않는다. load 를 모르면(이미 내려가는 중 등) 진행한다.
	 */
	static boolean killAllowedAfterRecheck(RuntimeLoad load) {
		return load == null || !inUse(load);
	}

	/**
	 * 시작 경로에서 고아를 끝내 본 뒤의 처리. 포트가 풀렸으면 새로 띄우고, 그 사이 붙은 연결 때문에 남았으면 재접속하고,
	 * 그 밖에 포트가 안 풀렸으면 포트 충돌로 안내한다.
	 *
	 * @param loadAfter 포트가 안 풀렸을 때 다시 읽은 load (모르면 null)
	 */
	static StartPortDecision.Action afterReplaceAttempt(boolean portReleased, RuntimeLoad loadAfter) {
		if (portReleased) {
			return StartPortDecision.Action.LAUNCH;
		}
		return loadAfter != null && inUse(loadAfter) ? StartPortDecision.Action.ADOPT : StartPortDecision.Action.CONFLICT;
	}

	private static boolean inUse(RuntimeLoad load) {
		return load.connections > 0 || load.activeTurns > 0 || load.activeJobs > 0;
	}
}
