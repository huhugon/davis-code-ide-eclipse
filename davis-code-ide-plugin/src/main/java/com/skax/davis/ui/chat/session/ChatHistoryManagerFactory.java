package com.skax.davis.ui.chat.session;

/**
 * ChatHistoryManager 생성 Factory
 *
 * 파일 기반 또는 데이터베이스 기반 저장소를 선택하여 생성
 */
public class ChatHistoryManagerFactory {

    /**
     * 저장 방식 선택 Flag
     * - true: Database (Nitrite) 사용
     * - false: File 사용 (기본값)
     */
    private static final boolean USE_DATABASE_STORAGE = false;
    public static final boolean DO_HISTORY_RECORD = false;

    /**
     * 설정된 저장 방식에 따라 ChatHistoryManager 인스턴스 생성
     *
     * @param sessionId 세션 ID
     * @return IChatHistoryManager 구현체
     */
    public static IChatHistoryManager create(String sessionId) {
        if (USE_DATABASE_STORAGE) {
            return new NitriteChatHistoryManager(sessionId);
        } else {
            return new FileChatHistoryManager(sessionId);
        }
    }

    /**
     * 현재 사용 중인 저장 방식 반환
     *
     * @return "DATABASE" 또는 "FILE"
     */
    public static String getStorageType() {
        return USE_DATABASE_STORAGE ? "DATABASE" : "FILE";
    }

    private ChatHistoryManagerFactory() {
        // Utility class
    }
}
