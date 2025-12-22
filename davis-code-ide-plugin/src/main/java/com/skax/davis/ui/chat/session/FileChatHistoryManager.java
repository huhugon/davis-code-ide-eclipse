package com.skax.davis.ui.chat.session;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;

/**
 * 파일 기반 채팅 히스토리 관리 - WebSocketMessage 원본 기반 저장/복원
 *
 * 특징:
 * - WebSocketMessage 원본 JSON을 저장 (ChatResponse 변환 전)
 * - TEXT 메시지 CHUNK는 자동 병합하여 저장 (파일 크기 최적화)
 * - 복원 시 원본 메시지를 ChatResponse로 변환하여 전달
 *
 * 파일 포맷:
 * [[[SEQ:1|TYPE:chat/stream_start|reply_to:xxx|stream_id:yyy]]]
 * {원본 WebSocketMessage JSON}
 */
public class FileChatHistoryManager implements IChatHistoryManager {

    private static final Logger logger = LoggerFactory.getLogger(FileChatHistoryManager.class);
    private static final String HISTORY_DIR = "history";
    private static final String FORMAT_VERSION = "2.0";
    private static final String META_FORMAT = "[[[TS:%d|SEQ:%d|TYPE:%s%s]]]";
    private static final ObjectMapper objectMapper;
    
    
    static {
        objectMapper = new ObjectMapper();
        // 알 수 없는 속성 무시 (하위 호환성)
        objectMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    private String chatSessionId;
    private Path historyFilePath;
    private BufferedWriter writer;

    // 순서 보장용 (timestamp만으로는 같은 ms 내 순서 보장 안 됨)
    private int sequence = 0;

    // TEXT CHUNK 병합용
    private StringBuilder textChunkBuffer = new StringBuilder();
    private boolean isAccumulatingTextChunks = false;
    private String currentReplyTo;
    private String currentStreamId;

    public FileChatHistoryManager(String chatSessionId) {
        this.chatSessionId = chatSessionId;
        this.historyFilePath = getHistoryFilePath(chatSessionId);
        if(ChatHistoryManagerFactory.DO_HISTORY_RECORD) initializeWriter();
    }

    private Path getHistoryFilePath(String sessionId) {
        try {
        	
        	String userHome = System.getProperty("user.home");
            String davisDir = userHome + File.separator + ".davis-code";

            Path historyDir = Path.of(davisDir, HISTORY_DIR);
            Files.createDirectories(historyDir);
            return historyDir.resolve(sessionId + ".history");
        } catch (IOException e) {
            logger.error("Failed to create history directory", e);
            throw new RuntimeException("Failed to create history directory", e);
        }
    }

    private void initializeWriter() {
    	
        try {
            boolean isNewFile = !Files.exists(historyFilePath);

            this.writer = Files.newBufferedWriter(
                historyFilePath,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
            );

            if (isNewFile) {
                writeHeader();
            }
            // APPEND 모드로 순서는 자동 보장됨 - loadExistingData() 불필요

        } catch (IOException e) {
            logger.error("Failed to initialize history writer", e);
        }
    }

    private void writeHeader() throws IOException {
        writer.write(String.format("[[[FORMAT_VERSION:%s]]]", FORMAT_VERSION));
        writer.newLine();
        writer.write(String.format("[[[SESSION_ID:%s]]]", chatSessionId));
        writer.newLine();
        writer.write(String.format("[[[CREATED_AT:%s]]]",
            LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)));
        writer.newLine();
        writer.flush();
        logger.debug("History file header written: session={}", chatSessionId);
    }

