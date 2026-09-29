package com.skax.davis.ui.chat.protocol;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 인증 거부로 처리되지 않은 요청의 종류를 판정한다.
 *
 * <p>Runtime 은 인증 게이트에서 요청을 처리 전에 거부하므로, 채팅 요청·사용자 실행 요청은
 * 재인증 뒤 한 번 다시 보낼 수 있다({@link AuthRejectionResendGate}). 다시 보낼 수 없을 때는
 * 보내지 못했다고 알리고, 채팅 요청이면 입력 내용을 입력창에 되돌려 사용자가 직접 보내게 한다.</p>
 *
 * <p>로거 등 플랫폼 의존 static 필드를 두지 않는다 — 단위 테스트에서 클래스 초기화가 실패한다.</p>
 */
public final class AuthRejectedRequest {

	/** 요청을 보내지 못했을 때 사용자에게 보여 줄 안내 */
	public static final String NOT_SENT_NOTICE = "인증이 만료돼 요청을 보내지 못했습니다. 다시 보내 주세요.";

	public enum Handling {
		/** 사용자 채팅 요청 — 턴을 끝내고 입력 내용을 입력창에 되돌린다 */
		CHAT_TURN,
		/** 응답 중 즉시 전송한 대기열 입력 — 대기열 항목을 로컬 대기로 되돌린다 */
		MID_TURN_INPUT,
		/** 사용자가 실행한 셸 명령·파일 변경 */
		USER_ACTION,
		/** 에이전트 질문·승인 요청에 대한 응답 — 대기 상태가 이미 풀렸을 수 있어 다시 보내지 않는다 */
		HIL_RESPONSE,
		/** 화면이 스스로 다시 조회하는 요청 — 알리지 않는다 */
		BACKGROUND
	}

	/** 사용자가 직접 실행해 결과를 기다리는 요청 (셸 명령, 파일 변경) */
	private static final Set<String> USER_ACTIONS = new HashSet<>(Arrays.asList(
		ChatAction.TOOL_INVOKE,
		ChatAction.APPLY_PROPOSED_DIFF,
		ChatAction.REJECT_PROPOSED_DIFF,
		DiffAction.TURN_ACK,
		DiffAction.TURN_REJECT,
		DiffAction.CHAT_REWIND));

	/** 에이전트 질문·승인 요청에 대한 응답 */
	private static final Set<String> HIL_RESPONSES = new HashSet<>(Arrays.asList(
		ChatAction.USER_ANSWER,
		ChatAction.TOOL_APPROVAL_RESPONSE,
		ChatAction.PLAN_APPROVAL_RESPONSE));

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static final AuthRejectedRequest UNKNOWN = new AuthRejectedRequest(Handling.BACKGROUND, "");

	private final Handling handling;
	private final String promptText;

	private AuthRejectedRequest(Handling handling, String promptText) {
		this.handling = handling;
		this.promptText = promptText;
	}

	/**
	 * 보낸 요청 원문(JSON)으로 판정한다. 원문이 없거나 해석할 수 없으면 알리지 않는 요청으로 본다.
	 */
	public static AuthRejectedRequest of(String rawMessage) {
		if (rawMessage == null || rawMessage.trim().isEmpty()) {
			return UNKNOWN;
		}
		JsonNode node;
		try {
			node = MAPPER.readTree(rawMessage);
		} catch (Exception e) {
			return UNKNOWN;
		}
		String action = node.path("action").asText("");
		if (ChatAction.CHAT_REQUEST.equals(action)) {
			JsonNode data = node.path("data");
			if (data.path("midTurnInject").asBoolean(false)) {
				return new AuthRejectedRequest(Handling.MID_TURN_INPUT, "");
			}
			return new AuthRejectedRequest(Handling.CHAT_TURN, data.path("query").asText(""));
		}
		if (USER_ACTIONS.contains(action)) {
			return new AuthRejectedRequest(Handling.USER_ACTION, "");
		}
		if (HIL_RESPONSES.contains(action)) {
			return new AuthRejectedRequest(Handling.HIL_RESPONSE, "");
		}
		return UNKNOWN;
	}

	public Handling getHandling() {
		return handling;
	}

	/** 입력창에 되돌릴 채팅 입력 내용. 채팅 요청이 아니거나 내용이 없으면 빈 문자열 */
	public String getPromptText() {
		return promptText;
	}
}
