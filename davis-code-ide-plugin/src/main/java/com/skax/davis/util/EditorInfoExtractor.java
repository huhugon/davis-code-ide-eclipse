package com.skax.davis.util;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import com.skax.davis.ui.chat.model.ChatTargetResourceItem;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 현재 에디터 상태 정보를 추출하는 유틸리티.
 *
 * <p>포커스된 에디터의 파일·선택 영역은 대화에 싣지 않는다. 대화에 들어가는 파일은
 * 사용자가 직접 첨부한 것({@link ContextFile})뿐이다. 포커스된 파일은 자동 컨텍스트에서도 뺀다.</p>
 */
public class EditorInfoExtractor {

    private static final Logger logger = LoggerFactory.getLogger(EditorInfoExtractor.class);

    /**
     * 줄 범위(1부터, 양 끝 포함). 필드 이름은 런타임 프로토콜(Selection)을 따라 offset 이지만 값은 줄 번호다.
     */
    public static class Selection {
        public int start_offset;
        public int end_offset;

        public Selection(int startOffset, int endOffset) {
            this.start_offset = startOffset;
            this.end_offset = endOffset;
        }

        @Override
        public String toString() {
            return "Selection{start_offset=" + start_offset + ", end_offset=" + end_offset + "}";
        }
    }

    public static class OpenEditor {
        public String filePath;

        public OpenEditor(String filePath) {
            this.filePath = filePath;
        }

        @Override
        public String toString() {
            return "OpenEditor{filePath='" + filePath + "'}";
        }
    }

    public static class ContextFile {
        public String filePath;
        public String type;  // "file" or "dir"
        /** 사용자가 고른 줄 범위. 없으면 null. */
        public Selection selection;

        public ContextFile(String filePath, String type) {
            this(filePath, type, null);
        }

        public ContextFile(String filePath, String type, Selection selection) {
            this.filePath = filePath;
            this.type = type != null ? type : "file";
            this.selection = selection;
        }

        /** 사용자가 직접 첨부한 리소스를 요청에 실을 항목으로 바꾼다. 선택 줄 범위가 있으면 함께 싣는다. */
        public static ContextFile fromResource(ChatTargetResourceItem resource) {
            String type = resource.getType() == ChatTargetResourceItem.ResourceType.FILE ? "file" : "dir";
            Selection selection = resource.hasSelection()
                ? new Selection(resource.getSelectionStart(), resource.getSelectionEnd())
                : null;
            return new ContextFile(resource.getAbsolutePath(), type, selection);
        }

        @Override
        public String toString() {
            return "ContextFile{filePath='" + filePath + "', type='" + type + "', selection=" + selection + "}";
        }
    }

    public static class EditorInfo {
        /**
         * 포커스된 에디터가 속한 프로젝트. 프로젝트 이름 힌트와 자동 컨텍스트·코드 블록 실행의 대상 프로젝트를
         * 정하는 데만 쓰고, 요청에 싣지 않는다.
         */
        public IProject focusedEditorProject;
        /**
         * 포커스된 에디터의 파일 경로. 요청에 싣지 않고, 자동 컨텍스트에서 이 파일을 빼는 데만 쓴다.
         */
        public String focusedEditorFilePath;
        public List<OpenEditor> openEditors;
        public List<ContextFile> contextFiles;
        public List<ContextFile> autoContext;
        public String activeProject;
        public List<String> openProjects;
        /**
         * Diff Engine V2 (DC-603): chat request 시점에 저장되지 않은
         * editor buffer를 가진 파일들의 절대 경로 목록.
         *
         * <p>Runtime은 이 목록에 포함된 경로의 디스크 write를 거부한다.
         * 빈 리스트는 "dirty 파일 없음"을 명시적으로 의미한다.
         * rpc-contract §3.4 참조.</p>
         */
        public List<String> dirtyFiles;

        public EditorInfo() {
            this.openEditors = new ArrayList<>();
            this.contextFiles = new ArrayList<>();
            this.autoContext = new ArrayList<>();
            this.openProjects = new ArrayList<>();
            this.dirtyFiles = new ArrayList<>();
        }

        /**
         * 자동 컨텍스트에서 뺄 파일 경로: 사용자가 직접 첨부한 파일과 포커스된 에디터의 파일.
         */
        public List<String> autoContextExcludePaths() {
            List<String> paths = new ArrayList<>();
            if (contextFiles != null) {
                for (ContextFile cf : contextFiles) {
                    paths.add(cf.filePath);
                }
            }
            if (focusedEditorFilePath != null && !focusedEditorFilePath.isEmpty()) {
                paths.add(focusedEditorFilePath);
            }
            return paths;
        }

