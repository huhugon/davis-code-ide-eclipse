package com.skax.davis.ui.chat.protocol;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.model.ImageAttachmentItem;
import com.skax.davis.ui.chat.protocol.DiffAction;
import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.util.EditorInfoExtractor;
import com.skax.davis.util.PluginUniqueId;
import com.skax.davis.ui.chat.protocol.DiffAction;
import org.osgi.framework.FrameworkUtil;

/**
 * Factory for WebSocket message serialization/deserialization
 */
public class MessageFactory {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 기본 분기가 마지막으로 무시한 메시지 종류 — 계약 시험이 읽는 관측 지점.
     *
     * <p>기본 분기가 무시로 바뀌면서 "적응하지 않은 s2c" 와 "의도적으로 표시하지 않는
     * s2c" 가 둘 다 {@code null} 이 됐다. 반환값만으로는 구분되지 않아, 계약 시험이
     * 미적응 메시지를 더는 잡지 못한다. 무시한 종류를 여기 남겨 그 구분을 되돌린다.
     *
     * <p>프로덕션 흐름은 이 값을 읽지 않는다. 문자열 대입뿐이라 실패해도 흐름에 영향이
     * 없고, 마지막 값만 필요해 경합을 따지지 않는다.
     */
    private static volatile String lastIgnoredType;

    /**
     * 기본 분기가 마지막으로 무시한 종류를 돌려주고 비운다 — 계약 시험 전용.
     *
     * <p>프로덕션 코드는 부르지 않는다. 비우고 돌려주는 것은 시험이 회차 사이 초기화를
     * 잊어 앞 회차의 값을 이번 것으로 읽는 일을 막기 위해서다.
     *
     * @return 무시한 {@code kind/action}, 마지막 호출 이후 무시가 없었으면 {@code null}
     */
    public static String consumeLastIgnoredType() {
        String ignored = lastIgnoredType;
        lastIgnoredType = null;
        return ignored;
    }

    /**
     * 빠른 경로(예: ADR-007 ping/pong) 처리용 공유 ObjectMapper getter.
     * 별도 인스턴스 생성을 피해 메모리/초기화 비용을 절감한다.
     */
    public static ObjectMapper getObjectMapper() {
        return objectMapper;
    }

    /**
     * Parse JSON string to WebSocketMessage
     */
    public static WebSocketMessage parse(String jsonString) {
        try {
            return objectMapper.readValue(jsonString, WebSocketMessage.class);
        } catch (Exception e) {
            throw new MessageParseException("Failed to parse WebSocket message: " + jsonString, e);
        }
    }

    /**
     * Serialize WebSocketMessage to JSON string
     */
    public static String serialize(WebSocketMessage message) {
        try {
            return objectMapper.writeValueAsString(message);
        } catch (Exception e) {
            throw new MessageSerializeException("Failed to serialize WebSocket message: " + message, e);
        }
    }

    public static WebSocketMessage createToolInvoke(
            String toolName, Map<String, Object> toolArgs, String chatId, boolean requiresRuntimeApproval) {
        Map<String, Object> data = new HashMap<>();
        // 호출자 맵을 그대로 넣지 않고 복사한다 — 아래에서 넣는 플래그가 호출자 쪽으로 새어
        // 나가면 안 되고, 직렬화 시점까지 호출자가 맵을 계속 들고 있어도 페이로드가 흔들리지 않는다.
        Map<String, Object> args = toolArgs != null ? new HashMap<>(toolArgs) : new HashMap<>();
        // requiresRuntimeApproval = (판정이 'ask') — 경로 B 는 IDE 가 사전 모달을 생략하고
        // (ADR-012 §3) Runtime 의 HIL 게이트에 승인을 위임한다는 신호다.
        //
        // 자리는 tool_args 안이다. VSCode VsCodeCommandExecutor.runAndFeed 가 이 위치로 보내고,
        // Runtime ToolInvokeData 는 data 레벨의 미지 필드를 pydantic 기본값(extra=ignore)으로
        // 조용히 버린다 — data 레벨에 두면 Runtime 이 이 게이트를 구현하는 날 Eclipse 만
        // 신호가 닿지 않는데 아무 오류도 나지 않는다. 값이 false 여도 넣는 것 역시 VSCode 와
        // 같다: 키의 부재와 false 를 Runtime 이 구분할 필요가 없게 한다.
        args.put("requires_runtime_approval", requiresRuntimeApproval);
        data.put("tool_name", toolName);
        data.put("tool_args", args);
        if (chatId != null && !chatId.trim().isEmpty()) {
            data.put("chat_id", chatId);
        }

        WebSocketMessage.Builder builder = WebSocketMessage.builder()
            .kind(MessageKind.TOOL)
            .action(ChatAction.TOOL_INVOKE)
            .reqId(UUID.randomUUID().toString())
            .data(data);
        if (chatId != null && !chatId.trim().isEmpty()) {
            builder.chatId(chatId);
        }
        return builder.build();
    }

    public static WebSocketMessage createToolInvoke(String toolName, Map<String, Object> toolArgs, String chatId) {
        return createToolInvoke(toolName, toolArgs, chatId, false);
    }


