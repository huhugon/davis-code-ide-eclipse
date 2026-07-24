package com.skax.davis.ui.chat.bridge;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.e4.core.services.events.IEventBroker;
import org.eclipse.ui.PlatformUI;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.protocol.external.DecideProposedDiffRequest;
import com.skax.davis.ui.chat.protocol.external.DecideProposedDiffResult;
import com.skax.davis.ui.chat.protocol.external.ExternalApplyResult;
import com.skax.davis.ui.chat.protocol.external.ExternalRejectResult;
import com.skax.davis.ui.chat.protocol.external.ExternalChatLifecycleEvent;
import com.skax.davis.ui.chat.protocol.external.ExternalChatLifecycleEvent.Phase;
import com.skax.davis.ui.chat.protocol.external.ExternalChatRequest;
import com.skax.davis.ui.chat.protocol.external.ExternalChatResult;
import com.skax.davis.ui.chat.protocol.external.ExternalChatResult.DiffSummary;
import com.skax.davis.ui.chat.protocol.external.ProposedDiff;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 외부 IDE 플러그인의 SendToChat 호출을 받아 davis-code ChatView 흐름과 연결하고,
 * IEventBroker 토픽으로 lifecycle / response 를 외부에 발행하는 단일 진입점.
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §3, §4.1</p>
 *
 * <p>매핑 관리:</p>
 * <ul>
 *   <li>{@code requestId} (외부에 노출, sendToChat 반환값) ↔ {@code internalReqId}
 *       (ChatContentView 가 chat_request 발신 시 발급하는 내부 식별자)</li>
 *   <li>매핑은 {@link ChatContentView#handleSendMessageFromExternal} 가 chat_request
 *       발신 직후 {@link #bindInternalReqId} 로 등록하고, stream end 시점에
 *       {@link #completeRequest} 로 정리한다.</li>
 * </ul>
 *
 * <p>토픽:</p>
 * <ul>
 *   <li>{@value #TOPIC_LIFECYCLE} — phase 전환 시점마다 발행</li>
 *   <li>{@value #TOPIC_RESPONSE} — 종료 시 1회 발행 (status: ok / error / cancelled)</li>
 * </ul>
 *
 * @since 3.2.0
 */
public final class ExternalChatBridge {

	public static final String TOPIC_LIFECYCLE = "davis/chat/lifecycle";
	public static final String TOPIC_RESPONSE = "davis/chat/response";
	// DC-813: reviewMode='external' 머지 판정(decideProposedDiff) 결과 발행 토픽.
	// 기존 response/lifecycle 와 동일하게 JSON 문자열 페이로드로 발행한다 (OSGi 분리).
	public static final String TOPIC_DECISION = "davis/chat/decision";
	// DC-810: 분리형 applyProposedDiff / rejectProposedDiff 결과 발행 토픽 (DC-808 에픽 표준).
	// 통합 TOPIC_DECISION 과 병행 유지(하위호환). 외부는 requestId(+diffId)로 매칭.
	public static final String TOPIC_APPLY_RESPONSE = "davis/chat/apply_response";
	public static final String TOPIC_REJECT_RESPONSE = "davis/chat/reject_response";

	public static final String PROPERTY_REQUEST_ID = "requestId";
	public static final String PROPERTY_PHASE = "phase";
	public static final String PROPERTY_AGENT_TASK = "agentTask";
	public static final String PROPERTY_RESULT = "result";

	// DavisLogger 는 OSGi Platform.getLog() 에 의존하므로 unit test (OSGi runtime 부재)
	// 환경에서 static initializer 가 실패한다. nullable 로 두고 logIfPossible 로 감싼다.
	private static final Logger logger = tryGetLogger();

	private static Logger tryGetLogger() {
		try {
			return LoggerFactory.getLogger(ExternalChatBridge.class);
		} catch (Throwable t) {
			return null;
		}
	}

	private static final ExternalChatBridge INSTANCE = new ExternalChatBridge();

	public static ExternalChatBridge getInstance() {
		return INSTANCE;
	}

	/**
	 * Bridge → 외부 이벤트 publisher 추상화. production 에서는 IEventBroker.post 로
	 * 위임하지만, OSGi 의 {@code EventHandler} 가 internal API (access restriction) 라
	 * 테스트에서는 직접 IEventBroker 를 구현할 수 없다. 본 functional interface 로
	 * test double 을 단순화한다.
	 */
	@FunctionalInterface
	public interface EventPublisher {
		boolean post(String topic, Object data);
	}

	/**
	 * DC-810 — 머지 판정을 Runtime DC-809 chat RPC(chat/apply_proposed_diff·
	 * chat/reject_proposed_diff)로 라우팅하는 콜백.
	 *
	 * <p>Bridge 가 {@link com.skax.davis.ui.chat.service.ChatWebSocketManager} 에 직접
	 * 의존하지 않도록(단방향·무영향 원칙) DiffController 가 turn_changes 캐시 시점에
	 * 송신 경로를 캡처한 router 를 {@link #cacheTurnIdentity} 로 등록한다.</p>
	 *
	 * <p>DC-813 의 {@code route(action, ws, chat, turn)}(turn/ack 라우팅)을 대체한다.
	 * Runtime 은 {@code externalRequestId}(원 chat request reqId)로 turn 을 역참조하므로
	 * ws/chat/turn 식별자는 더 이상 전달하지 않는다.</p>
	 *
	 * @return Runtime DC-809 응답 Map ({status, appliedDiff?/rejectedDiff?, filesRestored?, error?})
	 */
	public interface DecisionRouter {
		CompletableFuture<Map<String, Object>> apply(String externalRequestId, String diffId,
				String expectedAfterHash);

		CompletableFuture<Map<String, Object>> reject(String externalRequestId, String diffId,
				String reason);
	}

	/**
	 * 활성 외부 요청의 컨텍스트. internalReqId 가 매핑되기 전 단계도 보관해야
	 * 하므로 두 인덱스(requestId, internalReqId)로 동일 객체를 참조한다.
	 */
	private final Map<String, RequestContext> byRequestId = new ConcurrentHashMap<>();
	private final Map<String, RequestContext> byInternalReqId = new ConcurrentHashMap<>();

	// DC-813: reviewMode='external' 요청은 stream 종료 후에도 머지 판정(decideProposedDiff)
	// 을 받을 수 있도록 turn 식별자 + diffId→summary + router 를 requestId 로 보존한다.
	// (hash 검증은 Runtime DC-809 권위 — afterHash 는 보존하지 않음, retainPendingDecisionIfExternal 참고)
	// apply/reject 확정 시 또는 다음 외부 요청의 묵시적 확정 시 제거된다.
	private final Map<String, PendingDecision> pendingDecisions = new ConcurrentHashMap<>();

	// publisher 는 첫 호출 시 lazy resolve (IEventBroker → EventPublisher 변환).
	// 테스트 / headless 환경에서 null 가능.
	private volatile EventPublisher publisher;
	private volatile boolean publisherResolved;

	// 외부 OSGi 번들이 davis-code 패키지를 import 하지 않고도 결과를 받을 수 있도록,
	// IEventBroker property 페이로드는 JSON 문자열로 직렬화한다 (spec §4.1).
	private final ObjectMapper mapper = new ObjectMapper();

	private ExternalChatBridge() {
	}

	/**
	 * 새 외부 요청을 등록하고 requestId 를 발급한다. SendToChatHandler 가
	 * ChatContentView 호출 직전에 호출한다.
	 *
	 * @param request 외부 payload (검증 완료 상태)
	 * @param tabId 표적 탭 식별자 (현 단계는 active tab id 또는 null)
	 * @return 외부에 반환할 requestId (UUID v4 hex)
	 */
	public String registerRequest(ExternalChatRequest request, String tabId) {
		String requestId = UUID.randomUUID().toString();
		RequestContext ctx = new RequestContext(requestId, request, tabId, System.currentTimeMillis());
		byRequestId.put(requestId, ctx);
		publishLifecycle(requestId, Phase.PENDING, null);
		if (logger != null) {
			logger.debug("ExternalChatBridge registered request: requestId={}, callerTag={}",
				requestId, request.getCallerTag());
		}
		return requestId;
	}

	/**
	 * spec §6.2 동시 외부 요청 가드용 검사. 현재 PENDING 또는 STREAMING 상태인 외부
	 * 요청이 하나라도 있으면 true.
	 *
	 * <p>SendToChatHandler 는 registerRequest 직전에 본 메서드로 검사하고 true 면
	 * `chat_busy` 로 거절한다. abort / complete 시 {@link #completeRequest} 가
	 * byRequestId 인덱스를 정리하므로 본 검사는 항상 활성 요청만 반영한다.</p>
	 *
	 * @return 활성 외부 요청 존재 시 true
	 */
	public boolean hasActiveRequest() {
		return !byRequestId.isEmpty();
	}

	/**
	 * ChatContentView 가 chat_request 를 발신한 직후 internalReqId 매핑을 등록한다.
	 *
	 * @param requestId {@link #registerRequest} 가 발급한 외부 requestId
	 * @param internalReqId websocketManager.sendChatMessageWithCurrentResource() 반환값
	 */
	public void bindInternalReqId(String requestId, String internalReqId) {
		if (requestId == null || internalReqId == null) {
			return;
		}
		RequestContext ctx = byRequestId.get(requestId);
		if (ctx == null) {
			if (logger != null) {
				logger.warn("bindInternalReqId: unknown requestId={}", requestId);
			}
			return;
		}
		ctx.internalReqId = internalReqId;
		byInternalReqId.put(internalReqId, ctx);
		// DC-813: chat_request 가 실제로 Runtime 에 발신된 시점(= 사용자의 다음 메시지).
		// 이때 직전 turn 의 미결정 머지 판정은 Runtime 에서 묵시적 확정된다(spec §3.2.2
		// snapshot lifecycle "turn 변경 유지"). reviewMode 와 무관하게 IDE 측 pending 매핑도
		// 함께 정리해 stale 결정을 차단한다. registerRequest 가 아니라 본 시점에서 비우는
		// 이유는, abort 된 요청(prompt_required 등 Runtime 미발신)이 직전 pending 을
		// 조기 무효화하지 않게 하기 위함이다. (디스크/확정은 Runtime 책임 — 롤백 아님.)
		pendingDecisions.clear();
		if (logger != null) {
			logger.debug("Bound external requestId={} to internalReqId={}", requestId, internalReqId);
		}
	}

	/**
	 * STREAM_START 시점 호출. internalReqId 로 외부 컨텍스트를 lookup 한다.
	 */
	public void notifyStreamStart(String internalReqId) {
		RequestContext ctx = byInternalReqId.get(internalReqId);
		if (ctx == null) {
			return; // 외부 호출이 아닌 일반 채팅
		}
		publishLifecycle(ctx.requestId, Phase.STREAMING, null);
	}

	/**
	 * AGENT_TASK_START 시점 호출. (BSMS / fork sub-agent 진행률 표면화용)
	 */
	public void notifyAgentTaskStart(String internalReqId, String taskId, String description,
			Integer current, Integer total) {
		RequestContext ctx = byInternalReqId.get(internalReqId);
		if (ctx == null) {
			return;
		}
		publishLifecycle(ctx.requestId, Phase.AGENT_TASK_START,
				new ExternalChatLifecycleEvent.AgentTask(taskId, description, current, total));
	}

	/**
	 * AGENT_TASK_END 시점 호출.
	 */
	public void notifyAgentTaskEnd(String internalReqId, String taskId, String description,
			Integer current, Integer total) {
		RequestContext ctx = byInternalReqId.get(internalReqId);
		if (ctx == null) {
			return;
		}
		publishLifecycle(ctx.requestId, Phase.AGENT_TASK_END,
				new ExternalChatLifecycleEvent.AgentTask(taskId, description, current, total));
	}

	/**
	 * DC-614.b/c: turn_changes 메시지 수신 시 DiffController가 호출하여 visible_changes 를 캐시한다.
	 * notifyStreamEnd 시 외부 IDE 가 받는 ExternalChatResult.appliedDiffs / proposedDiffs 를 이 캐시로 채운다.
	 * 외부 IDE bound 가 아닌 internalReqId 는 silent ignore 된다.
	 */
	public void cacheTurnFiles(String internalReqId,
			java.util.List<com.skax.davis.ui.diff.model.TurnFileChange> files) {
		RequestContext ctx = byInternalReqId.get(internalReqId);
		if (ctx == null) {
			return;
		}
		ctx.cachedTurnFiles = files;
	}

	/**
	 * DC-813: turn_changes 처리 시점에 DiffController 가 호출하여 머지 판정 라우팅에
	 * 필요한 turn 식별자와 router 를 캐시한다. notifyStreamEnd 시점에 reviewMode='external'
	 * 이면 이 정보로 {@link PendingDecision} 을 보존한다.
	 *
	 * <p>외부 IDE bound 가 아닌 internalReqId 는 silent ignore 된다.</p>
	 *
	 * @param router apply/reject 를 Runtime turn/ack·turn/reject 로 보내는 콜백
	 *        (DiffController 가 자신의 DiffEngineClient 를 캡처해 전달)
	 */
	public void cacheTurnIdentity(String internalReqId, String workspaceId, String chatId,
			String turnId, DecisionRouter router) {
		RequestContext ctx = byInternalReqId.get(internalReqId);
		if (ctx == null) {
			return;
		}
		ctx.cachedWorkspaceId = workspaceId;
		ctx.cachedChatId = chatId;
		ctx.cachedTurnId = turnId;
		ctx.decisionRouter = router;
	}

	/**
	 * DC-614.c: DiffController 가 reviewMode='external' 외부 bound 여부를 빠르게 확인.
	 * true 면 ChatView inline diff render 를 생략하고 외부 IDE 에 위임한다.
	 */
	public boolean isReviewModeExternal(String internalReqId) {
		RequestContext ctx = byInternalReqId.get(internalReqId);
		return ctx != null && "external".equals(ctx.request.getReviewMode());
	}

	/**
	 * DC-614.b/c: internalReqId 가 외부 IDE bound 인지 빠르게 확인. DiffController 가
	 * turn_changes 처리 시점에 외부 IDE 결과 발행 경로로 분기할지 판단할 때 사용.
	 */
	public boolean isExternalBound(String internalReqId) {
		return internalReqId != null && byInternalReqId.containsKey(internalReqId);
	}

	/**
	 * STREAM_END 시점 호출. 누적된 응답 본문과 함께 done 을 발행한 뒤 컨텍스트 정리.
	 *
	 * <p>DC-614.b/c: ctx.cachedTurnFiles 와 ctx.request 의 autoApplyCodeDiff / reviewMode 에 따라
	 * ExternalChatResult.appliedDiffs (auto-apply) 또는 proposedDiffs (external) 를 채운다.
	 * inline 모드(default) 는 두 필드 모두 null (spec §5.1).</p>
	 */
	public void notifyStreamEnd(String internalReqId, String content) {
		RequestContext ctx = byInternalReqId.get(internalReqId);
		if (ctx == null) {
			return;
		}
		long durationMs = System.currentTimeMillis() - ctx.startedAtMs;
		ExternalChatResult.Builder builder = ExternalChatResult.builder()
				.requestId(ctx.requestId)
				.tabId(ctx.tabId)
				.status("ok")
				.content(content == null ? "" : content)
				.durationMs(durationMs);
		fillResultDiffsIfApplicable(ctx, builder);
		// DC-813: reviewMode='external' 이면 머지 판정을 받을 수 있도록 turn 식별자/hash/router
		// 를 보존한다. completeRequest 전에 호출해야 cachedTurnFiles 등이 살아있다.
		retainPendingDecisionIfExternal(ctx);
		publishLifecycle(ctx.requestId, Phase.DONE, null);
		publishResponse(builder.build());
		completeRequest(ctx);
	}

	/**
	 * DC-813/DC-810: reviewMode='external' + 변경이 있는 turn 이면 {@link PendingDecision} 을
	 * pendingDecisions 에 보존한다. 외부 view 가 이후 apply/reject(또는 하위호환 decide)를
	 * 호출할 때 turn 식별자/summary/router 를 여기서 복원한다.
	 *
	 * <p>DC-810: Runtime DC-809 가 turn 을 역참조하는 키는 {@code externalRequestId}
	 * (= chat_request envelope 의 reqId = {@code ctx.internalReqId})이므로 함께 보존한다.</p>
	 *
	 * <p>직전 turn 의 미결정 pending 정리는 {@link #registerRequest}(다음 요청 시작)에서
	 * 모드 무관하게 수행하므로 여기서는 신규 pending 보존만 담당한다.</p>
	 */
	private void retainPendingDecisionIfExternal(RequestContext ctx) {
		if (!"external".equals(ctx.request.getReviewMode())) {
			return;
		}
		List<com.skax.davis.ui.diff.model.TurnFileChange> files = ctx.cachedTurnFiles;
		if (files == null || files.isEmpty() || ctx.cachedTurnId == null || ctx.decisionRouter == null) {
			return;
		}
		PendingDecision pd = new PendingDecision(
				ctx.requestId, ctx.internalReqId, ctx.cachedWorkspaceId, ctx.cachedChatId,
				ctx.cachedTurnId, ctx.decisionRouter);
		for (com.skax.davis.ui.diff.model.TurnFileChange f : files) {
			if (f.getDiffId() == null) {
				continue;
			}
			// summaryByDiffId 가 diffId 존재의 기준(canonical). hash 검증은 Runtime(DC-809)이
			// 권위적으로 수행하므로 IDE 측 afterHash 캐시는 더 이상 보존하지 않는다.
			pd.summaryByDiffId.put(f.getDiffId(), new DiffSummary(
					f.getPath(), f.getOperation(), countHunksFromDiffText(f.getDiffText())));
		}
		pendingDecisions.put(ctx.requestId, pd);
		if (logger != null) {
			logger.debug("ExternalChatBridge retained pending decision: requestId={} extReqId={} turn={} diffs={}",
					ctx.requestId, ctx.internalReqId, ctx.cachedTurnId, pd.summaryByDiffId.size());
		}
	}

	/**
	 * DC-614.b/c: ctx.cachedTurnFiles 가 있고 모드(autoApply / external) 가 설정되어 있으면
	 * ExternalChatResult.Builder 에 appliedDiffs / proposedDiffs 를 채운다.
	 *
	 * <p>spec §3.2:
	 * <ul>
	 *   <li>auto-apply 모드: appliedDiffs (path/changeKind/hunks 만, afterContent 없음)</li>
	 *   <li>external 모드: proposedDiffs (path/changeKind/hunks/beforeContent/afterContent/afterHash/diffId/truncated)</li>
	 *   <li>inline 모드(default): 채우지 않음 (spec §5.1)</li>
	 * </ul>
	 * </p>
	 */
	private void fillResultDiffsIfApplicable(RequestContext ctx, ExternalChatResult.Builder builder) {
		java.util.List<com.skax.davis.ui.diff.model.TurnFileChange> files = ctx.cachedTurnFiles;
		if (files == null || files.isEmpty()) {
			return;
		}
		if (ctx.request.isAutoApplyCodeDiffOrDefault()) {
			java.util.List<ExternalChatResult.DiffSummary> applied = new java.util.ArrayList<>(files.size());
			for (com.skax.davis.ui.diff.model.TurnFileChange f : files) {
				applied.add(new ExternalChatResult.DiffSummary(
						f.getPath(), f.getOperation(), countHunks(f)));
			}
			builder.appliedDiffs(applied);
			return;
		}
		if ("external".equals(ctx.request.getReviewMode())) {
			java.util.List<ProposedDiff> proposed = new java.util.ArrayList<>(files.size());
			for (com.skax.davis.ui.diff.model.TurnFileChange f : files) {
				// before/after 는 legacy 필드 우선, 비어 있으면 구조화 페이로드의 inline 전문
				// (baseline/modified)으로 보강한다. ref 마커는 여기서 fetch 하지 않는다 —
				// 스트림 종료 동기 경로이므로 기존과 동일하게 null 로 남는다.
				proposed.add(ProposedDiff.builder()
						.path(f.getPath())
						.changeKind(f.getOperation())
						.hunks(countHunks(f))
						.diffId(f.getDiffId())
						.beforeContent(f.getOriginalContent() != null ? f.getOriginalContent() : f.getBaselineText())
						.afterContent(f.getAfterContent() != null ? f.getAfterContent() : f.getModifiedText())
						.afterHash(f.getAfterHash())
						.unifiedDiff(f.getDiffText())
						.truncated(f.isOriginalTruncated() || f.isAfterTruncated() ? Boolean.TRUE : null)
						.build());
			}
			builder.proposedDiffs(proposed);
		}
		// inline 모드: 두 필드 모두 null (spec §5.1)
	}

	/** hunk 수: 구조화 변경 블록이 있으면 블록 수, 없으면 unified diff 텍스트에서 카운트. */
	private static Integer countHunks(com.skax.davis.ui.diff.model.TurnFileChange f) {
		if (f.getChangeBlocks() != null && !f.getChangeBlocks().isEmpty()) {
			return f.getChangeBlocks().size();
		}
		return countHunksFromDiffText(f.getDiffText());
	}

	/** unified diff text 에서 hunk(@@) 카운트. text 가 null/빈 문자열이면 0 또는 1 (operation 에 따라). */
	private static Integer countHunksFromDiffText(String diffText) {
		if (diffText == null || diffText.isEmpty()) {
			return 0;
		}
		int count = 0;
		int idx = 0;
		while ((idx = diffText.indexOf("\n@@", idx)) >= 0) {
			count++;
			idx += 3;
		}
		// 첫 줄이 @@ 로 시작할 수도 있음
		if (diffText.startsWith("@@")) {
			count++;
		}
		return count;
	}

	/**
	 * ERROR 시점 호출. error 상태로 응답 발행 후 컨텍스트 정리.
	 */
	public void notifyError(String internalReqId, String errorMessage, String partialContent) {
		RequestContext ctx = byInternalReqId.get(internalReqId);
		if (ctx == null) {
			return;
		}
		long durationMs = System.currentTimeMillis() - ctx.startedAtMs;
		ExternalChatResult result = ExternalChatResult.builder()
				.requestId(ctx.requestId)
				.tabId(ctx.tabId)
				.status("error")
				.content(partialContent == null ? "" : partialContent)
				.error(errorMessage)
				.durationMs(durationMs)
				.build();
		publishLifecycle(ctx.requestId, Phase.ERROR, null);
		publishResponse(result);
		completeRequest(ctx);
	}

	/**
	 * 사용자가 ChatView 에서 stream cancel 한 경우 호출.
	 */
	public void notifyCancelled(String internalReqId, String partialContent) {
		RequestContext ctx = byInternalReqId.get(internalReqId);
		if (ctx == null) {
			return;
		}
		long durationMs = System.currentTimeMillis() - ctx.startedAtMs;
		ExternalChatResult result = ExternalChatResult.builder()
				.requestId(ctx.requestId)
				.tabId(ctx.tabId)
				.status("cancelled")
				.content(partialContent == null ? "" : partialContent)
				.durationMs(durationMs)
				.build();
		publishLifecycle(ctx.requestId, Phase.CANCELLED, null);
		publishResponse(result);
		completeRequest(ctx);
	}

	/**
	 * 등록 직후 ChatContentView 호출에 실패하여 internalReqId 가 발급되지 않은
	 * 경우 SendToChatHandler 가 호출한다. requestId 를 directly 정리한다.
	 */
	public void abortRequest(String requestId, String errorMessage) {
		RequestContext ctx = byRequestId.get(requestId);
		if (ctx == null) {
			return;
		}
		long durationMs = System.currentTimeMillis() - ctx.startedAtMs;
		ExternalChatResult result = ExternalChatResult.builder()
				.requestId(requestId)
				.tabId(ctx.tabId)
				.status("error")
				.content("")
				.error(errorMessage)
				.durationMs(durationMs)
				.build();
		publishLifecycle(requestId, Phase.ERROR, null);
		publishResponse(result);
		completeRequest(ctx);
	}

	private void completeRequest(RequestContext ctx) {
		byRequestId.remove(ctx.requestId);
		if (ctx.internalReqId != null) {
			byInternalReqId.remove(ctx.internalReqId);
		}
	}

	/**
	 * DC-810 — reviewMode='external' 외부 view 의 제안 diff 적용(apply).
	 * Runtime DC-809 {@code chat/apply_proposed_diff} RPC 로 라우팅하고, 결과를 비동기로
	 * {@value #TOPIC_APPLY_RESPONSE} 토픽에 발행한다(외부는 requestId+diffId 로 매칭).
	 * Eclipse command 는 비동기 round-trip 을 블로킹하지 않으므로 본 메서드도 void 다.
	 *
	 * @param requestId 원 chat request 의 requestId (외부에 노출된 값)
	 * @param diffId 적용 대상 diff 식별자 (apply 필수)
	 * @param expectedAfterHash 적용 후 기대 해시 (null 허용 — Runtime 검증 생략)
	 */
	public void applyProposedDiff(String requestId, String diffId, String expectedAfterHash) {
		decide(requestId, diffId, /*isApply*/ true, expectedAfterHash, /*reason*/ null, applyEmitter);
	}

	/**
	 * DC-810 — reviewMode='external' 외부 view 의 제안 diff 거절(reject).
	 * Runtime DC-809 {@code chat/reject_proposed_diff} RPC 로 라우팅하고, 결과를 비동기로
	 * {@value #TOPIC_REJECT_RESPONSE} 토픽에 발행한다.
	 *
	 * @param requestId 원 chat request 의 requestId
	 * @param diffId 거절 대상 diff 식별자 (null 이면 turn 일괄 거절)
	 * @param reason 거절 사유 (null 허용)
	 */
	public void rejectProposedDiff(String requestId, String diffId, String reason) {
		decide(requestId, diffId, /*isApply*/ false, /*expectedAfterHash*/ null, reason, rejectEmitter);
	}

	/**
	 * DC-813 호환 — reviewMode='external' 머지 판정 통합 입구. {@code decision='apply'|'reject'}
	 * 플래그로 {@link #applyProposedDiff}/{@link #rejectProposedDiff} 와 동일 코어로 위임하며,
	 * 결과는 기존 {@value #TOPIC_DECISION} 토픽에 발행한다(기존 외부 플러그인 하위호환).
	 *
	 * @deprecated DC-810 부터 분리형 {@link #applyProposedDiff}/{@link #rejectProposedDiff}
	 *             (+ {@value #TOPIC_APPLY_RESPONSE}/{@value #TOPIC_REJECT_RESPONSE} 토픽) 권장.
	 */
	@Deprecated
	public void decideProposedDiff(DecideProposedDiffRequest req) {
		final String requestId = req == null ? null : req.getRequestId();
		final String diffId = req == null ? null : req.getDiffId();
		final String decision = req == null ? null : req.getDecision();

		if (requestId == null || decision == null) {
			publishDecisionResult(errorResult(requestId, diffId, decision,
					DecideProposedDiffResult.STATUS_ERROR, "invalid_request"));
			return;
		}
		if (!req.isApply() && !req.isReject()) {
			publishDecisionResult(errorResult(requestId, diffId, decision,
					DecideProposedDiffResult.STATUS_ERROR, "invalid_decision"));
			return;
		}
		decide(requestId, diffId, req.isApply(), req.getExpectedAfterHash(), req.getReason(),
				decideEmitter(decision));
	}

	/**
	 * DC-810 — 머지 판정 공통 코어. 세 진입점(apply/reject/decide)이 공유한다.
	 *
	 * <p>흐름:</p>
	 * <ol>
	 *   <li>requestId 로 {@link PendingDecision} lookup — 없으면 snapshot_unavailable</li>
	 *   <li>동시 호출 가드 (먼저 도착한 결정만 처리 — turn-level 확정)</li>
	 *   <li>diffId 유효성 검사 (apply 는 필수·존재, reject 는 주어졌으면 존재)</li>
	 *   <li>router 로 DC-809 chat RPC 전송 → 응답 status 매핑 후 emitter 로 토픽 발행</li>
	 * </ol>
	 *
	 * <p>hash 검증은 Runtime(DC-809)이 권위적으로 수행한다 — IDE 는 expectedAfterHash 를
	 * 그대로 전달하고 불일치 시 Runtime 응답(status=error, error=hash_mismatch)을 그대로 매핑한다.</p>
	 *
	 * <p>정식 사양: docs/conventions/external-ide-integration.md §3.2.2</p>
	 */
	private void decide(final String requestId, final String diffId, final boolean isApply,
			final String expectedAfterHash, final String reason, final ResultEmitter emitter) {
		if (requestId == null) {
			emitter.error(requestId, diffId, DecideProposedDiffResult.STATUS_ERROR, "invalid_request");
			return;
		}

		final PendingDecision pd = pendingDecisions.get(requestId);
		if (pd == null) {
			// 이미 확정/거절됐거나 외부 bound 가 아닌 requestId.
			emitter.error(requestId, diffId, DecideProposedDiffResult.STATUS_ERROR, "snapshot_unavailable");
			return;
		}

		// 동시 호출 가드 — turn-level 이라 한 번 결정되면 turn snapshot 이 소멸한다.
		// 먼저 도착한 결정만 진행하고 두 번째는 turn_already_finalized.
		if (!pd.finalizing.compareAndSet(false, true)) {
			emitter.error(requestId, diffId, DecideProposedDiffResult.STATUS_ERROR, "turn_already_finalized");
			return;
		}

		// diffId 유효성 — 존재 기준은 summaryByDiffId.
		if (isApply) {
			if (diffId == null) {
				pd.finalizing.set(false);
				emitter.error(requestId, diffId, DecideProposedDiffResult.STATUS_ERROR, "invalid_request");
				return;
			}
			if (!pd.summaryByDiffId.containsKey(diffId)) {
				pd.finalizing.set(false);
				emitter.error(requestId, diffId, DecideProposedDiffResult.STATUS_ERROR, "unknown_diff");
				return;
			}
		} else if (diffId != null && !pd.summaryByDiffId.containsKey(diffId)) {
			// reject 는 diffId 생략 시 turn 일괄. 주어졌으면 이 turn 소속인지 검사(오작동 방지).
			pd.finalizing.set(false);
			emitter.error(requestId, diffId, DecideProposedDiffResult.STATUS_ERROR, "unknown_diff");
			return;
		}

		final DecisionRouter router = pd.router;
		if (router == null) {
			pd.finalizing.set(false);
			emitter.error(requestId, diffId, DecideProposedDiffResult.STATUS_ERROR, "router_unavailable");
			return;
		}

		try {
			CompletableFuture<Map<String, Object>> future = isApply
					? router.apply(pd.externalRequestId, diffId, expectedAfterHash)
					: router.reject(pd.externalRequestId, diffId, reason);
			future.whenComplete((result, ex) -> {
				if (ex != null) {
					pd.finalizing.set(false);
					if (logger != null) {
						logger.warn("decide route failed: requestId={} apply={} err={}",
								requestId, isApply, ex.getMessage());
					}
					emitter.error(requestId, diffId, DecideProposedDiffResult.STATUS_ERROR, "send_failed");
					return;
				}
				// DC-809 응답형태: {status: ok|conflict|error, appliedDiff?/rejectedDiff?, filesRestored?, error?}
				String status = stringValue(result, "status");
				DiffSummary summary = diffId == null ? null : pd.summaryByDiffId.get(diffId);
				if (DecideProposedDiffResult.STATUS_OK.equals(status)) {
					// 확정/거절 성공 → turn snapshot 소멸. pending 제거.
					pendingDecisions.remove(requestId);
					emitter.ok(requestId, diffId, summary, result);
				} else {
					// conflict/error — 재시도 가능하도록 가드 해제, pending 유지.
					pd.finalizing.set(false);
					String mappedStatus = DecideProposedDiffResult.STATUS_CONFLICT.equals(status)
							? DecideProposedDiffResult.STATUS_CONFLICT
							: DecideProposedDiffResult.STATUS_ERROR;
					String err = stringValue(result, "error");
					emitter.error(requestId, diffId, mappedStatus,
							err == null ? (isApply ? "apply_failed" : "reject_failed") : err);
				}
			});
		} catch (Exception e) {
			pd.finalizing.set(false);
			if (logger != null) {
				logger.warn("decide dispatch failed: requestId={} err={}", requestId, e.getMessage());
			}
			emitter.error(requestId, diffId, DecideProposedDiffResult.STATUS_ERROR, "send_failed");
		}
	}

	/**
	 * 코어 {@link #decide} 결과를 각 진입점의 DTO/토픽으로 발행하는 sink.
	 * apply→{@link ExternalApplyResult}/{@value #TOPIC_APPLY_RESPONSE},
	 * reject→{@link ExternalRejectResult}/{@value #TOPIC_REJECT_RESPONSE},
	 * decide(하위호환)→{@link DecideProposedDiffResult}/{@value #TOPIC_DECISION}.
	 */
	private interface ResultEmitter {
		void ok(String requestId, String diffId, DiffSummary summary, Map<String, Object> runtimeResult);

		void error(String requestId, String diffId, String status, String error);
	}

	private final ResultEmitter applyEmitter = new ResultEmitter() {
		@Override
		public void ok(String requestId, String diffId, DiffSummary summary, Map<String, Object> runtimeResult) {
			publishApplyResult(ExternalApplyResult.builder()
					.requestId(requestId).diffId(diffId)
					.status(ExternalApplyResult.STATUS_OK).appliedDiff(summary).build());
		}

		@Override
		public void error(String requestId, String diffId, String status, String error) {
			publishApplyResult(ExternalApplyResult.builder()
					.requestId(requestId).diffId(diffId).status(status).error(error).build());
		}
	};

	private final ResultEmitter rejectEmitter = new ResultEmitter() {
		@Override
		public void ok(String requestId, String diffId, DiffSummary summary, Map<String, Object> runtimeResult) {
			publishRejectResult(ExternalRejectResult.builder()
					.requestId(requestId).diffId(diffId)
					.status(ExternalRejectResult.STATUS_OK).rejectedDiff(summary)
					.filesRestored(stringList(runtimeResult, "filesRestored")).build());
		}

		@Override
		public void error(String requestId, String diffId, String status, String error) {
			publishRejectResult(ExternalRejectResult.builder()
					.requestId(requestId).diffId(diffId).status(status).error(error).build());
		}
	};

	private ResultEmitter decideEmitter(final String decision) {
		return new ResultEmitter() {
			@Override
			public void ok(String requestId, String diffId, DiffSummary summary, Map<String, Object> runtimeResult) {
				publishDecisionResult(DecideProposedDiffResult.builder()
						.requestId(requestId).diffId(diffId).decision(decision)
						.status(DecideProposedDiffResult.STATUS_OK).diff(summary).build());
			}

			@Override
			public void error(String requestId, String diffId, String status, String error) {
				publishDecisionResult(errorResult(requestId, diffId, decision, status, error));
			}
		};
	}

	private static String stringValue(Map<String, Object> map, String key) {
		Object v = map == null ? null : map.get(key);
		return v == null ? null : v.toString();
	}

	/** DC-809 응답의 List 필드(예: filesRestored)를 List<String> 으로 안전 변환. */
	private static List<String> stringList(Map<String, Object> map, String key) {
		Object v = map == null ? null : map.get(key);
		if (!(v instanceof List)) {
			return null;
		}
		List<String> out = new java.util.ArrayList<>();
		for (Object o : (List<?>) v) {
			if (o != null) {
				out.add(o.toString());
			}
		}
		return out;
	}

	private static DecideProposedDiffResult errorResult(String requestId, String diffId,
			String decision, String status, String error) {
		return DecideProposedDiffResult.builder()
				.requestId(requestId).diffId(diffId).decision(decision)
				.status(status).error(error).build();
	}

	private void publishDecisionResult(DecideProposedDiffResult result) {
		publishResultJson(TOPIC_DECISION, result.getRequestId(), serializeOrNull(result, "decision"));
	}

	private void publishApplyResult(ExternalApplyResult result) {
		publishResultJson(TOPIC_APPLY_RESPONSE, result.getRequestId(), serializeOrNull(result, "apply"));
	}

	private void publishRejectResult(ExternalRejectResult result) {
		publishResultJson(TOPIC_REJECT_RESPONSE, result.getRequestId(), serializeOrNull(result, "reject"));
	}

	/** 머지 판정 결과를 JSON 문자열 property 로 IEventBroker 토픽에 발행하는 공통 경로. */
	private void publishResultJson(String topic, String requestId, String resultJson) {
		EventPublisher pub = getPublisher();
		if (pub == null || resultJson == null) {
			return;
		}
		Map<String, Object> props = new HashMap<>();
		props.put(PROPERTY_REQUEST_ID, requestId);
		props.put(PROPERTY_RESULT, resultJson);
		pub.post(topic, props);
	}

	private void publishLifecycle(String requestId, String phase,
			ExternalChatLifecycleEvent.AgentTask agentTask) {
		EventPublisher pub = getPublisher();
		if (pub == null) {
			return;
		}
		// spec §4.1 토픽 테이블 — property keys: requestId(String), phase(String),
		// agentTask(String, JSON). agentTask 를 JSON 문자열로 직렬화해 외부 번들이
		// davis-code 의 AgentTask 타입에 의존하지 않고도 역직렬화 가능하게 한다.
		Map<String, Object> props = new HashMap<>();
		props.put(PROPERTY_REQUEST_ID, requestId);
		props.put(PROPERTY_PHASE, phase);
		if (agentTask != null) {
			String agentTaskJson = serializeOrNull(agentTask, "agentTask");
			if (agentTaskJson != null) {
				props.put(PROPERTY_AGENT_TASK, agentTaskJson);
			}
		}
		pub.post(TOPIC_LIFECYCLE, props);
	}

	private void publishResponse(ExternalChatResult result) {
		EventPublisher pub = getPublisher();
		if (pub == null) {
			return;
		}
		// spec §4.1 토픽 테이블 — property keys: requestId(String), result(String, JSON).
		// ExternalChatResult 객체 전체를 JSON 문자열로 직렬화 — 외부 번들이 자체 DTO 로
		// 역직렬화 가능 (OSGi 클래스로더 분리·Export-Package 강결합 회피).
		String resultJson = serializeOrNull(result, "result");
		if (resultJson == null) {
			return;
		}
		Map<String, Object> props = new HashMap<>();
		props.put(PROPERTY_REQUEST_ID, result.getRequestId());
		props.put(PROPERTY_RESULT, resultJson);
		pub.post(TOPIC_RESPONSE, props);
	}

	private String serializeOrNull(Object value, String fieldName) {
		try {
			return mapper.writeValueAsString(value);
		} catch (JsonProcessingException e) {
			if (logger != null) {
				logger.warn("Failed to serialize {} for external broker — dropping property: {}",
					fieldName, e.getMessage());
			}
			return null;
		}
	}

	private EventPublisher getPublisher() {
		if (publisherResolved) {
			return publisher;
		}
		synchronized (this) {
			if (publisherResolved) {
				return publisher;
			}
			try {
				if (PlatformUI.isWorkbenchRunning()) {
					IEventBroker broker = PlatformUI.getWorkbench().getService(IEventBroker.class);
					if (broker != null) {
						publisher = broker::post;
					}
				}
			} catch (Exception e) {
				if (logger != null) {
					logger.warn("Failed to resolve IEventBroker — lifecycle events will not be published: {}",
						e.getMessage());
				}
			}
			publisherResolved = true;
			return publisher;
		}
	}

	/**
	 * 테스트 전용 — 매핑 상태 reset.
	 */
	public void resetForTest() {
		byRequestId.clear();
		byInternalReqId.clear();
		pendingDecisions.clear();
		publisher = null;
		publisherResolved = false;
	}

	/**
	 * 테스트 전용 — publisher 직접 주입. {@link IEventBroker} 의 EventHandler 가
	 * OSGi internal access restriction 이라 production 인터페이스 그대로 mock 하기
	 * 어려우므로 functional interface 를 노출한다.
	 */
	public void setEventPublisherForTest(EventPublisher publisher) {
		this.publisher = publisher;
		this.publisherResolved = true;
	}

	private static final class RequestContext {
		final String requestId;
		final ExternalChatRequest request;
		final String tabId;
		final long startedAtMs;
		volatile String internalReqId;
		// DC-614.b/c: turn_changes 메시지 도착 시 visible_changes 정보를 캐시한다.
		// notifyStreamEnd 시 외부 IDE가 받는 ExternalChatResult.appliedDiffs / proposedDiffs를
		// 이 캐시로 채운다 (autoApplyCodeDiff=true → appliedDiffs, reviewMode=external → proposedDiffs).
		volatile java.util.List<com.skax.davis.ui.diff.model.TurnFileChange> cachedTurnFiles;
		// DC-813: turn_changes 시점에 캐시하는 turn 식별자 + 머지 판정 router.
		// reviewMode='external' 이면 notifyStreamEnd 에서 PendingDecision 으로 승격된다.
		volatile String cachedWorkspaceId;
		volatile String cachedChatId;
		volatile String cachedTurnId;
		volatile DecisionRouter decisionRouter;

		RequestContext(String requestId, ExternalChatRequest request, String tabId, long startedAtMs) {
			this.requestId = requestId;
			this.request = request;
			this.tabId = tabId;
			this.startedAtMs = startedAtMs;
		}
	}

	/**
	 * DC-813/DC-810 — reviewMode='external' 요청의 머지 판정 보류 상태. stream 종료 후
	 * 외부 view 가 {@link #applyProposedDiff}/{@link #rejectProposedDiff}(또는 하위호환
	 * {@link #decideProposedDiff})를 호출할 때까지 보존된다.
	 */
	private static final class PendingDecision {
		final String requestId;
		// DC-810: Runtime DC-809 가 turn 을 역참조하는 키(= 원 chat request envelope 의 reqId).
		// router 가 chat/apply_proposed_diff·reject_proposed_diff 의 requestId 로 전달한다.
		final String externalRequestId;
		// 로깅/디버그용 turn 식별자. DC-810 라우팅은 externalRequestId 로 하므로 전송엔 미사용.
		final String workspaceId;
		final String chatId;
		final String turnId;
		final DecisionRouter router;
		final Map<String, DiffSummary> summaryByDiffId = new ConcurrentHashMap<>();
		// 동시 호출 가드 — 첫 결정만 진행. true 면 진행 중/확정됨.
		final AtomicBoolean finalizing = new AtomicBoolean(false);

		PendingDecision(String requestId, String externalRequestId, String workspaceId, String chatId,
				String turnId, DecisionRouter router) {
			this.requestId = requestId;
			this.externalRequestId = externalRequestId;
			this.workspaceId = workspaceId;
			this.chatId = chatId;
			this.turnId = turnId;
			this.router = router;
		}
	}
}
