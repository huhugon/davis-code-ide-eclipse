package com.skax.davis.ui.handler;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.bridge.ExternalChatBridge;
import com.skax.davis.ui.chat.protocol.external.ApplyProposedDiffRequest;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * DC-810 — 외부 IDE 플러그인이 reviewMode='external' 자체 view 에서 제안 diff 를 적용할 때
 * davis-code 로 전달하기 위한 parameterized command handler.
 *
 * <p>Command: {@code com.skax.davis.ui.commands.ApplyProposedDiff}<br>
 * Parameter: {@code payload} ({@link ApplyProposedDiffRequest} JSON 문자열)<br>
 * Return: {@code requestId} (echo) — 결과는 비동기로
 * {@value ExternalChatBridge#TOPIC_APPLY_RESPONSE} 토픽에 발행되며 외부는 requestId+diffId
 * 로 매칭한다.</p>
 *
 * <p>DC-813 의 통합 {@code DecideProposedDiff} 와 병행 유지(하위호환). 신규 외부 플러그인은
 * 본 분리형 command + {@value ExternalChatBridge#TOPIC_APPLY_RESPONSE} 토픽을 권장한다.</p>
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §3.2.2.A, §4.1</p>
 *
 * @since 3.3.0
 */
public class ApplyProposedDiffHandler extends AbstractHandler {

	public static final String COMMAND_ID = "com.skax.davis.ui.commands.ApplyProposedDiff";
	public static final String PARAM_PAYLOAD = "payload";

	private static final Logger logger = tryGetLogger();

	private static Logger tryGetLogger() {
		try {
			return LoggerFactory.getLogger(ApplyProposedDiffHandler.class);
		} catch (Throwable t) {
			return null;
		}
	}

	private final ObjectMapper mapper = new ObjectMapper();

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		String payload = event.getParameter(PARAM_PAYLOAD);
		if (payload == null || payload.trim().isEmpty()) {
			throw new ExecutionException("ApplyProposedDiff: payload parameter is required");
		}

		ApplyProposedDiffRequest request;
		try {
			request = mapper.readValue(payload, ApplyProposedDiffRequest.class);
		} catch (Exception parseError) {
			// 파싱 불가 — requestId 를 알 수 없어 토픽 발행 불가. command 예외로 노출.
			throw new ExecutionException(
				"ApplyProposedDiff: invalid payload JSON: " + parseError.getMessage(), parseError);
		}

		if (logger != null) {
			logger.debug("ApplyProposedDiff received: requestId={} diffId={}",
				request.getRequestId(), request.getDiffId());
		}

		// 검증·라우팅·결과 토픽 발행은 모두 bridge 가 담당 (요청 형식 오류도 토픽으로 통보).
		ExternalChatBridge.getInstance().applyProposedDiff(
			request.getRequestId(), request.getDiffId(), request.getExpectedAfterHash());

		// 비동기 — 결과는 TOPIC_APPLY_RESPONSE 로. command 는 즉시 requestId echo 반환.
		return request.getRequestId();
	}
}
