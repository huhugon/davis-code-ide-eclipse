package com.skax.davis.ui.chat.protocol;

public class DiffAction {
    // V1 (deprecated, Runtime이 V2로 전환 완료될 때까지 병행 유지) — DC-603
    public static final String DIFF_PARSE = "diff_parse";
    public static final String DIFF_VALIDATE = "diff_validate";
    public static final String HUNK_DECIDE = "hunk_decide";
    public static final String CHANGESET_APPLY = "changeset_apply";
    public static final String CHANGESET_ROLLBACK = "changeset_rollback";

    // V2 turn-level (DC-603, Diff Engine V2)
    // - turn_changes: Runtime → IDE (PENDING_USER_ACK 진입 시 TurnReview 전달)
    // - turn_decide:  Deprecated (ADR-0002) — Runtime이 deprecation 응답만 반환
    // - turn_status:  Runtime → IDE notification (상태 전이 알림)
    public static final String TURN_CHANGES = "turn_changes";
    public static final String TURN_DECIDE = "turn_decide";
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

    // V2 decision actions (rpc-contract §2.2) — Deprecated, ADR-0002으로 대체
    public static final String DECISION_ACCEPT = "accept";
    public static final String DECISION_REJECT = "reject";
    public static final String DECISION_ACCEPT_CURRENT = "accept_current";
    public static final String DECISION_MARK_RESOLVED = "mark_resolved";

    private DiffAction() {}
}
