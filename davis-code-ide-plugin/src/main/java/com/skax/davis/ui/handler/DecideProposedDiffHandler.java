package com.skax.davis.ui.handler;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.bridge.ExternalChatBridge;
import com.skax.davis.ui.chat.protocol.external.DecideProposedDiffRequest;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 외부 IDE 플러그인이 reviewMode='external' 자체 view 에서 머지 판정(적용/거절)을
 * davis-code 로 전달하기 위한 parameterized command handler.
 *
 * <p>Command: {@code com.skax.davis.ui.commands.DecideProposedDiff}<br>
 * Parameter: {@code payload} ({@link DecideProposedDiffRequest} JSON 문자열)<br>
 * Return: {@code requestId} (echo) — 결과는 비동기로
 * {@value ExternalChatBridge#TOPIC_DECISION} 토픽에 발행되며 외부는 requestId+diffId
 * 로 매칭한다.</p>
 *
 * <p>DC-813: spec 의 {@code applyProposedDiff} / {@code rejectProposedDiff} 를
 * {@code decision} 플래그를 가진 단일 입구로 통합. apply→turn/ack, reject→turn/reject.</p>
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §3.2.2, §4.1</p>
 *
 * @since 3.2.0
 */
public class DecideProposedDiffHandler extends AbstractHandler {

	public static final String COMMAND_ID = "com.skax.davis.ui.commands.DecideProposedDiff";
	public static final String PARAM_PAYLOAD = "payload";

	private static final Logger logger = tryGetLogger();

	private static Logger tryGetLogger() {
		try {
			return LoggerFactory.getLogger(DecideProposedDiffHandler.class);
		} catch (Throwable t) {
			return null;
		}
	}

	private final ObjectMapper mapper = new ObjectMapper();

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		String payload = event.getParameter(PARAM_PAYLOAD);
		if (payload == null || payload.trim().isEmpty()) {
			throw new ExecutionException("DecideProposedDiff: payload parameter is required");
		}

		DecideProposedDiffRequest request;
		try {
			request = mapper.readValue(payload, DecideProposedDiffRequest.class);
		} catch (Exception parseError) {
			// 파싱 불가 — requestId 를 알 수 없어 토픽 발행 불가. command 예외로 노출.
			throw new ExecutionException(
				"DecideProposedDiff: invalid payload JSON: " + parseError.getMessage(), parseError);
		}

		if (logger != null) {
			logger.debug("DecideProposedDiff received: requestId={} diffId={} decision={}",
				request.getRequestId(), request.getDiffId(), request.getDecision());
		}

		// 검증·라우팅·결과 토픽 발행은 모두 bridge 가 담당 (요청 형식 오류도 토픽으로 통보).
		ExternalChatBridge.getInstance().decideProposedDiff(request);

		// 비동기 — 결과는 TOPIC_DECISION 으로. command 는 즉시 requestId echo 반환.
		return request.getRequestId();
	}
}
