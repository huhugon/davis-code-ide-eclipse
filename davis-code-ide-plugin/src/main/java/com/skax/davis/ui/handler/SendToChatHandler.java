package com.skax.davis.ui.handler;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.Path;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.bridge.ExternalChatBridge;
import com.skax.davis.ui.chat.model.ChatTargetResourceItem;
import com.skax.davis.ui.chat.model.ChatTargetResourceItem.ResourceType;
import com.skax.davis.ui.chat.protocol.external.ExternalChatRequest;
import com.skax.davis.ui.chat.service.ChatTargetResourceRepository;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.chat.view.ChatView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 외부 IDE 플러그인이 davis-code 채팅 진입점을 호출하기 위한 parameterized command handler.
 *
 * <p>Command: {@code com.skax.davis.ui.commands.SendToChat}<br>
 * Parameter: {@code payload} (ExternalChatRequest JSON 문자열)<br>
 * Return: {@code requestId} (UUID hex 문자열) — IEventBroker 토픽
 * {@value ExternalChatBridge#TOPIC_RESPONSE} 와 {@value ExternalChatBridge#TOPIC_LIFECYCLE}
 * 로 매칭한다.</p>
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §3, §4.1, §5.1</p>
 *
 * <h3>SP#18 단건 §5.1 스코프</h3>
 * <ul>
 *   <li>autoApplyCodeDiff=false + reviewMode='inline' (또는 생략) — ChatView 내장 검토 흐름</li>
 *   <li>autoApplyCodeDiff=true — DC-614 (Headless Auto-Apply Pipeline) 머지 후 정식 지원.
 *       현 단계는 abort 처리 (SP#18 스코프 외)</li>
 *   <li>reviewMode='external' — SP#19+ DiffEngine 통합 작업으로 분리.
 *       현 단계는 abort 처리 (SP#18 스코프 외)</li>
 *   <li>autoApply + reviewMode='external' 충돌 (spec §3.2.1) — abort 처리</li>
 * </ul>
 *
 * @since 3.2.0
 */
public class SendToChatHandler extends AbstractHandler {

	public static final String COMMAND_ID = "com.skax.davis.ui.commands.SendToChat";
	public static final String PARAM_PAYLOAD = "payload";

	// 외부 플러그인이 machine-readable string 매칭에 사용. spec §3.2.1 정의 키는
	// spec 표기 그대로, 신규 키는 snake_case 통일. milestone 식별자(sp18/dc614)는
	// 포함하지 않는다 (구현 진척에 따라 키가 바뀌면 외부 호환 깨짐).
	static final String ERROR_REVIEW_MODE_CONFLICT = "reviewMode_conflicts_with_autoApply"; // spec §3.2.1
	static final String ERROR_CHAT_VIEW_UNAVAILABLE = "chat_view_unavailable";
	static final String ERROR_PROMPT_REQUIRED = "prompt_required";
	static final String ERROR_AUTO_SUBMIT_FALSE_NOT_SUPPORTED = "auto_submit_false_not_supported";
	static final String ERROR_AUTO_APPLY_NOT_SUPPORTED = "auto_apply_not_supported";
	static final String ERROR_REVIEW_MODE_EXTERNAL_NOT_SUPPORTED = "review_mode_external_not_supported";
	static final String ERROR_SEND_FAILED = "send_failed";
	// spec §6.2 busy 가드
	static final String ERROR_CHAT_BUSY = "chat_busy";
	static final String ERROR_PROMPT_INPUT_BUSY = "prompt_input_busy";

	// DavisLogger 는 OSGi Platform.getLog() 의존이라 unit test 환경에서 static initializer
	// 실패. nullable 로 두고 호출부는 null 체크.
	private static final Logger logger = tryGetLogger();

	private static Logger tryGetLogger() {
		try {
			return LoggerFactory.getLogger(SendToChatHandler.class);
		} catch (Throwable t) {
			return null;
		}
	}

	private final ObjectMapper mapper = new ObjectMapper();

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		String payload = event.getParameter(PARAM_PAYLOAD);
		if (payload == null || payload.trim().isEmpty()) {
			throw new ExecutionException("SendToChat: payload parameter is required");
		}

		ExternalChatRequest request;
		try {
			request = mapper.readValue(payload, ExternalChatRequest.class);
		} catch (Exception parseError) {
			throw new ExecutionException("SendToChat: invalid payload JSON: " + parseError.getMessage(), parseError);
		}

		// spec §3.1 prompt is optional. 그러나 autoSubmit=true (default) 면 보낼 메시지가
		// 없어 모순 — 명시적 에러로 호출자 버그 노출.
		boolean hasPrompt = request.getPrompt() != null && !request.getPrompt().trim().isEmpty();
		if (request.isAutoSubmitOrDefault() && !hasPrompt) {
			ExternalChatBridge bridge = ExternalChatBridge.getInstance();
			String requestId = bridge.registerRequest(request, null);
			bridge.abortRequest(requestId, ERROR_PROMPT_REQUIRED);
			return requestId;
		}

		// SP#18 스코프 외 — autoSubmit=false 는 외부 플러그인이 입력란만 채우고 사용자가
		// 직접 send 하기를 기대하나, 사용자 send 의 reqId 가 외부 매핑과 자동 연결되지 않는다.
		// SP#19+ 에서 사용자 driven submit ↔ 외부 requestId 매핑 흐름 추가 후 정식 지원.
		// 현 단계는 spec §6.1 "최종 결과 1회 발행" 보장을 위해 abort 처리.
		if (!request.isAutoSubmitOrDefault()) {
			ExternalChatBridge bridge = ExternalChatBridge.getInstance();
			String requestId = bridge.registerRequest(request, null);
			bridge.abortRequest(requestId, ERROR_AUTO_SUBMIT_FALSE_NOT_SUPPORTED);
			return requestId;
		}

		// spec §3.2.1 — autoApplyCodeDiff=true + reviewMode='external' 충돌 조기 노출
		if (request.isAutoApplyCodeDiffOrDefault()
				&& "external".equals(request.getReviewMode())) {
			ExternalChatBridge bridge = ExternalChatBridge.getInstance();
			String requestId = bridge.registerRequest(request, null);
			bridge.abortRequest(requestId, ERROR_REVIEW_MODE_CONFLICT);
			return requestId;
		}

		// DC-614.f: autoApplyCodeDiff=true 게이트 해제 (DC-614 Runtime PR #309 머지로 인프라 진입).
		// ChatContentView.handleSendMessageFromExternal(.., autoApplyCodeDiff) 로 전달되어
		// chat_request 페이로드의 autoApplyCodeDiff=true 가 Runtime 측 stream end 분기를
		// 자동 finalize 모드로 전환한다. 안전망(Path Lock / Dirty Editor Guard / hash 검증 /
		// Tier0 syntax)은 Runtime finalize_pending 내부에서 그대로 유지.

		// DC-614.c: reviewMode='external' 게이트 해제. 외부 IDE 가 자체 diff/after-source view 로
		// 사용자 결정을 받는 경우 ChatView inline render 를 생략하고 ExternalChatResult.proposedDiffs
		// 로 변경 제안을 1회 발행한다. ChatContentView → ChatWebSocketManager → chat_request
		// 페이로드 (reviewMode=external) → DiffController inline skip → ExternalChatBridge
		// notifyStreamEnd 시 proposedDiffs 채움 통합 흐름.
		// 상수 ERROR_REVIEW_MODE_EXTERNAL_NOT_SUPPORTED 는 외부 호환 위해 유지 (사용 없음).

		ChatContentView contentView = activateChatViewAndGetActive(request.getTargetTabOrDefault());
		if (contentView == null) {
			ExternalChatBridge bridge = ExternalChatBridge.getInstance();
			String requestId = bridge.registerRequest(request, null);
			bridge.abortRequest(requestId, ERROR_CHAT_VIEW_UNAVAILABLE);
			return requestId;
		}

		// HIGH-5: tabId = ChatContentView.csid (안정적 탭 식별자)
		String tabId = contentView.getCsid();
		ExternalChatBridge bridge = ExternalChatBridge.getInstance();

		// spec §6.2 busy 가드 — UI thread 에서 isProcessingMessage / inputArea 상태 검사.
		// 진행 중 응답이 있거나 사용자가 입력란을 점유 중이면 즉시 거절. 외부 플러그인이
		// 자동 재시도하지 않게 한다 (사용자 데이터 손실 방지).
		String busyError = checkBusyOnUiThread(contentView);
		if (busyError != null) {
			String requestId = bridge.registerRequest(request, tabId);
			bridge.abortRequest(requestId, busyError);
			return requestId;
		}

		// spec §6.2 동시 외부 요청 가드 — 다른 외부 요청이 PENDING/STREAMING 상태면 거절.
		// stream end 결과 섞임 방지. 외부 플러그인이 직렬화 책임 명시.
		if (bridge.hasActiveRequest()) {
			String requestId = bridge.registerRequest(request, tabId);
			bridge.abortRequest(requestId, ERROR_CHAT_BUSY);
			return requestId;
		}

		String requestId = bridge.registerRequest(request, tabId);

		// HIGH-6: selection.file 을 resourcePaths 에 자동 추가 (외부 플러그인 편의)
		attachResources(contentView, request);
		attachSelectionResource(contentView, request);

		// 단건 §5.1 — UI 스레드에서 prompt 입력 + autoSubmit 흐름 트리거.
		// autoSubmit=false 는 위에서 abort 됐으므로 여기서는 항상 autoSubmit=true.
		// DC-614.f: autoApplyCodeDiff 를 ChatContentView 로 전달 → chat_request 페이로드에 포함.
		// DC-614.c: reviewMode 를 함께 전달 → external 모드면 ChatView inline 생략 + proposedDiffs 발행.
		final String composedPrompt = composePrompt(request);
		final boolean autoApplyCodeDiff = request.isAutoApplyCodeDiffOrDefault();
		final String reviewMode = request.getReviewMode();
		Display display = Display.getDefault();
		display.asyncExec(() -> {
			try {
				String internalReqId = contentView.handleSendMessageFromExternal(
						composedPrompt, requestId, autoApplyCodeDiff, reviewMode);
				if (internalReqId == null) {
					// websocketManager 부재 / message blank 등으로 송신 실패. spec §6.1
					// "최종 결과 1회 발행" 보장 위해 즉시 error 발행.
					if (logger != null) {
						logger.warn("SendToChat send failed (websocket unavailable?): requestId={}", requestId);
					}
					bridge.abortRequest(requestId, ERROR_SEND_FAILED);
					return;
				}
				if (logger != null) {
					logger.debug("SendToChat dispatched: requestId={}, internalReqId={}, callerTag={}",
						requestId, internalReqId, request.getCallerTag());
				}
			} catch (Exception ex) {
				if (logger != null) {
					logger.error("SendToChat dispatch failed: requestId=" + requestId, ex);
				}
				bridge.abortRequest(requestId, ERROR_SEND_FAILED);
			}
		});

		return requestId;
	}

	/**
	 * spec §5.1 — 외부 플러그인은 보통 prompt 에 selection 정보를 텍스트로 임베딩한다.
	 * 본 handler 는 selection 객체 형태의 page-aware 정보를 davis-code 의 LLM context 에
	 * 추가하기 위해 prompt 끝에 간략한 위치 메타를 첨부한다 (외부 플러그인이 이미 prompt 에
	 * 임베딩했어도 LLM 은 중복을 무해하게 처리).
	 */
	static String composePrompt(ExternalChatRequest request) {
		String prompt = request.getPrompt() == null ? "" : request.getPrompt();
		ExternalChatRequest.Selection sel = request.getSelection();
		if (sel == null || sel.getFile() == null || sel.getFile().isEmpty()) {
			return prompt;
		}
		StringBuilder sb = new StringBuilder(prompt);
		if (sb.length() > 0) {
			sb.append("\n\n");
		}
		sb.append("---\nselection: ").append(sel.getFile())
		  .append(":").append(sel.getStartLine())
		  .append("-").append(sel.getEndLine());
		if (sel.getText() != null && !sel.getText().isEmpty()) {
			sb.append("\n```\n").append(sel.getText()).append("\n```");
		}
		return sb.toString();
	}

	/**
	 * spec §6.2 — UI thread 에서 isProcessingMessage / inputArea 텍스트 검사.
	 *
	 * <p>UI thread 외부에서 호출돼도 안전하도록 {@link Display#syncExec} 로 검사 실행.
	 * Handler 자체가 UI thread 에서 호출되는 경우 cycle 없이 즉시 실행된다.</p>
	 *
	 * @return chat_busy / prompt_input_busy / null. busy 가 아니면 null.
	 */
	private String checkBusyOnUiThread(ChatContentView contentView) {
		final String[] result = new String[1];
		Runnable check = () -> {
			if (contentView.isChatBusy()) {
				result[0] = ERROR_CHAT_BUSY;
			} else if (contentView.isPromptInputBusy()) {
				result[0] = ERROR_PROMPT_INPUT_BUSY;
			}
		};
		Display display = Display.getDefault();
		if (display.getThread() == Thread.currentThread()) {
			check.run();
		} else {
			display.syncExec(check);
		}
		return result[0];
	}

	private ChatContentView activateChatViewAndGetActive(String targetTab) {
		try {
			if (!PlatformUI.isWorkbenchRunning()) {
				return null;
			}
			IWorkbench workbench = PlatformUI.getWorkbench();
			IWorkbenchWindow window = workbench.getActiveWorkbenchWindow();
			if (window == null) {
				return null;
			}
			IWorkbenchPage page = window.getActivePage();
			if (page == null) {
				return null;
			}
			IViewPart view = page.findView(ChatView.ID);
			if (view == null) {
				view = page.showView(ChatView.ID);
			} else {
				page.activate(view);
			}
			if (!(view instanceof ChatView)) {
				return null;
			}
			ChatView chatView = (ChatView) view;
			// SP#18 단건: targetTab='new' 처리는 후속(§5.2 BSMS) — 현 단계는 active tab.
			return chatView.getActiveContentView();
		} catch (Exception e) {
			if (logger != null) {
				logger.warn("activateChatViewAndGetActive failed: {}", e.getMessage());
			}
			return null;
		}
	}

	private void attachResources(ChatContentView contentView, ExternalChatRequest request) {
		if (request.getResourcePaths() == null || request.getResourcePaths().isEmpty()) {
			return;
		}
		ChatTargetResourceRepository repository = contentView.getResourceRepository();
		if (repository == null) {
			return;
		}
		for (String absolutePath : request.getResourcePaths()) {
			attachOne(repository, absolutePath);
		}
	}

	private void attachSelectionResource(ChatContentView contentView, ExternalChatRequest request) {
		ExternalChatRequest.Selection sel = request.getSelection();
		if (sel == null || sel.getFile() == null || sel.getFile().isEmpty()) {
			return;
		}
		ChatTargetResourceRepository repository = contentView.getResourceRepository();
		if (repository == null) {
			return;
		}
		attachOne(repository, sel.getFile());
	}

	private void attachOne(ChatTargetResourceRepository repository, String absolutePath) {
		if (absolutePath == null || absolutePath.isEmpty()) {
			return;
		}
		try {
			if (repository.containsResource(absolutePath)) {
				return;
			}
			IPath path = Path.fromOSString(absolutePath);
			IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
			IFile[] files = root.findFilesForLocationURI(path.toFile().toURI());
			if (files.length == 0) {
				if (logger != null) {
					logger.debug("SendToChat: resource not in workspace, skipping: {}", absolutePath);
				}
				return;
			}
			IResource resource = files[0];
			ChatTargetResourceItem item = new ChatTargetResourceItem(
				resource.getName(),
				resource.getProjectRelativePath().toString(),
				absolutePath,
				resource.getProject(),
				ResourceType.FILE);
			repository.addResource(item);
		} catch (Exception e) {
			if (logger != null) {
				logger.warn("SendToChat: failed to attach resource {}: {}", absolutePath, e.getMessage());
			}
		}
	}
}