    /**
     * Convert new WebSocketMessage to legacy ChatResponse for backward compatibility
     *
     * @param message WebSocket message to convert
     * @return ChatResponse or null if message should be filtered (e.g., diff engine messages)
     */
    public static ChatResponse toLegacyChatResponse(ChatWebSocketManager websocketManager, WebSocketMessage message) {
        // Diff Engine messages are handled directly by DiffController
        if (MessageKind.DIFF.equals(message.getKind())) {
            return null;
        }

        String messageType = message.getMessageType();
        ChatResponse response = null;

        switch (messageType) {
            case "chat/chat_request":
                // Runtime 발신 합성 요청(세션 루프 재주입 등, isMeta)도 그대로 변환한다 —
                // 숨김은 ChatContentView 의 CHAT_REQUEST 분기가 담당한다. 여기서 걸러버리면
                // "보이지 않는 턴 경계"가 사라져 JS 의 같은 턴 버블 재사용(DC-1112)이
                // 루프 턴들을 한 버블로 병합한다 (StreamLaneUtil.isMetaChatRequest 참조).
                // 사용자 request 메시지 history 복원용
                response = new ChatResponse(ChatResponse.Type.CHAT_REQUEST, message.getDataString("query"));
                response.setChatId(message.getChatId());
                // DC-949: 첨부 이미지 복원 (null-safe). Runtime 재생 shape: [{data, media_type}]
                response.setImages(extractImages(message.getDataValue("images")));
                // DC-1322: 모델 변경 안내선 복원용 — 저장된 요청의 model 오버라이드값(data.model).
                response.setData(message.getData());
                break;
            case "chat/stream_start":
                response = new ChatResponse(ChatResponse.Type.STREAM_START, "");
                // origin(턴 출처) 보존 — stream_end 의 terminal 과 같은 이유다.
                // origin='schedule' 은 "사용자가 보내지 않았지만 버리면 안 되는 스트림"이라는
                // 유일한 근거라, 여기서 떨어뜨리면 예약 발화가 화면에 영영 나타나지 않는다.
                response.setData(message.getData());
                break;
            case "chat/stream_end":
                response = new ChatResponse(ChatResponse.Type.STREAM_END, "");
                response.setData(message.getData());
                // 실패로 끝난 턴의 분류 코드 (예: OPENAI_BADREQUEST_IMAGE_UNSUPPORTED). 정상 종료면 null.
                String endErrorCode = message.getDataString("errorCode");
                if (endErrorCode != null && !endErrorCode.isEmpty()) {
                    response.setErrorCode(endErrorCode);
                }
                // DC-1019: extract tokenUsage from data if present
                extractTokenUsage(response, message);
                extractTurnUsage(response, message);
                break;
            case "chat/stream_chunk":
                response = convertStreamChunk(message);
                break;
            case "chat/error":
            case "chat_history/error":
            case "workspace/error":
            case "system/error":
            case "auth/error":
                response = convertError(message);
                break;
            case "auth/auth_state":
            case "auth/auth_request":
                response = convertAuthResponse(message);
                break;
            case "chat/user_question":
                response = convertUserQuestion(message);
                break;
            case "chat/interrupt_expired":
                // Runtime 이 응답 없이 끝낸 확인 요청 — 스트림에 속하지 않는다(streamId·replyTo 없음).
                response = new ChatResponse(ChatResponse.Type.INTERRUPT_EXPIRED, "");
                response.setChatId(message.getChatId());
                response.setData(message.getData());
                break;
            case "system/connected":
            case "system/disconnected":
            	// do-nothing
            	break;
            case "workspace/workspace_sync":
            case "workspace/workspace_state":
           		response = convertWorkspaceState(message);
            	break;
            case "workspace/permission_mode_changed":
                response = convertPermissionModeChanged(message);
                break;
            case "agent_config/ack":
            case "agent_config/config_status":
                // DC-1929: 설정 새로고침 결과 / 반영 시점 조회 — 신규 POJO 없이 data Map을 그대로 전달.
                // 주의: config_reload 요청의 응답은 action="config_reload"가 아니라 범용
                // "ack"로 온다(다른 도메인의 ack와 재사용,
                // agent_config_service.py._handle_config_reload). config_status만 action을
                // 그대로 echo한다.
                response = convertAgentConfig(message);
                break;
            case "chat_history/chat_history_list":
            case "chat_history/chat_history_add":
            case "chat_history/chat_history_remove":
            case "chat_history/chat_history_title":
           		response = convertHistoryData(message);
            	break;
            case "chat_history/chat_history_load_complete":
                response = new ChatResponse(ChatResponse.Type.CHAT_HISTORY_LOAD_COMPLETE, null);
                break;
            case "tool/tool_result":
                // Run & Send to AI 결과 — Runtime이 TOOL_INVOKE에 대한 응답으로 전송
                // replyTo = 원 TOOL_INVOKE의 reqId (= IDE의 toolCallId)
                response = convertToolResult(message);
                break;
            case "chat/ack":
                // 턴 도중 입력 큐잉 결과(data.queued)만 전달한다. 그 밖의 chat ack 는 종전대로 무시.
                response = message.getDataValue("queued") != null ? convertMidTurnQueueAck(message) : null;
                break;
            case "auth/ack":
            case "workspace/ack":
            case "chat_history/ack":
            case "system/ack":
            case "system/update_available":
            case "system/ping":
            case "system/pong":
            	// do-nothing - these are handled elsewhere or not displayed in chat
            	// system/ack, system/pong: 케이스 누락 시 default 분기의 SYSTEM 폴백이
            	// "[ack] ...", "[pong] null" 을 채팅 버블로 노출한다 (다른 ack와 동일 취급).
            	break;
            case "workspace/project_added":
            case "workspace/project_updated":
            case "workspace/project_removed":
                // 프로젝트 델타 ack — 프로토콜 내부 응답이라 채팅에 표시하지 않는다.
                // 케이스 누락 시 default 분기가 "[action] message"로 채팅 버블에 노출된다.
                break;
            // kind=loop 는 ChatWebSocketManager.receiveMessage 가 상류에서 가로채
            // LoopStatusBroker 로 라우팅한다 — 여기 도달하지 않는다 (worktree 와 동일).
            // (루프 종료 통지는 kind=loop가 아니라 notification 채널로 도착한다.)
            // kind=job 도 같은 상류 경로로 JobEventBroker 에 라우팅된다 — 잡 패널 동기화
            // (job_status push·재접속 job_list 스냅샷)는 채팅 표면을 타지 않는다.
            default:
                // 모르는 종류는 무시한다 — 사용자에게 보이지 않게.
                //
                // 런타임은 클라이언트가 무엇을 아는지 보지 않고 발신한다. 여기서 오류나
                // 정보 버블을 만들면, 플러그인이 한 릴리스만 뒤처져도 런타임이 새로 보내기
                // 시작한 종류가 그대로 사용자 화면에 뜬다. CLI 는 같은 구조에서 진행 중인
                // 턴을 오류로 끝내 47초 만에 답을 통째로 잃은 적이 있다.
                //
                // 표시해야 하는 종류는 위에 case 를 추가한다. 기본값을 닫아 두고 예외를
                // 적는 쪽이라, 새 종류가 생겨도 조용히 지나간다.
                //
                // 무시한 것은 kind·action 을 나눠 남긴다 — 문구 하나로 뭉치면 나중에
                // "무시하면 안 되는 것이 무시되고 있다" 를 집계할 수 없다.
                warn(String.format(
                    "처리하지 않는 서버 메시지를 무시한다: kind=%s action=%s",
                    message.getKind(), message.getAction()));
                lastIgnoredType = messageType;
                response = null;
                break;
        }

        // Set replyTo and streamId information for all responses
        if (response != null) {
            if (message.getReplyTo() != null) {
                response.setReplyTo(message.getReplyTo());
            }
            if (message.getStreamId() != null) {
                response.setStreamId(message.getStreamId());
            }
            // DC-1206: envelope chatId 보존 (활성 턴 응답만)
            // 제외 대상: chat_history/*, error, auth/*, workspace/*, system/connected|disconnected, ping
            if (isActiveResponseForChatIdRecovery(messageType)) {
                if (message.getChatId() != null) {
                    response.setChatId(message.getChatId());
                }
            }
        }

        return response;
    }

