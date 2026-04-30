package com.skax.davis.ui.chat.service.merge;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import com.skax.davis.ui.diff.model.FileDiffInfo;

/**
 * DiffMergeEngine의 병합 결과 DTO.
 *
 * - mergedFiles: 파일 경로 → 최종 병합된 FileDiffInfo (SUCCESS는 재diff 결과, FALLBACK은 newFile 그대로)
 * - statuses: 파일 경로 → MergeStatus
 * - warnings: 파일 경로 → 경고 메시지 (FALLBACK 시 HunkApplyException 메시지)
 */
public class MergeResult {

    private final Map<String, FileDiffInfo> mergedFiles = new HashMap<>();
    private final Map<String, MergeStatus> statuses = new HashMap<>();
    private final Map<String, String> warnings = new HashMap<>();

    public void put(String path, FileDiffInfo file, MergeStatus status) {
        mergedFiles.put(path, file);
        statuses.put(path, status);
    }

    public void addWarning(String path, String message) {
        warnings.put(path, message);
    }

    public Map<String, FileDiffInfo> getMergedFiles() {
        return Collections.unmodifiableMap(mergedFiles);
    }

    public MergeStatus getStatus(String path) {
        return statuses.get(path);
    }

    public Map<String, MergeStatus> getStatuses() {
        return Collections.unmodifiableMap(statuses);
    }

    public Map<String, String> getWarnings() {
        return Collections.unmodifiableMap(warnings);
    }

    public boolean hasFallback() {
        return statuses.values().contains(MergeStatus.FALLBACK);
    }
}
