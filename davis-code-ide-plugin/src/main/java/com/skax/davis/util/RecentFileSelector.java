package com.skax.davis.util;

import java.util.ArrayList;
import java.util.List;

/**
 * 최근 수정 파일 목록에서 자동 컨텍스트에 실을 파일을 고르는 순수 로직.
 * 플랫폼(워크스페이스·로거)에 기대지 않아 단위 시험할 수 있다.
 */
final class RecentFileSelector {

    private RecentFileSelector() {
    }

    /**
     * @param newestFirst  최신 순 파일 경로
     * @param projectPath  프로젝트 범위 제한 경로 (null이면 모든 프로젝트)
     * @param excludePaths 제외할 파일 경로 (직접 첨부한 파일, 포커스된 에디터의 파일). null 허용
     * @param max          최대 개수 — 제외한 뒤 남은 파일로 채운다
     */
    static List<String> select(List<String> newestFirst, String projectPath, List<String> excludePaths, int max) {
        List<String> result = new ArrayList<>();
        for (String filePath : newestFirst) {
            if (result.size() >= max) {
                break;
            }

            // 프로젝트 범위 제한
            if (projectPath != null && !filePath.startsWith(projectPath)) {
                continue;
            }

            // 이미 포함된 파일 제외
            if (excludePaths != null && excludePaths.contains(filePath)) {
                continue;
            }

            result.add(filePath);
        }
        return result;
    }
}