    /**
     * WebSocketMessage 저장 (원본 기반)
     * TEXT CHUNK는 자동 병합
     *
     * 필터링 규칙:
     * - system/connected, workspace/ack, workspace/workspace_state 등은 저장 안 함
     * - error 메시지는 모두 저장
     * - 중복 stream_id는 저장 안 함
     */
    public synchronized void record(WebSocketMessage message) {
        try {
        	
        	if(!ChatHistoryManagerFactory.DO_HISTORY_RECORD) return;
        	
            String messageType = message.getMessageType();

            // 화면 표시와 무관한 시스템/워크스페이스 메시지 필터링 (단, error는 제외)
            if (shouldSkipMessage(messageType)) {
                logger.debug("Skipping non-display message: {}", messageType);
                return;
            }

            switch (messageType) {
                case "chat/stream_start":
                    handleStreamStart(message);
                    break;

                case "chat/stream_chunk":
                    handleStreamChunk(message);
                    break;

                case "chat/stream_end":
                    handleStreamEnd(message);
                    break;

                case "chat/error":
                case "workspace/error":
                case "system/error":
                    writeMessage(message);
                    break;

                default:
                    // 기타 메시지는 그냥 저장
                    if (message.getKind() != null) {
                        writeMessage(message);
                    }
                    break;
            }

        } catch (Exception e) {
            logger.error("Failed to record message: type={}", message.getMessageType(), e);
        }
    }

    /**
     * 저장하지 않아도 되는 메시지 판별
     */
    private boolean shouldSkipMessage(String messageType) {
        if (messageType == null) {
            return true;
        }

        // error 메시지는 항상 저장
        if (messageType.endsWith("/error")) {
            return false;
        }

        // system/workspace 초기화 메시지는 저장 안 함
        return messageType.equals("system/connected") ||
               messageType.equals("workspace/ack") ||
               messageType.equals("workspace/workspace_state");
    }

    /**
     * 복원 시 skip할 메시지 판별 (방어 코드)
     */
    private static boolean shouldSkipMessageForReplay(String messageType) {
        if (messageType == null) {
            return true;
        }

        // error 메시지는 항상 복원
        if (messageType.endsWith("/error")) {
            return false;
        }

        // system/workspace 초기화 메시지는 복원 안 함 (혹시 파일에 있을 경우 대비)
        return messageType.equals("system/connected") ||
               messageType.equals("workspace/ack") ||
               messageType.equals("workspace/workspace_state");
    }

    private void handleStreamStart(WebSocketMessage message) throws IOException {
        // 이전 스트림의 누적 TEXT CHUNK가 있으면 먼저 저장
        flushTextChunkBuffer();

        currentReplyTo = message.getReplyTo();
        currentStreamId = message.getStreamId();
        textChunkBuffer.setLength(0);
        isAccumulatingTextChunks = true;

        writeMessage(message);
    }

    private void handleStreamChunk(WebSocketMessage message) throws IOException {
        String chunkType = message.getDataString("messageType");

        if ("text".equals(chunkType)) {
            // TEXT CHUNK는 버퍼에 누적
            String text = message.getDataString("message");
            if (text != null) {
                textChunkBuffer.append(text);
            }
        } else {
            // TEXT가 아닌 CHUNK (tool_call, agent_task 등)는 누적 종료 후 저장
            flushTextChunkBuffer();
            writeMessage(message);
            isAccumulatingTextChunks = true; // 다시 누적 시작
        }
    }

    private void handleStreamEnd(WebSocketMessage message) throws IOException {
        // 마지막 누적 TEXT CHUNK 저장
        flushTextChunkBuffer();

        isAccumulatingTextChunks = false;
        writeMessage(message);
    }

    /**
     * 누적된 TEXT CHUNK를 병합하여 저장
     */
    private void flushTextChunkBuffer() throws IOException {
        if (textChunkBuffer.length() > 0) {
            // 병합된 TEXT CHUNK로 새 WebSocketMessage 생성
            WebSocketMessage mergedMessage = createMergedTextChunk(textChunkBuffer.toString());
            writeMessage(mergedMessage);
            textChunkBuffer.setLength(0);
        }
    }

