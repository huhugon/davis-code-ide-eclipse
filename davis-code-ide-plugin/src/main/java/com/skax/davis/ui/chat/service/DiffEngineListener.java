package com.skax.davis.ui.chat.service;

import java.util.Map;

import com.skax.davis.ui.diff.model.ApplyFileContentNotification;
import com.skax.davis.ui.diff.model.ChangeSetInfo;
import com.skax.davis.ui.diff.model.ChatRewoundNotification;
import com.skax.davis.ui.diff.model.TurnReview;

public interface DiffEngineListener {
    // V1 (deprecated, Runtime이 V2 전환 완료될 때까지 병행 유지) — DC-603
    void onChangeSetParsed(ChangeSetInfo changeSet);
    void onFileContentReceived(ApplyFileContentNotification notification);
    void onConflictDetected(Map<String, Object> data);

    // V2 (DC-603) — 기본 구현은 no-op. V2 페이로드가 도착하지 않으면 호출되지 않으므로
    // 기존 구현체는 변경 없이 그대로 동작한다.

    /**
     * Runtime이 turn/changes 메시지로 TurnReview를 보냈을 때 호출.
     * IDE는 TurnReviewPanel을 렌더링하고 affected file을 refresh/reload한다.
     */
    default void onTurnChanges(TurnReview review) {}

    /**
     * Runtime이 turn/status notification으로 상태 전이를 알릴 때 호출.
     * {@code review}는 review 컨텍스트(파일 목록 등)를 함께 동봉하는 경우도 있고,
     * 상태만 전송하는 경우도 있다 — 후자에선 files가 비어 있다.
     */
    default void onTurnStatus(TurnReview review) {}

    /**
     * ADR-0002 — chat/rewound broadcast 수신 시 호출.
     * Runtime이 disk를 target_turn_id 직전 상태로 복원한 결과를 알려준다.
     * IDE는 chat history 패널에서 해당 turn 이후 메시지를 제거하고
     * filesRestored에 포함된 파일들을 editor refresh 한다.
     *
     * 호출자 세션 본인도 broadcast 대상이므로 RPC 응답과 본 콜백을 동시에 받을 수 있다.
     * 두 경로 모두 idempotent하게 처리해야 한다.
     */
    default void onChatRewound(ChatRewoundNotification notification) {}
}
