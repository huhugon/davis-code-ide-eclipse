package com.skax.davis.ui.chat.protocol;

/**
 * Constants for Worktree domain actions (DC-777).
 *
 * <p>격리 git worktree 상태 표시 + 정리(병합/폐기) RPC. Runtime 계약은
 * {@code app/websocket/domains/worktree.py}, {@code app/services/worktree_service.py} 참조.</p>
 */
public class WorktreeAction {

    /** IDE → Runtime: 현재 worktree 상태 조회 (상태바 동기화) */
    public static final String WORKTREE_STATUS = "worktree_status";

    /** IDE → Runtime: 활성 worktree 정리 ('merge' | 'discard') */
    public static final String WORKTREE_EXIT = "worktree_exit";

    /** Runtime → IDE: enter/exit 시 worktree 상태 push (상태바 live 갱신) */
    public static final String WORKTREE_STATE = "worktree_state";

    private WorktreeAction() {
        // Utility class - prevent instantiation
    }
}
