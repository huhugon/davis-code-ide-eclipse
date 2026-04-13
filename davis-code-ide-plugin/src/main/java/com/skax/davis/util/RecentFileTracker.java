package com.skax.davis.util;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceChangeEvent;
import org.eclipse.core.resources.IResourceChangeListener;
import org.eclipse.core.resources.IResourceDelta;
import org.eclipse.core.resources.IResourceDeltaVisitor;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 최근 수정된 파일을 추적하는 트래커.
 * IResourceChangeListener를 사용하여 워크스페이스 내 파일 변경을 감지하고,
 * 최근 5분 이내에 수정된 파일 목록을 유지한다.
 */
public class RecentFileTracker implements IResourceChangeListener {

    private static final Logger logger = LoggerFactory.getLogger(RecentFileTracker.class);

    /** 최근 수정 파일 유지 시간 (5분) */
    private static final long RECENT_THRESHOLD_MS = 5 * 60 * 1000;

    /** 최대 추적 파일 수 */
    private static final int MAX_TRACKED_FILES = 20;

    /** 자동 컨텍스트에 포함할 최대 파일 수 */
    private static final int MAX_AUTO_CONTEXT_FILES = 10;

    /** 바이너리 파일 확장자 (제외 대상) */
    private static final Set<String> BINARY_EXTENSIONS = Set.of(
        "class", "jar", "war", "ear", "zip", "tar", "gz", "7z",
        "png", "jpg", "jpeg", "gif", "bmp", "ico", "svg", "webp",
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
        "exe", "dll", "so", "dylib", "o", "obj",
        "woff", "woff2", "ttf", "eot",
        "mp3", "mp4", "avi", "mov", "wmv"
    );

    /** filePath -> timestamp (insertion-ordered) */
    private final LinkedHashMap<String, Long> recentFiles = new LinkedHashMap<>();

    private static RecentFileTracker instance;
    private boolean registered = false;

    private RecentFileTracker() {
    }

    public static synchronized RecentFileTracker getInstance() {
        if (instance == null) {
            instance = new RecentFileTracker();
        }
        return instance;
    }

    /**
     * 리스너 등록 (플러그인 시작 시 호출)
     */
    public void start() {
        if (!registered) {
            ResourcesPlugin.getWorkspace().addResourceChangeListener(this, IResourceChangeEvent.POST_CHANGE);
            registered = true;
            logger.debug("RecentFileTracker started");
        }
    }

    /**
     * 리스너 해제 (플러그인 종료 시 호출)
     */
    public void stop() {
        if (registered) {
            try {
                ResourcesPlugin.getWorkspace().removeResourceChangeListener(this);
            } catch (Exception e) {
                // workspace가 이미 닫혀 있을 수 있음
            }
            registered = false;
            logger.debug("RecentFileTracker stopped");
        }
    }

    @Override
    public void resourceChanged(IResourceChangeEvent event) {
        if (event.getDelta() == null) {
            return;
        }

        try {
            event.getDelta().accept(new IResourceDeltaVisitor() {
                @Override
                public boolean visit(IResourceDelta delta) throws CoreException {
                    IResource resource = delta.getResource();

                    // 파일만 처리 (폴더/프로젝트 제외)
                    if (resource.getType() != IResource.FILE) {
                        return true; // 하위 탐색 계속
                    }

                    // 변경 또는 추가된 파일만 (삭제 제외)
                    int kind = delta.getKind();
                    if (kind != IResourceDelta.CHANGED && kind != IResourceDelta.ADDED) {
                        return false;
                    }

                    // CONTENT 변경만 추적 (마커 변경 등 무시)
                    if (kind == IResourceDelta.CHANGED && (delta.getFlags() & IResourceDelta.CONTENT) == 0) {
                        return false;
                    }

                    IFile file = (IFile) resource;
                    if (file.getLocation() == null) {
                        return false;
                    }

                    // 바이너리 파일 제외
                    String extension = file.getFileExtension();
                    if (extension != null && BINARY_EXTENSIONS.contains(extension.toLowerCase())) {
                        return false;
                    }

                    // 숨겨진 리소스 제외 (.settings, .project 등)
                    if (resource.getName().startsWith(".")) {
                        return false;
                    }

                    // 빌드 출력 디렉토리 제외
                    String path = file.getFullPath().toString();
                    if (path.contains("/bin/") || path.contains("/target/") || path.contains("/build/") || path.contains("/node_modules/")) {
                        return false;
                    }

                    String filePath = file.getLocation().toOSString().replace('\\', '/');
                    trackFile(filePath);

                    return false;
                }
            });
        } catch (CoreException e) {
            logger.debug("Error processing resource change: " + e.getMessage());
        }
    }

    /**
     * 파일을 최근 수정 목록에 추가
     */
    private synchronized void trackFile(String filePath) {
        // 이미 존재하면 제거 후 다시 추가 (순서 갱신)
        recentFiles.remove(filePath);
        recentFiles.put(filePath, System.currentTimeMillis());

        // 최대 추적 수 초과 시 가장 오래된 항목 제거
        while (recentFiles.size() > MAX_TRACKED_FILES) {
            Iterator<String> it = recentFiles.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
    }

    /**
     * 최근 수정된 파일 목록 반환 (최대 MAX_AUTO_CONTEXT_FILES개).
     * 특정 프로젝트 범위로 제한하고, 이미 contextFiles에 포함된 파일은 제외한다.
     *
     * @param activeProject 활성 프로젝트 (null이면 모든 프로젝트)
     * @param excludePaths 제외할 파일 경로 목록 (이미 수동으로 추가된 contextFiles)
     * @return 최근 수정된 파일 경로 목록
     */
    public synchronized List<String> getRecentFiles(IProject activeProject, List<String> excludePaths) {
        long now = System.currentTimeMillis();
        long threshold = now - RECENT_THRESHOLD_MS;

        // 만료된 항목 제거
        recentFiles.entrySet().removeIf(entry -> entry.getValue() < threshold);

        String projectPath = null;
        if (activeProject != null && activeProject.getLocation() != null) {
            projectPath = activeProject.getLocation().toOSString().replace('\\', '/');
        }

        List<String> result = new ArrayList<>();
        // 최신 순으로 반환하기 위해 역순으로 순회
        List<Map.Entry<String, Long>> entries = new ArrayList<>(recentFiles.entrySet());
        for (int i = entries.size() - 1; i >= 0 && result.size() < MAX_AUTO_CONTEXT_FILES; i--) {
            String filePath = entries.get(i).getKey();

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

    /**
     * 최근 수정된 파일 목록 반환 (프로젝트 제한 없음)
     */
    public List<String> getRecentFiles() {
        return getRecentFiles(null, null);
    }
}
