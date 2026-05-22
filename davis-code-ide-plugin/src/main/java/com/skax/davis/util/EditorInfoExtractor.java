package com.skax.davis.util;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.texteditor.ITextEditor;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 현재 에디터 상태 정보를 추출하는 유틸리티
 */
public class EditorInfoExtractor {

    private static final Logger logger = LoggerFactory.getLogger(EditorInfoExtractor.class);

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

    public static class ActiveEditor {
        public String filePath;
        public Selection selection;
        public IProject project;

        @Override
        public String toString() {
            String projectName = project != null ? project.getName() : "null";
            return "ActiveEditor{filePath='" + filePath + "', selection=" + selection + ", project='" + projectName + "'}";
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

        public ContextFile(String filePath, String type) {
            this.filePath = filePath;
            this.type = type != null ? type : "file";
        }

        @Override
        public String toString() {
            return "ContextFile{filePath='" + filePath + "', type='" + type + "'}";
        }
    }

    public static class EditorInfo {
        public ActiveEditor activeEditor;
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

        @Override
        public String toString() {
            return "EditorInfo{" +
                "activeEditor=" + activeEditor +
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

            // 현재 활성 에디터 정보 추출
            IEditorPart activeEditor = activePage.getActiveEditor();
            if (activeEditor != null && activeEditor.getEditorInput() instanceof IFileEditorInput) {
                IFileEditorInput input = (IFileEditorInput) activeEditor.getEditorInput();
                IFile file = input.getFile();
                if (file != null && file.getLocation() != null) {
                    info.activeEditor = new ActiveEditor();
                    info.activeEditor.filePath = file.getLocation().toOSString().replace('\\', '/');

                    // 프로젝트 정보 설정
                    if (file.getProject() != null) {
                        info.activeEditor.project = file.getProject();
                        // activeProject도 함께 설정
                        info.activeProject = file.getProject().getName();
                    }

                    // 텍스트 선택 정보 추출
                    if (activeEditor instanceof ITextEditor) {
                        ITextEditor textEditor = (ITextEditor) activeEditor;
                        ISelectionProvider selectionProvider = textEditor.getSelectionProvider();
                        if (selectionProvider != null && selectionProvider.getSelection() instanceof ITextSelection) {
                            ITextSelection textSelection = (ITextSelection) selectionProvider.getSelection();

                            // 실제 선택이 있을 때만 Selection 객체 생성
                            if (textSelection.getLength() > 0) {
                                info.activeEditor.selection = new Selection(
                                    textSelection.getStartLine()+1,
                                    textSelection.getEndLine()+1
                                );
                            }
                        }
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
                    if (editorRef.getEditorInput() instanceof IFileEditorInput) {
                        IFileEditorInput input = (IFileEditorInput) editorRef.getEditorInput();
                        IFile file = input.getFile();
                        if (file != null && file.getLocation() != null) {
                            String filePath = file.getLocation().toOSString().replace('\\', '/');
                            info.openEditors.add(new OpenEditor(filePath));

                            // V2 dirty editor guard용 dirtyFiles 수집.
                            // isDirty 호출 시 editor가 깨어날 수 있으므로 false로 lookup
                            // (이미 활성화된 editor만 체크 — closed restorable editor는 dirty일 수 없음).
                            try {
                                IEditorPart editor = editorRef.getEditor(false);
                                if (editor != null && editor.isDirty()) {
                                    info.dirtyFiles.add(filePath);
                                }
                            } catch (Exception ignore) {
                                // dirty 판정 실패 — 보수적으로 무시 (false negative 허용)
                            }
                        }
                    }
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
     * @param activeEditorEnabled activeEditor 기능 활성화 여부
     */
    public static EditorInfo extractEditorInfoWithCurrentResource(org.eclipse.core.resources.IResource currentSelectedResource, boolean activeEditorEnabled) {
        EditorInfo info = extractEditorInfo();

        try {
            // activeEditorEnabled가 false이면 activeEditor 정보 제거
            if (!activeEditorEnabled) {
                logger.debug("activeEditorEnabled is false, removing activeEditor info");
                info.activeEditor = null;
            }

            // currentSelectedResource에서 activeProject 추출 (activeEditor와 독립적)
            if (currentSelectedResource != null && currentSelectedResource.getProject() != null) {
                info.activeProject = currentSelectedResource.getProject().getName();
            }

        } catch (Exception e) {
            logger.debug("Failed to extract project info from currentSelectedResource: " + e.getMessage());
        }

        return info;
    }

    /**
     * currentSelectedResource를 이용해 activeProject 설정하고 openProjects 추출 (하위 호환용)
     * @deprecated Use {@link #extractEditorInfoWithCurrentResource(IResource, boolean)} instead
     */
    @Deprecated
    public static EditorInfo extractEditorInfoWithCurrentResource(org.eclipse.core.resources.IResource currentSelectedResource) {
        return extractEditorInfoWithCurrentResource(currentSelectedResource, currentSelectedResource != null);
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
        logger.debug("Active Editor: " + info.activeEditor);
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