    /**
     * DC-1206: 활성 턴 응답인지 판정.
     * envelope chatId를 회수할 수 있는 메시지 타입 판별.
     * 제외: chat_history/*, error, auth/*, workspace/*, system/connected|disconnected|ping.
     */
    private static boolean isActiveResponseForChatIdRecovery(String messageType) {
        if (messageType == null) {
            return false;
        }
        // Denylist: 제어/히스토리/인증 메시지
        if (messageType.startsWith("chat_history/")) return false;
        if (messageType.startsWith("auth/")) return false;
        if (messageType.startsWith("workspace/")) return false;
        if (messageType.startsWith("system/")) return false;
        if (messageType.contains("error")) return false;
        // 나머지 chat/* 메시지는 활성 응답
        return messageType.startsWith("chat/");
    }

    private static ChatResponse convertPermissionModeChanged(WebSocketMessage message) {
        String mode = message.getDataString("mode");
        ChatResponse response = new ChatResponse(ChatResponse.Type.PERMISSION_MODE_CHANGED, mode);
        response.setData(message.getData());
        return response;
    }

    /**
     * DC-1929: config_reload/config_status 응답 변환.
     * agent_count/items/message/project_id/skill_count 는 신규 POJO 없이 data Map 그대로 전달한다
     * (chat_history_list 와 동일한 관례 — WebSocketMessage.data 가 이미 범용 Map이라 별도 모델이
     * 필요 없다).
     *
     * <p>action 정규화 — config_status 응답은 action="config_status"를 그대로 echo하지만,
     * config_reload 응답은 범용 "ack"로 온다({@code agent_config_service.py._handle_config_reload}).
     * {@link ChatResponse.Type#CONFIG_RELOAD}/{@link ChatResponse.Type#CONFIG_STATUS} 두 값만
     * 노출하도록 여기서 정규화한다.</p>
     */
    private static ChatResponse convertAgentConfig(WebSocketMessage message) {
        String normalizedType = ChatResponse.Type.CONFIG_STATUS.equals(message.getAction())
            ? ChatResponse.Type.CONFIG_STATUS
            : ChatResponse.Type.CONFIG_RELOAD;
        ChatResponse response = new ChatResponse(normalizedType, message.getDataString("message"));
        response.setData(message.getData());
        return response;
    }

    private static ChatResponse convertWorkspaceState(WebSocketMessage message) {
        
        if(ChatResponse.Type.WORKSPACE_STATE.equals(message.getAction())) {
        	ChatResponse response = new ChatResponse(message.getAction(), message.getDataString("message"));
        	response.setState(message.getDataString("state"));
        	// 값을 싣지 않는 Runtime 과 "쓸 수 없음" 을 가른다 — null 이면 선택지를 바꾸지 않는다.
        	Object bypassAllowed = message.getDataValue("bypassAllowed");
        	if (bypassAllowed instanceof Boolean) {
        		response.setBypassAllowed((Boolean) bypassAllowed);
        	}
            fillReasoningEffort(response, message);
            return response;
        } else if(ChatResponse.Type.WORKSPACE_SYNC.equals(message.getAction())) {
        	ChatResponse response = new ChatResponse(message.getAction(), message.getDataString("message"));
        	response.setState(message.getDataString("state"));
            fillReasoningEffort(response, message);
            return response;
        } else {
            return new ChatResponse(ChatResponse.Type.ERROR, "Unidentified kind of workspace state");
        }
    }

    /**
     * 생각 강도 통지 — workspace_state(sync 응답·이후 push) data 에서 공식 값 목록과
     * 기본값을 싣는다. 필드 부재(legacy Runtime) 는 null 이고, 목록은 문자열만 받아들인다.
     */
    private static void fillReasoningEffort(ChatResponse response, WebSocketMessage message) {
        Object rawEfforts = message.getDataValue("reasoningEfforts");
        if (rawEfforts instanceof List) {
            java.util.ArrayList<String> efforts = new java.util.ArrayList<>();
            for (Object value : (List<?>) rawEfforts) {
                if (value instanceof String && !((String) value).isBlank()) {
                    efforts.add((String) value);
                }
            }
            response.setReasoningEfforts(efforts);
        }
        Object rawDefault = message.getDataValue("defaultReasoningEffort");
        if (rawDefault instanceof String && !((String) rawDefault).isBlank()) {
            response.setDefaultReasoningEffort((String) rawDefault);
        }
    }
    
    private static ChatResponse convertHistoryData(WebSocketMessage message) {

        if(ChatResponse.Type.CHAT_HISTORY_LIST.equals(message.getAction())) {
        	ChatResponse response = new ChatResponse(message.getAction(), message.getDataString("message"));
        	response.setData(message.getData());
            return response;
        } else if(ChatResponse.Type.CHAT_HISTORY_ADD.equals(message.getAction())) {
        	ChatResponse response = new ChatResponse(message.getAction(), message.getDataString("message"));
        	response.setChatId(message.getDataString("chat_id"));
            return response;
        } else if(ChatResponse.Type.CHAT_HISTORY_REMOVE.equals(message.getAction())) {
        	ChatResponse response = new ChatResponse(message.getAction(), message.getDataString("message"));
        	response.setChatId(message.getDataString("chat_id"));
        	response.setState(message.getDataString("state"));
            return response;
        } else if (ChatResponse.Type.CHAT_HISTORY_TITLE.equals(message.getAction())) {
            ChatResponse response = new ChatResponse(message.getAction(), message.getDataString("title"));
            response.setChatId(message.getDataString("chat_id"));
            response.setData(message.getData());
            return response;
        } else if (ChatResponse.Type.CHAT_HISTORY_LOAD_COMPLETE.equals(message.getAction())) {
            ChatResponse response = new ChatResponse(message.getAction(), message.getDataString("message"));
            response.setChatId(message.getDataString("chat_id"));
            response.setState(message.getDataString("state"));
            return response;
        } else {
            return new ChatResponse(ChatResponse.Type.ERROR, "Unidentified kind of history data");
        }
    }

    /**
     * Convert HIL user_question to ChatResponse.
     * data map carries: questionId, question, options (nullable list)
     */
    private static ChatResponse convertUserQuestion(WebSocketMessage message) {
        // Runtime(Python)은 "question" 또는 "text" 필드로 질문 텍스트를 보낼 수 있음
        String questionText = message.getDataString("question");
        if (questionText == null) questionText = message.getDataString("text");
        ChatResponse response = new ChatResponse(ChatResponse.Type.USER_QUESTION, questionText);
        response.setData(message.getData());
        return response;
    }

