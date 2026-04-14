package com.skax.davis.ui.chat.service.merge;

/**
 * 파일별 병합 결과 상태.
 *
 * - SUCCESS: 누적 병합 성공. workingBuffer에 hunk가 모두 적용됨
 * - FALLBACK: hunk 적용 실패로 교체 모드로 복귀. workingBuffer는 마지막 성공 상태 유지
 */
public enum MergeStatus {
    SUCCESS,
    FALLBACK
}
