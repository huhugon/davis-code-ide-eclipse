package com.skax.davis.ui.chat.session;

import static org.dizitart.no2.filters.FluentFilter.where;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import org.dizitart.no2.Nitrite;
import org.dizitart.no2.collection.Document;
import org.dizitart.no2.collection.FindOptions;
import org.dizitart.no2.collection.NitriteCollection;
import org.dizitart.no2.common.SortOrder;
import org.dizitart.no2.index.IndexOptions;
import org.dizitart.no2.index.IndexType;
import org.dizitart.no2.mvstore.MVStoreModule;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Nitrite Database 기반 채팅 히스토리 관리자
 * WebSocketMessage 원본 기반 저장/복원 (FileChatHistoryManager와 동일한 스펙)
 *
 * 특징:
 * - WebSocketMessage 원본 JSON을 저장
 * - TEXT 메시지 CHUNK는 자동 병합하여 저장 (DB 크기 최적화)
 * - 복원 시 원본 메시지를 ChatResponse로 변환하여 전달
 * - 중복 stream_id 방지
 */
public class NitriteChatHistoryManager implements IChatHistoryManager {

    private static final Logger logger = LoggerFactory.getLogger(NitriteChatHistoryManager.class);
    private static final String DB_FILENAME = "davis-chat-history.db";
    private static final String COLLECTION_MESSAGES = "chat_messages";
    private static final ObjectMapper objectMapper;