        @Override
        public String toString() {
            return "EditorInfo{" +
                "focusedEditorProject=" + (focusedEditorProject != null ? focusedEditorProject.getName() : "null") +
                ", openEditors=" + openEditors +
                ", autoContext=" + autoContext +
                ", activeProject='" + activeProject + '\'' +
                ", openProjects=" + openProjects +
                ", dirtyFiles=" + dirtyFiles +
                '}';
        }
    }

    /**
     * 현재 에디터의 정보를 추출
     */
    public static EditorInfo extractEditorInfo() {
        EditorInfo info = new EditorInfo();

        try {
            IWorkbenchWindow activeWindow = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            if (activeWindow == null) {
                return info;
            }

            IWorkbenchPage activePage = activeWindow.getActivePage();
            if (activePage == null) {
                return info;
            }

            // 포커스된 에디터의 프로젝트와 파일 경로만 구한다 — 선택 영역은 읽지 않고, 요청에 싣지 않는다.
            IEditorPart activeEditor = activePage.getActiveEditor();
            if (activeEditor != null && activeEditor.getEditorInput() instanceof IFileEditorInput) {
                IFile file = ((IFileEditorInput) activeEditor.getEditorInput()).getFile();
                if (file != null && file.getLocation() != null) {
                    info.focusedEditorFilePath = file.getLocation().toOSString().replace('\\', '/');
                    if (file.getProject() != null) {
                        info.focusedEditorProject = file.getProject();
                        // activeProject도 함께 설정
                        info.activeProject = file.getProject().getName();
                    }
                }
            }

            // 모든 열린 에디터의 파일 경로 추출
            //
            // DC-603: 같은 루프에서 isDirty()인 에디터의 절대 경로를 dirtyFiles에 누적한다.
            // restoreState=false로 호출해 closed editor를 강제로 깨우지 않으며,
            // open editor의 dirty 상태만 본다 (저장되지 않은 IDE 버퍼만 보호 대상).
            IEditorReference[] editorRefs = activePage.getEditorReferences();
            for (IEditorReference editorRef : editorRefs) {
                try {
                    IEditorPart editor = editorRef.getEditor(false);
                    OpenEditorSnapshot.collect(info, editorRef.getEditorInput(), editor != null && editor.isDirty());
                } catch (Exception e) {
                    // 개별 에디터 처리 실패 시 건너뛰기
                    logger.debug("Failed to process editor reference: " + e.getMessage());
                }
            }

            // Open projects 추출
            //extractOpenProjects(info);	// TODO spec제외. 막아둠. open의 의미가 명확해지면...

        } catch (Exception e) {
            logger.debug("Failed to extract editor info: " + e.getMessage());
        }

        return info;
    }

    /**
     * currentSelectedResource를 이용해 activeProject 설정하고 openProjects 추출
     * @param currentSelectedResource 현재 선택된 리소스
     */
    public static EditorInfo extractEditorInfoWithCurrentResource(org.eclipse.core.resources.IResource currentSelectedResource) {
        EditorInfo info = extractEditorInfo();

        try {
            // currentSelectedResource에서 activeProject 추출
            if (currentSelectedResource != null && currentSelectedResource.getProject() != null) {
                info.activeProject = currentSelectedResource.getProject().getName();
            }

        } catch (Exception e) {
            logger.debug("Failed to extract project info from currentSelectedResource: " + e.getMessage());
        }

        return info;
    }

    /**
     * 워크스페이스의 모든 열린 프로젝트 추출
     */
    private static void extractOpenProjects(EditorInfo info) {
        try {
            org.eclipse.core.resources.IProject[] projects =
                org.eclipse.core.resources.ResourcesPlugin.getWorkspace().getRoot().getProjects();

            for (org.eclipse.core.resources.IProject project : projects) {
                if (project.isOpen()) {
                    info.openProjects.add(project.getName());
                }
            }
        } catch (Exception e) {
            logger.debug("Failed to extract open projects: " + e.getMessage());
        }
    }

    /**
     * 간단한 테스트/디버그 출력
     */
    public static void printCurrentEditorInfo() {
        EditorInfo info = extractEditorInfo();
        logger.debug("=== Current Editor Info ===");
        logger.debug("Focused Editor Project: " + info.focusedEditorProject);
        logger.debug("Open Editors (" + info.openEditors.size() + "):");
        for (int i = 0; i < info.openEditors.size(); i++) {
            logger.debug("  " + (i + 1) + ". " + info.openEditors.get(i));
        }
        logger.debug("Active Project: " + info.activeProject);
        logger.debug("Open Projects (" + info.openProjects.size() + "):");
        for (int i = 0; i < info.openProjects.size(); i++) {
            logger.debug("  " + (i + 1) + ". " + info.openProjects.get(i));
        }
        logger.debug("===========================");
    }
}