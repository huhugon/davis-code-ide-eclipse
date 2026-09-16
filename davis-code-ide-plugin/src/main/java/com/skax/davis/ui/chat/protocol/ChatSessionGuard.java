package com.skax.davis.ui.chat.protocol;

/** 새 대화 전환 이후에는 현재 발급 요청의 응답만 대화 ID를 정할 수 있다. */
public final class ChatSessionGuard {
    private boolean reset;
    private String requestId;
    private long generation;

    public synchronized void reset() {
        reset = true;
        generation++;
        requestId = null;
    }

    public synchronized boolean canRecover() {
        return !reset;
    }

    public synchronized long generation() {
        return generation;
    }

    public synchronized boolean isCurrent(long expectedGeneration) {
        return generation == expectedGeneration;
    }

    /** 전송 전에 등록한다. 수신 스레드가 먼저 응답을 처리하는 경합을 방지한다. */
    public synchronized void requested(String id) {
        requestId = id;
    }

    public synchronized boolean acceptsCreation(String replyTo) {
        return requestId != null ? requestId.equals(replyTo) : !reset;
    }

    public synchronized boolean acceptsTurn(String currentChatId, String responseChatId) {
        if (responseChatId == null || responseChatId.isEmpty()) return true;
        if (currentChatId != null && !currentChatId.isEmpty()) {
            return currentChatId.equals(responseChatId);
        }
        return !reset;
    }
}