    static {
        objectMapper = new ObjectMapper();
        objectMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    // 싱글톤 DB 인스턴스 (리소스 절약)
    private static Nitrite db = null;
    private static NitriteCollection messagesCollection = null;

    private String sessionId;

    // 순서 보장용 (timestamp만으로는 같은 ms 내 순서 보장 안 됨)
    private int sequence = 0;

    // TEXT CHUNK 병합용 (FileChatHistoryManager와 동일)
    private StringBuilder textChunkBuffer = new StringBuilder();
    private boolean isAccumulatingTextChunks = false;
    private String currentReplyTo;
    private String currentStreamId;

    /**
     * 생성자
     *
     * @param sessionId 세션 ID
     */
    public NitriteChatHistoryManager(String sessionId) {
        this.sessionId = sessionId;
        if(ChatHistoryManagerFactory.DO_HISTORY_RECORD) initDatabase();
        // timestamp로 정렬하므로 SEQ 복원 불필요
    }

    /**
     * 데이터베이스 초기화 (싱글톤)
     */
    private synchronized void initDatabase() {
        if (db != null && !db.isClosed()) {
            return; // 이미 초기화됨
        }

        try {
            String dbPath = getDefaultDbPath();

            // 디렉토리가 존재하지 않으면 생성
            File dbFile = new File(dbPath);
            File parentDir = dbFile.getParentFile();
            if (parentDir != null && !parentDir.exists()) {
                if (parentDir.mkdirs()) {
                    logger.debug("Created directory: {}", parentDir.getAbsolutePath());
                } else {
                    logger.warn("Failed to create directory: {}", parentDir.getAbsolutePath());
                }
            }

            // MVStore 모듈 설정
            MVStoreModule storeModule = MVStoreModule.withConfig()
                    .filePath(dbPath)
                    .compress(true)
                    .autoCommitBufferSize(2048)
                    .build();

            // Nitrite 데이터베이스 생성
            db = Nitrite.builder()
                    .loadModule(storeModule)
                    .openOrCreate();

            // 컬렉션 가져오기
            messagesCollection = db.getCollection(COLLECTION_MESSAGES);

            // 인덱스 생성 (이미 존재하면 스킵)
            createIndexIfNotExists(messagesCollection, "sessionId");
            createIndexIfNotExists(messagesCollection, "timestamp");
            createIndexIfNotExists(messagesCollection, "sequence");
            createIndexIfNotExists(messagesCollection, "messageType");
            createIndexIfNotExists(messagesCollection, "streamId");

            logger.debug("Nitrite chat history database initialized: {}", dbPath);

        } catch (Exception e) {
            logger.error("Failed to initialize Nitrite database", e);
            throw new RuntimeException("Failed to initialize database", e);
        }
    }

    /**
     * 기본 데이터베이스 경로 가져오기
     */
    private static String getDefaultDbPath() {
        String userHome = System.getProperty("user.home");
        String davisDir = userHome + File.separator + ".davis-code";

        // 디렉토리 생성
        File dir = new File(davisDir);
        if (!dir.exists()) {
            dir.mkdirs();
        }

        return davisDir + File.separator + DB_FILENAME;
    }

    /**
     * 인덱스가 존재하지 않으면 생성
     */
    private void createIndexIfNotExists(NitriteCollection collection, String fieldName) {
        if (!collection.hasIndex(fieldName)) {
            IndexOptions indexOptions = IndexOptions.indexOptions(IndexType.NON_UNIQUE);
            collection.createIndex(indexOptions, fieldName);
            logger.debug("Non-unique index created on field: {}", fieldName);
        }
    }

    /**
     * WebSocketMessage 저장 (FileChatHistoryManager와 동일한 로직)
     */
    @Override
    public synchronized void record(WebSocketMessage message) {
        try {
            if (!ChatHistoryManagerFactory.DO_HISTORY_RECORD) return;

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

    private void handleStreamStart(WebSocketMessage message) {
        // 이전 스트림의 누적 TEXT CHUNK가 있으면 먼저 저장
        flushTextChunkBuffer();

        currentReplyTo = message.getReplyTo();
        currentStreamId = message.getStreamId();
        textChunkBuffer.setLength(0);
        isAccumulatingTextChunks = true;

        writeMessage(message);
    }

    private void handleStreamChunk(WebSocketMessage message) {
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

    private void handleStreamEnd(WebSocketMessage message) {
        // 마지막 누적 TEXT CHUNK 저장
        flushTextChunkBuffer();

        isAccumulatingTextChunks = false;
        writeMessage(message);
    }

    /**
     * 누적된 TEXT CHUNK를 병합하여 저장
     */
    private void flushTextChunkBuffer() {
        if (textChunkBuffer.length() > 0) {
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
     * WebSocketMessage를 DB에 저장
     * timestamp + sequence로 unique하고 순서 보장되는 ID 생성
     */
    private void writeMessage(WebSocketMessage message) {
        try {
            long timestamp = System.currentTimeMillis();

            // WebSocketMessage를 JSON으로 직렬화
            String messageJson = objectMapper.writeValueAsString(message);

            // Document 생성 (timestamp + sequence로 정렬)
            Document doc = Document.createDocument("sessionId", sessionId)
                    .put("timestamp", timestamp)
                    .put("sequence", sequence)
                    .put("messageType", message.getMessageType())
                    .put("streamId", message.getStreamId())
                    .put("replyTo", message.getReplyTo())
                    .put("messageJson", messageJson);

            // TEXT CHUNK의 경우 검색용 필드 추가
            if ("chat/stream_chunk".equals(message.getMessageType())) {
                String chunkType = message.getDataString("messageType");
                if ("text".equals(chunkType)) {
                    String text = message.getDataString("message");
                    doc.put("mergedText", text);
                }
            }

            messagesCollection.insert(doc);

            logger.debug("Recorded: ts={} seq={} type={}", timestamp, sequence, message.getMessageType());
            sequence++;

        } catch (Exception e) {
            logger.error("Failed to write message to DB", e);
        }
    }

    /**
     * 히스토리 삭제
     */
    @Override
    public void clearHistory() {
        try {
            messagesCollection.remove(where("sessionId").eq(sessionId));
            sequence = 0;
            logger.debug("History cleared: {}", sessionId);
        } catch (Exception e) {
            logger.error("Failed to clear history", e);
        }
    }

    /**
     * 리소스 정리
     */
    @Override
    public void close() {
        if (db != null && !db.isClosed()) {
            db.commit();
            logger.debug("Database committed for session: {}", sessionId);
        }
        // DB는 싱글톤이므로 닫지 않음
    }

    /**
     * 히스토리 복원 - WebSocketMessage를 순서대로 전달 (최적화: DB 정렬 + 스트리밍)
     * - timestamp + sequence로 정렬 (같은 ms 내 순서 보장)
     * - 스트리밍 방식으로 메모리 효율적 처리
     */
    @Override
    public void replay(Consumer<WebSocketMessage> handler) {
        try {
            if (messagesCollection == null) {
                logger.warn("Messages collection not initialized");
                return;
            }

            // DB에서 timestamp, sequence 순서로 정렬하여 스트리밍 조회
            FindOptions findOptions = FindOptions.orderBy("timestamp", SortOrder.Ascending)
                    .thenOrderBy("sequence", SortOrder.Ascending);

            messagesCollection
                    .find(where("sessionId").eq(sessionId), findOptions)
                    .forEach(doc -> {
                        try {
                            String messageJson = (String) doc.get("messageJson");
                            if (messageJson != null) {
                                WebSocketMessage message = objectMapper.readValue(messageJson, WebSocketMessage.class);

                                // 혹시 모를 불필요한 메시지 skip (방어 코드)
                                if (!shouldSkipMessageForReplay(message.getMessageType())) {
                                    handler.accept(message);
                                }
                            }
                        } catch (Exception e) {
                            logger.error("Failed to parse message: {}", doc, e);
                        }
                    });

            long messageCount = messagesCollection
                    .find(where("sessionId").eq(sessionId))
                    .size();

            logger.debug("History restored: {} messages from session {}", messageCount, sessionId);

        } catch (Exception e) {
            logger.error("Failed to replay history for session: {}", sessionId, e);
        }
    }

    /**
     * 복원 시 skip할 메시지 판별 (방어 코드)
     */
    private boolean shouldSkipMessageForReplay(String messageType) {
        if (messageType == null) {
            return true;
        }

        // error 메시지는 항상 복원
        if (messageType.endsWith("/error")) {
            return false;
        }

        // system/workspace 초기화 메시지는 복원 안 함
        return messageType.equals("system/connected") ||
               messageType.equals("workspace/ack") ||
               messageType.equals("workspace/workspace_state");
    }

    /**
     * 데이터베이스 닫기 (전체 종료 시에만 호출)
     */
    public static synchronized void closeDatabase() {
        if (db != null && !db.isClosed()) {
            db.close();
            logger.debug("Nitrite chat history database closed");
            db = null;
            messagesCollection = null;
        }
    }
}