    /**
     * Convert authentication response message to ChatResponse
     */
    private static ChatResponse convertAuthResponse(WebSocketMessage message) {
        if(ChatResponse.Type.AUTH_STATE.equals(message.getAction()) ||
           ChatResponse.Type.AUTH_REQUEST.equals(message.getAction())) {
            ChatResponse response = new ChatResponse(message.getAction(), message.getDataString("message"));
            response.setState(message.getDataString("state"));
            response.setAuthErrorCode(message.getDataString("authErrorCode"));
            response.setData(message.getData());
            return response;
        } else {
            return new ChatResponse(ChatResponse.Type.ERROR, "Unidentified kind of auth response");
        }
    }


    private static ChatResponse convertStreamChunk(WebSocketMessage message) {
        String messageType = message.getDataString("messageType");

        // Structured status is consumed before text fallback, including malformed versions.
        if ("system".equals(messageType) && message.getData() != null
                && message.getData().get("retryStatus") != null) {
            ChatResponse status = new ChatResponse(ChatResponse.Type.RETRY_STATUS, "");
            status.setData(message.getData());
            applyStreamChunkLaneFields(message, status);
            return status;
        }

        if ("text".equals(messageType)) {
            String textMessage = message.getDataString("message");

            ChatResponse textResponse = new ChatResponse(ChatResponse.Type.CHAT_MESSAGE, textMessage);
            applyStreamChunkLaneFields(message, textResponse);
            applySemanticFields(message, textResponse);   // DC-822: semanticType/segmentId
            return textResponse;

        } else if ("thinking".equals(messageType)) {
            // 추론(reasoning) 델타. 답변 텍스트와 같은 stream_chunk 액션에 실려 오고
            // messageType 으로만 갈린다 — 전용 액션도, start/end 프레임도 없다.
            // message 는 누적본이 아니라 델타 슬라이스이고 segmentId 는 오지 않는다
            // (답변 텍스트 segment 와 네임스페이스 분리).
            ChatResponse thinkingResponse =
                new ChatResponse(ChatResponse.Type.THINKING_CHUNK, message.getDataString("message"));
            applyStreamChunkLaneFields(message, thinkingResponse);
            return thinkingResponse;

        } else if ("user_message_injected".equals(messageType)) {
            // 턴 도중 입력이 모델 호출에 반영됨. data.requestId = 입력을 보낸 요청 id(대기열 항목 식별자).
            ChatResponse response = new ChatResponse(ChatResponse.Type.USER_MESSAGE_INJECTED,
                    message.getDataString("message"));
            response.setData(message.getData());
            return response;

        } else if ("tool_call".equals(messageType)) {
            ChatResponse response = new ChatResponse(ChatResponse.Type.TOOL_CALL, message.getDataString("message"));
            response.setToolName(message.getDataString("toolName"));
            response.setStatus("start");
            response.setQuery(objectToString(message.getDataValue("toolArgs")));
            response.setToolCallId(message.getDataString("toolCallId"));
            applyStreamChunkLaneFields(message, response);
            return response;

        } else if ("tool_result".equals(messageType)) {
            ChatResponse response = new ChatResponse(ChatResponse.Type.TOOL_CALL, message.getDataString("message"));
            response.setToolName(message.getDataString("toolName"));
            response.setStatus("end");
            response.setResult(message.getDataValue("result"));
            response.setToolCallId(message.getDataString("toolCallId"));
            response.setSuccess(message.getDataValue("success"));
            response.setError(message.getDataValue("error"));
            applyStreamChunkLaneFields(message, response);
            return response;

        } else if ("agent_task_start".equals(messageType)) {
            ChatResponse response = new ChatResponse(ChatResponse.Type.AGENT_TASK_START, message.getDataString("message"));
            response.setTaskId(message.getDataString("taskId"));
            response.setAgentName(message.getDataString("agentName"));
            response.setTaskDescription(message.getDataString("taskDescription"));
            response.setTaskParams(message.getDataValue("taskParams"));
            applyStreamChunkLaneFields(message, response);
            return response;

        } else if ("agent_task_end".equals(messageType)) {
            ChatResponse response = new ChatResponse(ChatResponse.Type.AGENT_TASK_END, message.getDataString("message"));
            response.setTaskId(message.getDataString("taskId"));
            response.setAgentName(message.getDataString("agentName"));
            response.setTaskResult(message.getDataValue("result"));

            // Safe type conversion for success
            Object successObj = message.getDataValue("success");
            if (successObj instanceof Boolean) {
                response.setTaskSuccess((Boolean) successObj);
            } else if (successObj != null) {
                response.setTaskSuccess(Boolean.valueOf(successObj.toString()));
            }

            response.setTaskError(message.getDataString("error"));

            // Safe type conversion for duration
            Object durationObj = message.getDataValue("duration");
            if (durationObj instanceof Double) {
                response.setDuration((Double) durationObj);
            } else if (durationObj instanceof Number) {
                response.setDuration(((Number) durationObj).doubleValue());
            }

            applyStreamChunkLaneFields(message, response);
            return response;

        } else if ("user_question".equals(messageType)) {
            // HIL — Runtime이 stream_chunk + messageType=user_question 으로 전송
            String questionText = message.getDataString("question");
            if (questionText == null) questionText = message.getDataString("message");
            ChatResponse response = new ChatResponse(ChatResponse.Type.USER_QUESTION, questionText);
            response.setData(message.getData());
            response.setChatId(message.getChatId());  // interrupt resume 시 필요
            return response;

        } else if ("tool_approval_request".equals(messageType)) {
            // Tool approval — Runtime이 stream_chunk + messageType=tool_approval_request 으로 전송
            ChatResponse response = new ChatResponse(ChatResponse.Type.TOOL_APPROVAL_REQUEST,
                    message.getDataString("message"));
            response.setData(message.getData());
            response.setChatId(message.getChatId());
            return response;

        } else if ("plan_approval".equals(messageType)) {
            // DC-776 HIL — propose_plan 계획 카드 승인 요청 (stream_chunk + messageType=plan_approval)
            String summary = message.getDataString("summary");
            if (summary == null) summary = message.getDataString("message");
            ChatResponse response = new ChatResponse(ChatResponse.Type.PLAN_APPROVAL, summary);
            response.setData(message.getData());
            response.setChatId(message.getChatId());
            return response;

        } else if ("type_revision".equals(messageType)) {
            // DC-822: 기존 text 버블(segment)의 semanticType 사후 정정 통보.
            // message는 빈 문자열(""). segmentId/semanticType로 대상 버블 type만 교체.
            ChatResponse response = new ChatResponse(ChatResponse.Type.TYPE_REVISION, message.getDataString("message"));
            applyStreamChunkLaneFields(message, response);
            applySemanticFields(message, response);
            return response;

        } else if ("text_retract".equals(messageType)) {
            // DC-3038: 앞서 보낸 text 버블(segment) 철회 통보. 런타임이 같은 턴 안에서 모델을 다시 불러
            // (스트리밍 도중 실패 재시도·도구 호출 형식 오류 재요청) 그 segment 를 대체했다.
            // message는 빈 문자열(""). segmentId 로 대상 버블을 지목한다 (type_revision 과 같은 타겟 규칙).
            ChatResponse response = new ChatResponse(ChatResponse.Type.TEXT_RETRACT, message.getDataString("message"));
            applyStreamChunkLaneFields(message, response);
            applySemanticFields(message, response);
            return response;

        } else if ("turn_start".equals(messageType)) {
            // DC-823: 턴 시작 경계 — reset_turn 직후, 콘텐츠보다 먼저 도착.
            ChatResponse response = new ChatResponse(ChatResponse.Type.TURN_START, "");
            response.setTurnId(message.getDataString("turnId"));
            response.setStartedAt(toLong(message.getDataValue("startedAt")));
            return response;

        } else if ("turn_end".equals(messageType)) {
            // DC-823: 턴 종료 경계 — 마지막 콘텐츠 뒤. terminal=false 는 HIL 멈춤(컨테이너 유지).
            ChatResponse response = new ChatResponse(ChatResponse.Type.TURN_END, "");
            response.setTurnId(message.getDataString("turnId"));
            response.setDurationMs(toLong(message.getDataValue("durationMs")));
            Object stepCountObj = message.getDataValue("stepCount");
            if (stepCountObj instanceof Number) {
                response.setStepCount(((Number) stepCountObj).intValue());
            }
            Object terminalObj = message.getDataValue("terminal");
            if (terminalObj instanceof Boolean) {
                response.setTerminal((Boolean) terminalObj);
            } else if (terminalObj != null) {
                response.setTerminal(Boolean.valueOf(terminalObj.toString()));
            }
            return response;

        } else {
            String fallbackMessage = message.getDataString("message");
            // 본문 없는 알 수 없는 청크(context_status·tool_call_progress 같은 상태 전용 청크)는 버린다 —
            // 텍스트 메시지로 넘기면 채팅 뷰의 텍스트 경로가 빈 렌더 한 번과 스로틀 기준 시각을 소비해,
            // 스로틀 간격 안에 오는 답변 청크가 렌더되지 않는다. 본문이 있는 알 수 없는 청크는 텍스트 메시지로 보여 준다.
            if (fallbackMessage == null || fallbackMessage.isEmpty()) {
                return null;
            }
            ChatResponse fallback = new ChatResponse(ChatResponse.Type.CHAT_MESSAGE, fallbackMessage);
            applyStreamChunkLaneFields(message, fallback);
            return fallback;
        }
    }

