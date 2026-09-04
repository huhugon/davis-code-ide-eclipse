package com.skax.davis.ui.chat.protocol;

public class DiffAction {
    // Turn-level (DC-603, Diff Engine V2)
    // - turn_changes: Runtime → IDE (PENDING_USER_ACK 진입 시 TurnReview 전달)
    // - turn_status:  Runtime → IDE notification (상태 전이 알림)
    public static final String TURN_CHANGES = "turn_changes";
    public static final String TURN_STATUS = "turn_status";

    // ADR-0002 Checkpoint Rollback Model
    // - turn_ack:               IDE → Runtime (마지막 turn을 USER_ACKED로 확정)
    // - turn_reject:            IDE → Runtime (마지막 turn soft reject — 디스크만 원복, 대화 유지)
    // - chat_list_checkpoints:  IDE → Runtime (chat checkpoint 목록 조회)
    // - chat_rewind:            IDE → Runtime (target turn 직전 상태로 disk + 대화 rollback)
    // - chat_rewound:           Runtime → IDE notification (rollback 결과 broadcast)
    public static final String TURN_ACK = "turn_ack";
    public static final String TURN_REJECT = "turn_reject";
    public static final String CHAT_LIST_CHECKPOINTS = "chat_list_checkpoints";
    public static final String CHAT_REWIND = "chat_rewind";
    public static final String CHAT_REWOUND = "chat_rewound";

    // 구조화 리뷰 페이로드
    // - turn_fetch_content: IDE → Runtime (baseline/modified 대용량 ref 마커 → 전문 해석)
    public static final String TURN_FETCH_CONTENT = "turn_fetch_content";

    // 턴 결정 액션 — DC-1694 로 재결정 단계가 사라져 두 값만 남는다.
    // 충돌이 나도 되묻지 않고 확정 + 사유 알림 (turn-decision-ide-parity.md §1).
    public static final String DECISION_ACCEPT = "accept";
    public static final String DECISION_REJECT = "reject";

    private DiffAction() {}
}
