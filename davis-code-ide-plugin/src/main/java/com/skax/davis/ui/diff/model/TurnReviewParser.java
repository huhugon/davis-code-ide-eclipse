package com.skax.davis.ui.diff.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * turn_changes / turn_status의 data 페이로드(Map)를 {@link TurnReview} 모델로 변환하는
 * 순수 파서. 원래 DiffEngineClient의 private 메서드였으나, 구조화 리뷰 페이로드
 * (baseVersion / baseline / modified / changeBlocks / isReplay) 소비를 골든 픽스처로
 * 직접 검증할 수 있도록 분리했다.
 *
 * <p>(주의) Tycho 순수 유닛 테스트 대상 — Eclipse Platform 의존(로거 포함)을 두지 말 것.
 * 파싱 실패는 null 반환으로 알리고, 로깅은 호출부(DiffEngineClient)가 담당한다.</p>
 */
public final class TurnReviewParser {

    private TurnReviewParser() {}

    /**
     * turn_changes / turn_status 페이로드를 TurnReview로 파싱.
     * 페이로드 스펙은 rpc-contract §3.1 (turn_changes) / §3.3 (turn_status) 참조.
     *
     * @return 파싱된 TurnReview. data가 null이거나 turnId가 없거나 파싱 실패면 null.
     */
    @SuppressWarnings("unchecked")
    public static TurnReview parse(Map<String, Object> data) {
        if (data == null) return null;
        try {
            TurnReview review = new TurnReview();
            review.setWorkspaceId(getString(data, "workspaceId"));
            review.setChatId(getString(data, "chatId"));
            review.setTurnId(getString(data, "turnId"));
            // 채팅 턴 앵커. envelope streamId(setStreamId)와 달리 payload에서 온다.
            review.setChatTurnId(getString(data, "chatTurnId"));
            review.setStatus(getString(data, "status"));
            review.setCommitSha(getString(data, "commitSha"));
            review.setResolution(getString(data, "resolution"));
            review.setFinalized(getBool(data, "isFinalized"));
            // 히스토리 재전달 플래그 — 소비 측 read-only 분기 기준.
            review.setReplay(getBool(data, "isReplay"));
            review.setDecisionCount(getInt(data, "decisionCount"));

            Object summaryObj = data.get("summary");
            if (summaryObj instanceof Map) {
                Map<String, Object> summary = (Map<String, Object>) summaryObj;
                review.setTotalFiles(getInt(summary, "files"));
                review.setTotalAdditions(getInt(summary, "additions"));
                review.setTotalDeletions(getInt(summary, "deletions"));
            }

            Object filesObj = data.get("files");
            if (filesObj instanceof List) {
                List<Object> filesList = (List<Object>) filesObj;
                for (Object fileObj : filesList) {
                    if (fileObj instanceof Map) {
                        review.getFiles().add(parseFile((Map<String, Object>) fileObj));
                    }
                }
            }

            // conflicts는 turn_decide_result에 동봉되지만 TurnReview로 변환할 때는
            // 각 conflict의 path를 매칭해 files[i].conflictReason에 주입한다.
            Object conflictsObj = data.get("conflicts");
            if (conflictsObj instanceof List) {
                List<Object> conflicts = (List<Object>) conflictsObj;
                for (Object cObj : conflicts) {
                    if (!(cObj instanceof Map)) continue;
                    Map<String, Object> c = (Map<String, Object>) cObj;
                    String path = getString(c, "path");
                    String reason = getString(c, "reason");
                    if (path == null) continue;
                    for (TurnFileChange f : review.getFiles()) {
                        if (path.equals(f.getPath())) {
                            f.setConflictReason(reason);
                            break;
                        }
                    }
                }
            }

            Object actionsObj = data.get("actions");
            if (actionsObj instanceof List) {
                for (Object a : (List<Object>) actionsObj) {
                    if (a != null) review.getActions().add(String.valueOf(a));
                }
            }
            // turn_decide_result에서는 actions 대신 allowedActions가 올 수 있다 (rpc-contract §3.2 conflict 응답).
            Object allowedActionsObj = data.get("allowedActions");
            if (allowedActionsObj instanceof List) {
                for (Object a : (List<Object>) allowedActionsObj) {
                    if (a != null) review.getActions().add(String.valueOf(a));
                }
            }

            // ADR-037: verification 필드 파싱 (하위호환: 필드 없거나 null이면 무시)
            Object verificationObj = data.get("verification");
            if (verificationObj instanceof Map) {
                Map<String, Object> verMap = (Map<String, Object>) verificationObj;
                TurnReview.VerificationInfo verInfo = new TurnReview.VerificationInfo();
                verInfo.setStatus(getString(verMap, "status"));
                verInfo.setReason(getString(verMap, "reason"));
                verInfo.setBasis(getString(verMap, "basis"));
                Object commandsObj = verMap.get("commands");
                if (commandsObj instanceof List) {
                    List<String> commandsList = new ArrayList<>();
                    for (Object cmd : (List<Object>) commandsObj) {
                        if (cmd != null) commandsList.add(String.valueOf(cmd));
                    }
                    verInfo.setCommands(commandsList);
                }
                review.setVerification(verInfo);
            }

            // turnId가 없으면 의미 있는 review가 아님 → null로 무시
            if (review.getTurnId() == null) {
                return null;
            }
            return review;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * files[] 원소 하나를 TurnFileChange로 파싱. legacy 필드와 구조화 필드를 모두 채운다.
     */
    @SuppressWarnings("unchecked")
    static TurnFileChange parseFile(Map<String, Object> map) {
        TurnFileChange file = new TurnFileChange();
        file.setPath(getString(map, "path"));
        file.setOperation(getString(map, "operation"));
        file.setAdditions(getInt(map, "additions"));
        file.setDeletions(getInt(map, "deletions"));
        file.setDiffText(getString(map, "diffText"));
        file.setConflictReason(getString(map, "conflictReason"));
        file.setOriginalContent(getString(map, "originalContent"));
        file.setOriginalTruncated(getBool(map, "originalTruncated"));
        file.setAfterContent(getString(map, "afterContent"));
        file.setAfterHash(getString(map, "afterHash"));
        file.setAfterTruncated(getBool(map, "afterTruncated"));
        file.setDiffId(getString(map, "diffId"));
        Object openable = map.get("openable");
        if (openable instanceof Boolean) {
            file.setOpenable((Boolean) openable);
        } else if (openable != null) {
            file.setOpenable(Boolean.parseBoolean(openable.toString()));
        } else {
            // 기본값: 명시 안 됐으면 열 수 있다고 가정 (text file 가정)
            file.setOpenable(true);
        }

        // ── 구조화 리뷰 페이로드 (없으면 legacy 경로 폴백) ──
        Object baseVersionObj = map.get("baseVersion");
        if (baseVersionObj instanceof Map) {
            Map<String, Object> bv = (Map<String, Object>) baseVersionObj;
            TurnFileChange.BaseVersion baseVersion = new TurnFileChange.BaseVersion();
            baseVersion.setHash(getString(bv, "hash"));
            baseVersion.setEncoding(getString(bv, "encoding"));
            baseVersion.setEol(getString(bv, "eol"));
            file.setBaseVersion(baseVersion);
        }

        // baseline / modified: 전문(String) 또는 ref 마커({ref: sha256}) 두 형태를 받는다.
        Object baseline = map.get("baseline");
        if (baseline instanceof String) {
            file.setBaselineText((String) baseline);
        } else if (baseline instanceof Map) {
            file.setBaselineRef(getString((Map<String, Object>) baseline, "ref"));
        }
        Object modified = map.get("modified");
        if (modified instanceof String) {
            file.setModifiedText((String) modified);
        } else if (modified instanceof Map) {
            file.setModifiedRef(getString((Map<String, Object>) modified, "ref"));
        }

        Object blocksObj = map.get("changeBlocks");
        if (blocksObj instanceof List) {
            List<TurnChangeBlock> blocks = new ArrayList<>();
            for (Object bObj : (List<Object>) blocksObj) {
                if (!(bObj instanceof Map)) continue;
                Map<String, Object> b = (Map<String, Object>) bObj;
                TurnChangeBlock block = new TurnChangeBlock();
                block.setKind(getString(b, "kind"));
                Object oldRange = b.get("oldRange");
                if (oldRange instanceof Map) {
                    block.setOldStartLine(getInt((Map<String, Object>) oldRange, "startLine"));
                    block.setOldEndLine(getInt((Map<String, Object>) oldRange, "endLine"));
                }
                Object newRange = b.get("newRange");
                if (newRange instanceof Map) {
                    block.setNewStartLine(getInt((Map<String, Object>) newRange, "startLine"));
                    block.setNewEndLine(getInt((Map<String, Object>) newRange, "endLine"));
                }
                block.setDeletedText(getString(b, "deletedText"));
                blocks.add(block);
            }
            if (!blocks.isEmpty()) {
                file.setChangeBlocks(blocks);
            }
        }
        return file;
    }

    // ──────────────────────────────────────────────
    //  유틸
    // ──────────────────────────────────────────────

    private static String getString(Map<String, Object> map, String key) {
        Object val = map.get(key);
        return val != null ? String.valueOf(val) : null;
    }

    private static int getInt(Map<String, Object> map, String key) {
        Object val = map.get(key);
        if (val instanceof Number) {
            return ((Number) val).intValue();
        }
        if (val instanceof String) {
            try {
                return Integer.parseInt((String) val);
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        return 0;
    }

    private static boolean getBool(Map<String, Object> map, String key) {
        Object val = map.get(key);
        if (val instanceof Boolean) {
            return (Boolean) val;
        }
        return val != null && Boolean.parseBoolean(val.toString());
    }
}
