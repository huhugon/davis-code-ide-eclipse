package com.skax.davis.ui.chat.session;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.resources.ResourcesPlugin;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.protocol.MessageFactory;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;

/**
 * 채팅 히스토리 관리 - WebSocketMessage 원본 기반 저장/복원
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
public class ChatHistoryManager {

    private static final Logger logger = LoggerFactory.getLogger(ChatHistoryManager.class);
    private static final String HISTORY_DIR = "history";
    private static final String FORMAT_VERSION = "2.0";
    private static final String META_FORMAT = "[[[SEQ:%d|TYPE:%s%s]]]";
    //private static final Pattern META_PATTERN = Pattern.compile("\\[\\[\\[SEQ:(\\d+)\\|TYPE:(.*?)(\\|.*?)?\\]\\]\\]");
    private static final ObjectMapper objectMapper;

    private static final boolean DO_HISTORY_RECORD = false;
    
    
    static {
        objectMapper = new ObjectMapper();
        // 알 수 없는 속성 무시 (하위 호환성)
        objectMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    private String chatSessionId;
    private Path historyFilePath;
    private BufferedWriter writer;

    // 순서 관리
    private int sequenceNumber = 0;

    // TEXT CHUNK 병합용
    private StringBuilder textChunkBuffer = new StringBuilder();
    private boolean isAccumulatingTextChunks = false;
    private String currentReplyTo;
    private String currentStreamId;

    // 중복 stream_id 방지용
    private Set<String> recordedStreamIds = new HashSet<>();

    public ChatHistoryManager(String chatSessionId) {
        this.chatSessionId = chatSessionId;
        this.historyFilePath = getHistoryFilePath(chatSessionId);
        initializeWriter();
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
            } else {
                // 기존 파일에서 시퀀스 번호와 stream_id 목록 복원
                loadExistingData();
            }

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
        logger.info("History file header written: session={}", chatSessionId);
    }

    /**
     * 기존 히스토리 파일에서 데이터 복원
     * - 마지막 시퀀스 번호
     * - 이미 저장된 stream_id 목록 (중복 방지용)
     */
    private void loadExistingData() {
        try {
            List<String> lines = Files.readAllLines(historyFilePath);
            int maxSeq = 0;

            for (String line : lines) {
                if (line.startsWith("[[[SEQ:")) {
                    // 시퀀스 번호 추출
                    Matcher seqMatcher = Pattern.compile("SEQ:(\\d+)").matcher(line);
                    if (seqMatcher.find()) {
                        int seq = Integer.parseInt(seqMatcher.group(1));
                        maxSeq = Math.max(maxSeq, seq);
                    }

                    // stream_id 추출
                    Matcher streamMatcher = Pattern.compile("stream_id:([^\\]]+)").matcher(line);
                    if (streamMatcher.find()) {
                        String streamId = streamMatcher.group(1);
                        recordedStreamIds.add(streamId);
                    }
                }
            }

            sequenceNumber = maxSeq;
            logger.debug("Loaded existing data: seq={}, stream_ids={}", maxSeq, recordedStreamIds.size());

        } catch (Exception e) {
            logger.warn("Failed to load existing data, starting from 0", e);
            sequenceNumber = 0;
            recordedStreamIds.clear();
        }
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
        	
        	if(!DO_HISTORY_RECORD) return;
        	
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
        // 중복 stream_id 체크
        String streamId = message.getStreamId();
        if (streamId != null && recordedStreamIds.contains(streamId)) {
            logger.debug("Skipping duplicate stream: {}", streamId);
            // 중복 스트림이므로 currentStreamId를 null로 설정하여 후속 chunk들도 skip
            currentStreamId = null;
            return;
        }

        // 이전 스트림의 누적 TEXT CHUNK가 있으면 먼저 저장
        flushTextChunkBuffer();

        currentReplyTo = message.getReplyTo();
        currentStreamId = streamId;
        textChunkBuffer.setLength(0);
        isAccumulatingTextChunks = true;

        // stream_id 기록
        if (streamId != null) {
            recordedStreamIds.add(streamId);
        }

        writeMessage(message);
    }

    private void handleStreamChunk(WebSocketMessage message) throws IOException {
        // 중복 스트림이면 skip
        if (currentStreamId == null) {
            return;
        }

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
        // 중복 스트림이면 skip
        if (currentStreamId == null) {
            return;
        }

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
     */
    private void writeMessage(WebSocketMessage message) throws IOException {
        sequenceNumber++;

        // 메타정보 생성
        StringBuilder metaStr = new StringBuilder();
        if (message.getReplyTo() != null) {
            metaStr.append("|reply_to:").append(message.getReplyTo());
        }
        if (message.getStreamId() != null) {
            metaStr.append("|stream_id:").append(message.getStreamId());
        }

        // 메타라인 작성
        String metaLine = String.format(META_FORMAT, sequenceNumber, message.getMessageType(), metaStr.toString());
        writer.write(metaLine);
        writer.newLine();

        // JSON 작성
        String json = objectMapper.writeValueAsString(message);
        writer.write(json);
        writer.newLine();
        writer.flush();

        logger.debug("Recorded: seq={} type={}", sequenceNumber, message.getMessageType());
    }

    /**
     * 히스토리 복원 - WebSocketMessage를 ChatResponse로 변환하여 전달
     */
    public static void replay(String sessionId, Consumer<WebSocketMessage> handler) {
        try {
            ChatHistoryManager temp = new ChatHistoryManager(sessionId);
            Path historyFile = temp.historyFilePath;

            if (!Files.exists(historyFile)) {
                logger.warn("History file not found: {}", sessionId);
                return;
            }

            List<String> lines = Files.readAllLines(historyFile);
            int count = 0;

            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);

                // 헤더 라인 스킵
                if (line.startsWith("[[[FORMAT_VERSION") ||
                    line.startsWith("[[[SESSION_ID") ||
                    line.startsWith("[[[CREATED_AT")) {
                    continue;
                }

                // SEQ 라인 파싱
                if (line.startsWith("[[[SEQ:")) {
                    if (i + 1 < lines.size()) {
                        String jsonLine = lines.get(++i);

                        try {
                            WebSocketMessage message = objectMapper.readValue(jsonLine, WebSocketMessage.class);

                            // 혹시 모를 불필요한 메시지 skip (방어 코드)
                            if (!shouldSkipMessageForReplay(message.getMessageType())) {
                                handler.accept(message);
                                count++;
                            }
                        } catch (Exception e) {
                            logger.error("Failed to parse message at line {}: {}", i, jsonLine, e);
                        }
                    }
                }
            }

            logger.info("History restored: {} messages from session {}", count, sessionId);

        } catch (Exception e) {
            logger.error("Failed to replay history for session: {}", sessionId, e);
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
            logger.info("History cleared: {}", chatSessionId);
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