    /**
     * 병합된 TEXT CHUNK WebSocketMessage 생성
     */
    private WebSocketMessage createMergedTextChunk(String mergedText) {
        Map<String, Object> data = new HashMap<>();
        data.put("messageType", "text");
        data.put("message", mergedText);

        return WebSocketMessage.builder()
            .kind("chat")
            .action("stream_chunk")
            .replyTo(currentReplyTo)
            .streamId(currentStreamId)
            .data(data)
            .build();
    }

    /**
     * WebSocketMessage를 파일에 저장
     * timestamp + sequence로 unique하고 순서 보장되는 ID 생성
     */
    private void writeMessage(WebSocketMessage message) throws IOException {
        long timestamp = System.currentTimeMillis();

        // 메타정보 생성
        StringBuilder metaStr = new StringBuilder();
        if (message.getReplyTo() != null) {
            metaStr.append("|reply_to:").append(message.getReplyTo());
        }
        if (message.getStreamId() != null) {
            metaStr.append("|stream_id:").append(message.getStreamId());
        }

        // 메타라인 작성 (TS + SEQ)
        String metaLine = String.format(META_FORMAT, timestamp, sequence, message.getMessageType(), metaStr.toString());
        writer.write(metaLine);
        writer.newLine();

        // JSON 작성
        String json = objectMapper.writeValueAsString(message);
        writer.write(json);
        writer.newLine();
        writer.flush();

        logger.debug("Recorded: ts={} seq={} type={}", timestamp, sequence, message.getMessageType());
        sequence++;
    }

    /**
     * 히스토리 복원 - WebSocketMessage를 ChatResponse로 변환하여 전달 (최적화: 스트리밍 방식)
     * Files.readAllLines() 대신 BufferedReader 사용으로 대용량 히스토리 파일 처리
     */
    @Override
    public void replay(Consumer<WebSocketMessage> handler) {
        try {
            if (!Files.exists(historyFilePath)) {
                logger.warn("History file not found: {}", chatSessionId);
                return;
            }

            int count = 0;

            try (java.io.BufferedReader reader = Files.newBufferedReader(historyFilePath)) {
                String line;
                int lineNumber = 0;

                while ((line = reader.readLine()) != null) {
                    lineNumber++;

                    // 헤더 라인 스킵
                    if (line.startsWith("[[[FORMAT_VERSION") ||
                        line.startsWith("[[[SESSION_ID") ||
                        line.startsWith("[[[CREATED_AT")) {
                        continue;
                    }

                    // TS 라인 파싱 (하위 호환성: SEQ도 지원)
                    if (line.startsWith("[[[TS:") || line.startsWith("[[[SEQ:")) {
                        // 다음 라인이 JSON 데이터
                        String jsonLine = reader.readLine();
                        lineNumber++;

                        if (jsonLine != null) {
                            try {
                                WebSocketMessage message = objectMapper.readValue(jsonLine, WebSocketMessage.class);

                                // 혹시 모를 불필요한 메시지 skip (방어 코드)
                                if (!shouldSkipMessageForReplay(message.getMessageType())) {
                                    handler.accept(message);
                                    count++;
                                }
                            } catch (Exception e) {
                                logger.error("Failed to parse message at line {}: {}", lineNumber, jsonLine, e);
                            }
                        }
                    }
                }
            }

            logger.debug("History restored: {} messages from session {}", count, chatSessionId);

        } catch (Exception e) {
            logger.error("Failed to replay history for session: {}", chatSessionId, e);
        }
    }

    /**
     * 히스토리 삭제
     */
    public void clearHistory() {
        try {
            close();
            Files.deleteIfExists(historyFilePath);
            initializeWriter();
            logger.debug("History cleared: {}", chatSessionId);
        } catch (IOException e) {
            logger.error("Failed to clear history", e);
        }
    }

    public void close() {
        if (writer != null) {
            try {
                writer.close();
            } catch (IOException e) {
                logger.error("Failed to close history writer", e);
            }
        }
    }
}
