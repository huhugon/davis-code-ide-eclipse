package com.skax.davis.ui.chat.session;

import java.util.function.Consumer;

import com.skax.davis.ui.chat.protocol.WebSocketMessage;

/**
 * 채팅 히스토리 관리 인터페이스
 *
 * 파일 기반 또는 데이터베이스 기반 저장소 구현을 위한 공통 인터페이스
 */
public interface IChatHistoryManager {

    /**
     * WebSocketMessage 저장
     *
     * @param message 저장할 메시지
     */
    void record(WebSocketMessage message);

    /**
     * 히스토리 복원 - 저장된 메시지를 순서대로 전달
     *
     * @param handler 메시지 처리 핸들러
     */
    void replay(Consumer<WebSocketMessage> handler);

    /**
     * 히스토리 삭제
     */
    void clearHistory();

    /**
     * 리소스 정리 및 종료
     */
    void close();
}