    /** 턴 도중 입력 큐잉 ack — replyTo = 입력을 보낸 요청 id, data = {queued, activeReqId, reason}. */
    private static ChatResponse convertMidTurnQueueAck(WebSocketMessage message) {
        ChatResponse response = new ChatResponse(ChatResponse.Type.MIDTURN_QUEUE_ACK, message.getDataString("message"));
        response.setData(message.getData());
        return response;
    }

    /** DC-823: epoch ms 등 정수 페이로드를 null-safe 하게 Long 으로 변환. 파싱 불가/없음이면 null. */
    private static Long toLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value != null) {
            try {
                return Long.valueOf(value.toString().trim());
            } catch (NumberFormatException ignored) {
                // 파싱 불가한 값은 무시 (구버전/비정상 페이로드 하위호환)
            }
        }
        return null;
    }

    /** DC-836: stream_chunk payload taskId·streamRole → ChatResponse (IDE lane demux). */
    private static void applyStreamChunkLaneFields(WebSocketMessage message, ChatResponse response) {
        String taskId = message.getDataString("taskId");
        if (taskId != null && !taskId.isEmpty()) {
            response.setTaskId(taskId);
        }
        String streamRole = message.getDataString("streamRole");
        if (streamRole != null && !streamRole.isEmpty()) {
            response.setStreamRole(streamRole);
        }
    }

    /** DC-822: stream_chunk payload semanticType·segmentId → ChatResponse. 없으면(구버전) 미설정 → 기본 렌더. */
    private static void applySemanticFields(WebSocketMessage message, ChatResponse response) {
        String semanticType = message.getDataString("semanticType");
        if (semanticType != null && !semanticType.isEmpty()) {
            response.setSemanticType(semanticType);
        }
        Object segmentIdObj = message.getDataValue("segmentId");
        if (segmentIdObj instanceof Number) {
            response.setSegmentId(((Number) segmentIdObj).intValue());
        } else if (segmentIdObj != null) {
            try {
                response.setSegmentId(Integer.valueOf(segmentIdObj.toString().trim()));
            } catch (NumberFormatException ignored) {
                // 파싱 불가한 segmentId는 무시 (구버전/비정상 페이로드 하위호환)
            }
        }
    }

    /**
     * tool/tool_result — IDE가 보낸 TOOL_INVOKE(Run & Send to AI)에 대한 Runtime의 응답.
     * ToolResultData 필드: tool_name, result, denied, deny_reason, deny_safety_check
     * toolCallId는 원 TOOL_INVOKE의 reqId가 replyTo로 echoed back됨.
     */
    private static ChatResponse convertToolResult(WebSocketMessage message) {
        ChatResponse response = new ChatResponse(ChatResponse.Type.TOOL_CALL, "");
        response.setToolName(message.getDataString("tool_name"));
        response.setStatus("end");
        response.setResult(message.getDataValue("result"));
        response.setToolCallId(message.getReplyTo());
        Object denied = message.getDataValue("denied");
        boolean isDenied = denied instanceof Boolean && (Boolean) denied;
        response.setSuccess(!isDenied);
        if (isDenied) {
            // 사람에게 보이는 문구에만 차단 유형 라벨을 붙인다 — Runtime 원문은 LLM 이
            // 읽는 지시문과 같은 문자열이라 손대지 않는다.
            String denyReason = message.getDataString("deny_reason");
            response.setError(com.skax.davis.commands.CommandDenyText.format(
                    denyReason, message.getDataString("deny_safety_check"), denyReason));
        }
        return response;
    }

    private static ChatResponse convertError(WebSocketMessage message) {
        ChatResponse response = new ChatResponse(ChatResponse.Type.ERROR, message.getDataString("message"));

        // Extract error code (e.g., UNAUTHORIZED, BAD_REQUEST)
        String errorCode = message.getDataString("code");
        if (errorCode != null && !errorCode.isEmpty()) {
            response.setErrorCode(errorCode);
        }

        // 같은 code 아래 상황별로 갈리는 분기 값(bypass 전환 거부 등). 문구로 분기하지 않는다.
        String rejectReason = message.getDataString("reason");
        if (rejectReason != null && !rejectReason.isEmpty()) {
            response.setBypassRejectReason(rejectReason);
        }

        // 구조화 필드(INTERRUPT_NOT_PENDING 의 interruptId 등)를 판정에 쓰도록 data 를 그대로 넘긴다.
        response.setData(message.getData());

        // Convert details to additionalErrorMessage
        Object details = message.getDataValue("details");
        if (details != null) {
            response.setAdditionalErrorMessage(objectToString(details));
        }

        return response;
    }

    /**
     * DC-1019: stream_end 메시지에서 tokenUsage를 추출해 ChatResponse에 설정한다.
     * data.tokenUsage가 있으면 TokenUsage 객체로 역직렬화해 설정한다.
     * 없으면 무시 (하위호환성 — 기존 stream_end는 tokenUsage 없음).
     */
    private static void extractTokenUsage(ChatResponse response, WebSocketMessage message) {
        try {
            Object tokenUsageRaw = message.getDataValue("tokenUsage");
            if (tokenUsageRaw == null) {
                return;
            }

            // Convert raw object to TokenUsage via ObjectMapper
            TokenUsage tokenUsage = objectMapper.convertValue(tokenUsageRaw, TokenUsage.class);
            if (tokenUsage != null) {
                response.setTokenUsage(tokenUsage);
            }
        } catch (Exception e) {
            // tokenUsage는 선택 항목이라 stream_end 처리를 막지 않는다. 다만 조용히 버리면
            // 컨텍스트 사용량 표시가 이유 없이 사라지므로 경고는 남긴다.
            warn("tokenUsage 파싱 실패 — 컨텍스트 사용량 표시를 건너뛴다: "
                + e.getClass().getSimpleName() + " - " + e.getMessage());
        }
    }

    /**
     * stream_end 의 turnUsage 를 ChatResponse 에 설정한다. tokenUsage 와 독립이다 —
     * tokenUsage 가 없는 stream_end 에도 실릴 수 있다. 없으면 무시(무제한·구버전 런타임).
     */
    private static void extractTurnUsage(ChatResponse response, WebSocketMessage message) {
        try {
            Object raw = message.getDataValue("turnUsage");
            if (raw == null) {
                return;
            }
            TurnUsage turnUsage = objectMapper.convertValue(raw, TurnUsage.class);
            if (turnUsage != null) {
                response.setTurnUsage(turnUsage);
            }
        } catch (Exception e) {
            warn("turnUsage 파싱 실패 — 턴 한도 안내를 건너뛴다: "
                + e.getClass().getSimpleName() + " - " + e.getMessage());
        }
    }

    /**
     * 실패 경로 전용 지연 로거.
     *
     * <p>static 로거 필드로 두지 않는 것이 핵심이다 — DavisLogger 생성자는 Eclipse
     * Platform 로그와 preference에 접근하므로, static 필드면 Tycho-surefire에서 이 클래스의
     * init 자체가 깨져 MessageFactory를 쓰는 모든 테스트가 ERROR가 된다. 로깅이 실패해도
     * 원래 처리 흐름을 막지 않도록 한 번 더 감싼다.
     */
    private static void warn(String message) {
        try {
            com.skax.davis.ui.logger.LoggerFactory.getLogger(MessageFactory.class).warn(message);
        } catch (Throwable ignored) {
            // 로깅 불가 환경(헤드리스 테스트 등) — 진단 로그 하나 때문에 흐름을 끊지 않는다
        }
    }

    /**
     * DC-949: chat_request.data.images 를 null-safe 하게 List&lt;Map&lt;String,Object&gt;&gt; 로 변환한다.
     * Runtime 재생 페이로드는 [{data: base64, mediaType: ...}] 형태. 형식이 어긋나면 null 반환.
     */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> extractImages(Object raw) {
        if (!(raw instanceof List)) {
            return null;
        }
        List<Map<String, Object>> result = new java.util.ArrayList<>();
        for (Object item : (List<Object>) raw) {
            if (item instanceof Map) {
                result.add((Map<String, Object>) item);
            }
        }
        return result.isEmpty() ? null : result;
    }

    private static String objectToString(Object obj) {
        if (obj == null) {
            return "";
        }
        if (obj instanceof String) {
            return (String) obj;
        }
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return obj.toString();
        }
    }

    /**
     * Create chat request message with editor info
     */
    public static WebSocketMessage createChatRequestWithEditorInfo(String query, String chatId, EditorInfoExtractor.EditorInfo editorInfo) {
        return WebSocketMessage.createChatRequestWithEditorInfo(query, chatId, editorInfo);
    }

    /**
     * Create chat request message with editor info and images
     */
    public static WebSocketMessage createChatRequestWithEditorInfo(String query, String chatId, EditorInfoExtractor.EditorInfo editorInfo, List<ImageAttachmentItem> images) {
        return WebSocketMessage.createChatRequestWithEditorInfo(query, chatId, editorInfo, images);
    }

    /**
     * Create workspace sync message
     */
    public static WebSocketMessage createWorkspaceSync(Map<String, Object> workspaceData) {
        return WebSocketMessage.createWorkspaceSync(workspaceData);
    }

    /**
     * Create stream cancel message
     */
    public static WebSocketMessage createStreamCancel(String streamId) {
        return WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.STREAM_CANCEL)
            .reqId(PluginUniqueId.createReqId())
            .streamId(streamId)
            .build();
    }
    
    /**
     * Create UI action message
     */
    public static WebSocketMessage createUIAction(String action, Map<String, Object> data) {
        return WebSocketMessage.builder()
            .kind(MessageKind.UI)
            .action(action)
            .data(data)
            .build();
    }
    
    /**
     * Create history list request message
     */
    public static WebSocketMessage createChatHistoryList() {
        return WebSocketMessage.builder()
                .kind(MessageKind.CHAT_HISTORY)
                .action(ChatAction.CHAT_HISTORY_LIST)
                .reqId(PluginUniqueId.createReqId())
                .build();
    }

    /**
     * Create history add request message
     */
    public static WebSocketMessage createChatHistoryAdd() {
        return WebSocketMessage.builder()
                .kind(MessageKind.CHAT_HISTORY)
                .action(ChatAction.CHAT_HISTORY_ADD)
                .reqId(PluginUniqueId.createReqId())
                .build();
    }
    
    
    /**
     * Create history remove request message
     */
    public static WebSocketMessage createChatHistoryRemove(String chatSessionId) {
    	Map<String, Object> data = new HashMap<>() {{
    		put("chat_id", chatSessionId);
    	}};
        return WebSocketMessage.builder()
                .kind(MessageKind.CHAT_HISTORY)
                .action(ChatAction.CHAT_HISTORY_REMOVE)
                .reqId(PluginUniqueId.createReqId())
                .data(data)
                .build();
    }

    /**
     * DC-1043 — 사용자 지정 세션 제목 변경(chat_history_rename) 메시지 생성.
     */
    public static WebSocketMessage createChatHistoryRename(String chatSessionId, String title) {
    	Map<String, Object> data = new HashMap<>() {{
    		put("chat_id", chatSessionId);
    		put("title", title);
    	}};
        return WebSocketMessage.builder()
                .kind(MessageKind.CHAT_HISTORY)
                .action(ChatAction.CHAT_HISTORY_RENAME)
                .reqId(PluginUniqueId.createReqId())
                .data(data)
                .build();
    }

    /**
     * 대화 Markdown export 요청 — Runtime 이 {chat_id, path} 로 회신한다 (본문 미포함).
     */
    public static WebSocketMessage createChatHistoryExport(String chatSessionId) {
    	Map<String, Object> data = new HashMap<>() {{
    		put("chat_id", chatSessionId);
    	}};
        return WebSocketMessage.builder()
                .kind(MessageKind.CHAT_HISTORY)
                .action(ChatAction.CHAT_HISTORY_EXPORT)
                .reqId(PluginUniqueId.createReqId())
                .data(data)
                .build();
    }

    /**
     * Create history load request message
     */
    public static WebSocketMessage createChatHistoryLoad(String chatSessionId) {
    	Map<String, Object> data = new HashMap<>() {{
    		put("chat_id", chatSessionId);
    	}};
        return WebSocketMessage.builder()
                .kind(MessageKind.CHAT_HISTORY)
                .action(ChatAction.CHAT_HISTORY_LOAD)
                .reqId(PluginUniqueId.createReqId())
                .data(data)
                .build();
    }

    /**
     * Create auth state check request message
     */
    public static WebSocketMessage createAuthState() {
        return WebSocketMessage.builder()
                .kind(MessageKind.AUTH)
                .action(ChatAction.AUTH_STATE)
                .reqId(PluginUniqueId.createReqId())
                .build();
    }

    /**
     * Create auth request message with API key
     *
     * @param licenseKey License key for authentication
     * @return WebSocketMessage for auth request
     */
    public static WebSocketMessage createAuthRequest(String licenseKey) {
        return WebSocketMessage.builder()
                .kind(MessageKind.AUTH)
                .action(ChatAction.AUTH_REQUEST)
                .reqId(PluginUniqueId.createReqId())
                .data(authRequestData(licenseKey))
                .build();
    }

    /**
     * 연결 시 Runtime 에 선언하는 선택 기능. Runtime 은 선언한 세션에만 해당 메시지를 보낸다 —
     * interrupt_expired: 응답 없이 끝난 확인 요청 id 알림(chat/interrupt_expired). 이 메시지를 모르는
     * 배포본은 오류 카드로 바꿔 보여 주므로, 처리할 수 있는 클라이언트만 선언한다.
     * text_retract: 철회된 텍스트 segment 를 지운다(ChatContentView.retractCurrentSegment). 선언해야 런타임이
     * 철회 뒤 합친 답을 다시 보낸다(검증 촉구 응답 병합) — 모르는 클라이언트는 답이 두 번 보인다.
     */
    static final List<String> CLIENT_CAPABILITIES = List.of("interrupt_expired", "text_retract");

    /** auth_request 의 data — reqId 발급(PluginUniqueId)과 분리해 단위 시험할 수 있게 둔다. */
    static Map<String, Object> authRequestData(String licenseKey) {
        Map<String, Object> credentials = new HashMap<>();
        credentials.put("licenseKey", licenseKey);

        Map<String, Object> data = new HashMap<>();
        data.put("type", "license_key");
        data.put("credentials", credentials);
        data.put("ide_type", "eclipse");
        data.put("plugin_version", getPluginVersion());
        data.put("client_capabilities", CLIENT_CAPABILITIES);
        return data;
    }

    /**
     * 현재 플러그인 번들 버전을 반환한다. OSGi 런타임이 없는 순수 유닛 테스트
     * 환경에서는 null 을 반환한다 (auth 흐름에 영향 없음 — Runtime 옵션 필드).
     *
     * @return 번들 버전 문자열 또는 null
     */
    private static String getPluginVersion() {
        // Throwable 로 방어: 비-OSGi 순수 유닛 테스트 환경에서 FrameworkUtil/Platform 초기화가
        // ExceptionInInitializerError(Error) 를 던질 수 있다. 버전 취득 실패는 null 로 흡수한다.
        try {
            var bundle = FrameworkUtil.getBundle(MessageFactory.class);
            return bundle != null ? bundle.getVersion().toString() : null;
        } catch (Throwable e) {
            return null;
        }
    }


    /**
     * ADR-0002 — turn/ack 메시지 빌드.
     * 사용자가 마지막 turn에서 "accept" 클릭 시 호출. 해당 turn을 USER_ACKED 등가
     * 상태로 명시 확정한다. (Runtime은 legacy enum에선 ACCEPTED + finalize_and_clear로 매핑.)
     */
    public static WebSocketMessage createTurnAck(String workspaceId, String chatId, String turnId) {
        WebSocketMessage.Builder builder = WebSocketMessage.builder()
            .kind(MessageKind.DIFF)
            .action(DiffAction.TURN_ACK)
            .reqId(PluginUniqueId.createReqId())
            .addData("workspaceId", workspaceId)
            .addData("turnId", turnId);
        if (chatId != null) {
            builder.chatId(chatId).addData("chatId", chatId);
        }
        return builder.build();
    }

    /**
     * ADR-0002 — turn/reject 메시지 빌드 (Soft Reject).
     * 사용자가 마지막 turn에서 "reject" 클릭 시 호출. 디스크만 pre-edit 상태로 원복하고
     * 대화/LangGraph state는 유지한다. Runtime은 해당 turn의 code_diff ToolMessage
     * content를 거부 통지로 in-place 교체하여 LLM이 다음 응답에서 stale baseline으로
     * 진행하지 않도록 한다. chat/rewind 와 달리 대화 메시지가 사라지지 않으므로
     * 사용자가 후속 메시지로 피드백을 줄 수 있다.
     *
     * <p>DC-976 파일 단위 undo: filePaths 미지정/빈배열 → turn 전체 soft reject (turnFinalized=true).
     * turn의 일부만 지정 → 그 파일만 복원, turn 유지 (turnFinalized=false).</p>
     *
     * @param filePaths 되돌릴 파일 절대경로 목록 (optional, null/empty = 전체 turn)
     */
    public static WebSocketMessage createTurnReject(String workspaceId, String chatId, String turnId, List<String> filePaths) {
        WebSocketMessage.Builder builder = WebSocketMessage.builder()
            .kind(MessageKind.DIFF)
            .action(DiffAction.TURN_REJECT)
            .reqId(PluginUniqueId.createReqId())
            .addData("workspaceId", workspaceId)
            .addData("turnId", turnId);
        if (chatId != null) {
            builder.chatId(chatId).addData("chatId", chatId);
        }
        // DC-976: filePaths 직렬화 (optional)
        if (filePaths != null && !filePaths.isEmpty()) {
            builder.addData("filePaths", filePaths);
        }
        return builder.build();
    }

    /**
     * 하위호환: filePaths 없이 호출 (전체 turn 거부).
     */
    public static WebSocketMessage createTurnReject(String workspaceId, String chatId, String turnId) {
        return createTurnReject(workspaceId, chatId, turnId, null);
    }

    /**
     * 구조화 리뷰 페이로드 — turn_fetch_content 메시지 빌드.
     *
     * <p>turn_changes의 baseline/modified가 대용량 ref 마커({@code {ref: sha256}})로 온 경우
     * 전문을 조회한다. 응답 data는 {@code {ok, ref, content|error}}. 식별자는 모두 data에
     * 담는다 (wire 계약: envelope chatId는 null).</p>
     */
    public static WebSocketMessage createTurnFetchContent(String workspaceId, String chatId, String turnId, String ref) {
        WebSocketMessage.Builder builder = WebSocketMessage.builder()
            .kind(MessageKind.DIFF)
            .action(DiffAction.TURN_FETCH_CONTENT)
            .reqId(PluginUniqueId.createReqId())
            .addData("workspaceId", workspaceId)
            .addData("turnId", turnId)
            .addData("ref", ref);
        if (chatId != null) {
            builder.addData("chatId", chatId);
        }
        return builder.build();
    }

    /**
     * DC-810 — chat/apply_proposed_diff 메시지 빌드 (외부 IDE 머지 판정 적용).
     *
     * <p>reviewMode='external' 외부 view 가 제안된 diff 를 적용할 때 Runtime(DC-809)으로
     * 보낸다. Runtime 은 {@code requestId}(원 chat request 의 reqId)로 turn 을 역참조하고
     * {@code diffId}→path 매핑 + {@code expectedAfterHash} 검증 후 적용한다. workspace/chat/turn
     * 식별자는 envelope 에 담지 않는다 — Runtime 이 requestId 로 역참조한다.</p>
     *
     * @param requestId 원 chat request 의 reqId (= Runtime external_request_id)
     * @param diffId 적용 대상 diff 식별자 (apply 필수)
     * @param expectedAfterHash 적용 후 기대 내용 해시 (null 이면 검증 생략)
     */
    public static WebSocketMessage createApplyProposedDiff(String requestId, String diffId, String expectedAfterHash) {
        WebSocketMessage.Builder builder = WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.APPLY_PROPOSED_DIFF)
            .reqId(PluginUniqueId.createReqId())
            .addData("requestId", requestId)
            .addData("diffId", diffId);
        if (expectedAfterHash != null) {
            builder.addData("expectedAfterHash", expectedAfterHash);
        }
        return builder.build();
    }

    /**
     * DC-810 — chat/reject_proposed_diff 메시지 빌드 (외부 IDE 머지 판정 거절).
     *
     * <p>reviewMode='external' 외부 view 가 제안된 diff 를 거절할 때 Runtime(DC-809)으로
     * 보낸다. {@code diffId} 미지정 시 turn 일괄 거절. {@code reason} 은 Runtime 의 session
     * history reject 이벤트에 기록된다.</p>
     *
     * @param requestId 원 chat request 의 reqId (= Runtime external_request_id)
     * @param diffId 거절 대상 diff 식별자 (null 이면 turn 일괄 거절)
     * @param reason 거절 사유 (null 허용)
     */
    public static WebSocketMessage createRejectProposedDiff(String requestId, String diffId, String reason) {
        WebSocketMessage.Builder builder = WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.REJECT_PROPOSED_DIFF)
            .reqId(PluginUniqueId.createReqId())
            .addData("requestId", requestId);
        if (diffId != null) {
            builder.addData("diffId", diffId);
        }
        if (reason != null) {
            builder.addData("reason", reason);
        }
        return builder.build();
    }

    /**
     * ADR-0002 — chat/list_checkpoints 메시지 빌드.
     * chat의 lifecycle:post commit 목록을 신규→과거 순서로 limit개까지 조회.
     */
    public static WebSocketMessage createChatListCheckpoints(String workspaceId, String chatId, int limit) {
        WebSocketMessage.Builder builder = WebSocketMessage.builder()
            .kind(MessageKind.DIFF)
            .action(DiffAction.CHAT_LIST_CHECKPOINTS)
            .reqId(PluginUniqueId.createReqId())
            .addData("workspaceId", workspaceId)
            .addData("limit", limit);
        if (chatId != null) {
            builder.chatId(chatId).addData("chatId", chatId);
        }
        return builder.build();
    }

    /**
     * ADR-0002 — chat/rewind 메시지 빌드.
     * target_turn_id 직전 상태로 disk + conversation history를 복원한다.
     * Runtime은 응답 후 chat/rewound notification을 같은 workspace 모든 세션에 broadcast.
     */
    public static WebSocketMessage createChatRewind(String workspaceId, String chatId, String targetTurnId) {
        WebSocketMessage.Builder builder = WebSocketMessage.builder()
            .kind(MessageKind.DIFF)
            .action(DiffAction.CHAT_REWIND)
            .reqId(PluginUniqueId.createReqId())
            .addData("workspaceId", workspaceId)
            .addData("targetTurnId", targetTurnId);
        if (chatId != null) {
            builder.chatId(chatId).addData("chatId", chatId);
        }
        return builder.build();
    }

    // Exception classes
    public static class MessageParseException extends RuntimeException {
		public MessageParseException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static class MessageSerializeException extends RuntimeException {
        public MessageSerializeException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
