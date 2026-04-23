package com.skax.davis.ui.chat.service.merge;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.jgit.diff.DiffAlgorithm;
import org.eclipse.jgit.diff.Edit;
import org.eclipse.jgit.diff.EditList;
import org.eclipse.jgit.diff.RawText;
import org.eclipse.jgit.diff.RawTextComparator;

import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.ChangeSetInfo;
import com.skax.davis.ui.diff.model.FileDiffInfo;
import com.skax.davis.ui.diff.model.HunkHeaderInfo;
import com.skax.davis.ui.diff.model.HunkInfo;

/**
 * LLM이 동일 파일에 대해 여러 ChangeSet을 보낼 때 누적 병합을 수행하는 엔진.
 *
 * 핵심 동작:
 *   1. 첫 CS 도착 (initialize): 파일별 originalCode 저장, workingBuffer = originalCode 복사 후
 *      CS1 hunk를 all-or-nothing으로 적용
 *   2. 후속 CS 도착 (applyIncremental): 각 파일 workingBuffer에 hunk 누적 적용.
 *      실패 시 snapshot으로 롤백 → 파일 단위 FALLBACK, 다음 CS 재시도 가능
 *   3. regenerateMerged: 원본 vs workingBuffer를 JGit HistogramDiff로 재계산하여 merged hunk 생성
 *   4. clear/release: 세션 해제
 *
 * 모든 public 메서드는 synchronized (WebSocket 스레드 안전).
 *
 * <b>불변식:</b> originalCode는 initialize 시점 값을 유지한다. 후속 CS의 originalCode 필드는 무시.
 */
public class DiffMergeEngine {

    // key = ChangeSet ID, value = 파일 경로 → StringBuilder workingBuffer
    private final Map<String, Map<String, StringBuilder>> workingBuffers = new HashMap<>();

    // key = ChangeSet ID, value = 파일 경로 → originalCode (불변)
    private final Map<String, Map<String, String>> originalBuffers = new HashMap<>();

    // key = ChangeSet ID, value = 파일 경로 → 마지막 MergeStatus
    private final Map<String, Map<String, MergeStatus>> lastStatuses = new HashMap<>();

    public synchronized MergeResult initialize(String changeSetId, ChangeSetInfo changeSet) {
        Map<String, StringBuilder> workMap = new HashMap<>();
        Map<String, String> origMap = new HashMap<>();
        Map<String, MergeStatus> statusMap = new HashMap<>();
        workingBuffers.put(changeSetId, workMap);
        originalBuffers.put(changeSetId, origMap);
        lastStatuses.put(changeSetId, statusMap);

        MergeResult result = new MergeResult();

        for (FileDiffInfo file : changeSet.getFiles()) {
            String path = file.getPath();
            // DCI-667: CRLF → LF 정규화 (Windows 파일 호환)
            String original = normalizeLineEndings(file.getOriginalCode());
            origMap.put(path, original);

            StringBuilder buffer = new StringBuilder(original);
            try {
                for (HunkInfo hunk : file.getHunks()) {
                    HunkApplier.apply(path, buffer, hunk);
                }
                workMap.put(path, buffer);
                statusMap.put(path, MergeStatus.SUCCESS);
                result.put(path, file, MergeStatus.SUCCESS);
            } catch (HunkApplyException ex) {
                // FALLBACK이어도 workMap에 original 상태를 등록해야 한다.
                // 그래야 이후 applyIncremental 재시도 시 workMap.get(path)가 null이 되지 않음.
                workMap.put(path, new StringBuilder(original));
                statusMap.put(path, MergeStatus.FALLBACK);
                result.put(path, file, MergeStatus.FALLBACK);
                result.addWarning(path, ex.getMessage());
            }
        }
        return result;
    }

    public synchronized MergeResult applyIncremental(String changeSetId, ChangeSetInfo changeSet) {
        Map<String, StringBuilder> workMap = workingBuffers.get(changeSetId);
        Map<String, String> origMap = originalBuffers.get(changeSetId);
        Map<String, MergeStatus> statusMap = lastStatuses.get(changeSetId);

        if (workMap == null || origMap == null) {
            throw new IllegalStateException("DiffMergeEngine not initialized for changeSetId=" + changeSetId);
        }

        MergeResult result = new MergeResult();

        for (FileDiffInfo newFile : changeSet.getFiles()) {
            String path = newFile.getPath();

            // 새 파일 (initialize에 없던 파일) → origMap + workMap 신규 entry
            if (!origMap.containsKey(path)) {
                // DCI-667: CRLF → LF 정규화
                String original = normalizeLineEndings(newFile.getOriginalCode());
                origMap.put(path, original);
                workMap.put(path, new StringBuilder(original));
            }

            // 불변식: originalCode는 첫 CS 값 유지 → newFile.originalCode 무시

            StringBuilder buffer = workMap.get(path);
            StringBuilder snapshot = new StringBuilder(buffer); // 실패 시 복원용

            try {
                for (HunkInfo hunk : newFile.getHunks()) {
                    HunkApplier.apply(path, buffer, hunk);
                }
                statusMap.put(path, MergeStatus.SUCCESS);
                result.put(path, newFile, MergeStatus.SUCCESS);
            } catch (HunkApplyException ex) {
                // all-or-nothing 보강: snapshot으로 복원
                buffer.setLength(0);
                buffer.append(snapshot);

                statusMap.put(path, MergeStatus.FALLBACK);
                result.put(path, newFile, MergeStatus.FALLBACK);
                result.addWarning(path, ex.getMessage());
            }
        }
        return result;
    }

    public synchronized ChangeSetInfo regenerateMerged(String changeSetId) {
        Map<String, StringBuilder> workMap = workingBuffers.get(changeSetId);
        Map<String, String> origMap = originalBuffers.get(changeSetId);
        if (workMap == null || origMap == null) {
            throw new IllegalStateException("Not initialized: " + changeSetId);
        }

        ChangeSetInfo merged = new ChangeSetInfo();
        merged.setId(changeSetId);
        int totalHunks = 0;

        for (Map.Entry<String, String> e : origMap.entrySet()) {
            String path = e.getKey();
            String original = e.getValue();
            StringBuilder buffer = workMap.get(path);
            String current = buffer == null ? original : buffer.toString();

            FileDiffInfo fd = new FileDiffInfo();
            fd.setId(path);
            fd.setPath(path);
            fd.setOperation("modify");
            fd.setOriginalCode(original);
            fd.setModifiedCode(current);

            List<HunkInfo> hunks = diffToHunks(original, current);
            fd.setHunks(hunks);
            totalHunks += hunks.size();

            merged.getFiles().add(fd);
        }

        merged.setTotalHunks(totalHunks);
        return merged;
    }

    /**
     * JGit HistogramDiff로 두 텍스트 비교 → HunkInfo 목록 생성.
     * Edit 하나당 HunkInfo 하나, 앞뒤 3줄 context 포함.
     */
    private List<HunkInfo> diffToHunks(String original, String current) {
        RawText orig = new RawText(original.getBytes(StandardCharsets.UTF_8));
        RawText curr = new RawText(current.getBytes(StandardCharsets.UTF_8));

        EditList edits = DiffAlgorithm
            .getAlgorithm(DiffAlgorithm.SupportedAlgorithm.HISTOGRAM)
            .diff(RawTextComparator.DEFAULT, orig, curr);

        List<HunkInfo> result = new ArrayList<>();
        int hunkSeq = 0;
        for (Edit edit : edits) {
            hunkSeq++;
            HunkInfo hunk = new HunkInfo();
            hunk.setId("merged-h" + hunkSeq);
            hunk.setStatus("pending");

            int contextLines = 3;
            int oldStart = Math.max(0, edit.getBeginA() - contextLines);
            int oldEnd = Math.min(orig.size(), edit.getEndA() + contextLines);
            int newStart = Math.max(0, edit.getBeginB() - contextLines);
            int newEnd = Math.min(curr.size(), edit.getEndB() + contextLines);

            HunkHeaderInfo header = new HunkHeaderInfo();
            header.setOldStart(oldStart + 1);
            header.setOldCount(oldEnd - oldStart);
            header.setNewStart(newStart + 1);
            header.setNewCount(newEnd - newStart);
            hunk.setHeader(header);

            List<ChangeInfo> changes = new ArrayList<>();

            // leading context
            for (int i = oldStart; i < edit.getBeginA(); i++) {
                changes.add(makeChange("context",
                    i + 1, (i - oldStart) + newStart + 1, orig.getString(i)));
            }
            // deletes
            for (int i = edit.getBeginA(); i < edit.getEndA(); i++) {
                changes.add(makeChange("delete", i + 1, null, orig.getString(i)));
            }
            // inserts
            for (int i = edit.getBeginB(); i < edit.getEndB(); i++) {
                changes.add(makeChange("insert", null, i + 1, curr.getString(i)));
            }
            // trailing context
            for (int i = edit.getEndA(); i < oldEnd; i++) {
                int newIdx = edit.getEndB() + (i - edit.getEndA());
                changes.add(makeChange("context", i + 1, newIdx + 1, orig.getString(i)));
            }

            hunk.setChanges(changes);
            result.add(hunk);
        }
        return result;
    }

    private static ChangeInfo makeChange(String type, Integer oldLine, Integer newLine, String content) {
        ChangeInfo ci = new ChangeInfo();
        ci.setType(type);
        ci.setOldLineNumber(oldLine);
        ci.setNewLineNumber(newLine);
        ci.setContent(content);
        return ci;
    }

    /**
     * DCI-667: 텍스트 정규화. CRLF/CR → LF 변환 및 라인 끝 공백류 제거.
     * HunkApplier.normalizeForCompare를 위임 호출하여 buffer 처리와 일관된 결과를 보장한다.
     */
    private static String normalizeLineEndings(String s) {
        return HunkApplier.normalizeForCompare(s);
    }

    public synchronized void clear() {
        workingBuffers.clear();
        originalBuffers.clear();
        lastStatuses.clear();
    }

    public synchronized void release(String changeSetId) {
        workingBuffers.remove(changeSetId);
        originalBuffers.remove(changeSetId);
        lastStatuses.remove(changeSetId);
    }

    // 테스트 편의용
    public synchronized String getWorkingBuffer(String changeSetId, String path) {
        Map<String, StringBuilder> map = workingBuffers.get(changeSetId);
        if (map == null) return null;
        StringBuilder buf = map.get(path);
        return buf == null ? null : buf.toString();
    }
}
