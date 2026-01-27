package com.skax.davis.util;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceChangeEvent;
import org.eclipse.core.resources.IResourceChangeListener;
import org.eclipse.core.resources.IResourceDelta;
import org.eclipse.core.resources.IResourceDeltaVisitor;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.jdt.core.ElementChangedEvent;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.IElementChangedListener;
import org.eclipse.jdt.core.IJavaElement;
import org.eclipse.jdt.core.IJavaElementDelta;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.JavaCore;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 프로젝트 세부 변경사항 (src 경로, classpath, build path 등) 감지
 */
public class ProjectDetailChangeListener implements IResourceChangeListener, IElementChangedListener {

    private static final Logger logger = LoggerFactory.getLogger(ProjectDetailChangeListener.class);

    private static ProjectDetailChangeListener instance;
    private boolean isListening = false;

    public interface ProjectDetailChangeCallback {
        // Classpath 변경 이벤트
        void onSourceFolderAdded(IProject project, String sourcePath);
        void onSourceFolderRemoved(IProject project, String sourcePath);
        void onSourceFolderChanged(IProject project, String oldPath, String newPath);
        void onOutputFolderChanged(IProject project, String oldPath, String newPath);
        void onLibraryAdded(IProject project, String libraryPath);
        void onLibraryRemoved(IProject project, String libraryPath);
        void onClasspathChanged(IProject project, IClasspathEntry[] oldEntries, IClasspathEntry[] newEntries);

        // Build path 변경 이벤트
        void onBuildPathChanged(IProject project);
        void onNatureAdded(IProject project, String natureId);
        void onNatureRemoved(IProject project, String natureId);

        // 파일 시스템 이벤트
        void onProjectFileChanged(IProject project, String fileName);
        void onFolderCreated(IProject project, String folderPath);
        void onFolderDeleted(IProject project, String folderPath);
    }

    private ProjectDetailChangeCallback callback;
    private Set<IProject> monitoredProjects = new HashSet<>();

    private ProjectDetailChangeListener() {}

    public static ProjectDetailChangeListener getInstance() {
        if (instance == null) {
            instance = new ProjectDetailChangeListener();
        }
        return instance;
    }

    /**
     * 모든 프로젝트 모니터링 시작
     */
    public void startListening(ProjectDetailChangeCallback callback) {
        if (!isListening) {
            this.callback = callback;

            // Resource 변경 리스너 등록
            ResourcesPlugin.getWorkspace().addResourceChangeListener(
                this,
                IResourceChangeEvent.POST_CHANGE |
                IResourceChangeEvent.PRE_BUILD |
                IResourceChangeEvent.POST_BUILD
            );

            // Java 모델 변경 리스너 등록
            JavaCore.addElementChangedListener(this, ElementChangedEvent.POST_CHANGE);

            isListening = true;
            logger.debug("ProjectDetailChangeListener started");
        }
    }

    /**
     * 특정 프로젝트만 모니터링
     */
    public void startListeningForProject(IProject project, ProjectDetailChangeCallback callback) {
        monitoredProjects.add(project);
        if (!isListening) {
            startListening(callback);
        }
    }

    /**
     * 모니터링 중지
     */
    public void stopListening() {
        if (isListening) {
            ResourcesPlugin.getWorkspace().removeResourceChangeListener(this);
            JavaCore.removeElementChangedListener(this);
            this.callback = null;
            this.monitoredProjects.clear();
            isListening = false;
            logger.debug("ProjectDetailChangeListener stopped");
        }
    }

    @Override
    public void resourceChanged(IResourceChangeEvent event) {
        if (callback == null) return;

        try {
            IResourceDelta delta = event.getDelta();
            if (delta != null) {
                delta.accept(new DetailedDeltaVisitor());
            }
        } catch (CoreException e) {
            e.printStackTrace();
        }
    }

    @Override
    public void elementChanged(ElementChangedEvent event) {
        if (callback == null) return;

        IJavaElementDelta delta = event.getDelta();
        if (delta != null) {
            processJavaElementDelta(delta);
        }
    }

    /**
     * Java 요소 델타 처리 (Classpath 변경 등)
     */
    private void processJavaElementDelta(IJavaElementDelta delta) {
        IJavaElement element = delta.getElement();

        // Java 프로젝트 레벨 변경
        if (element instanceof IJavaProject) {
            IJavaProject javaProject = (IJavaProject) element;
            IProject project = javaProject.getProject();

            // 모니터링 대상 프로젝트 체크
            if (!monitoredProjects.isEmpty() && !monitoredProjects.contains(project)) {
                return;
            }

            // Classpath 변경 감지 (Output location 변경도 포함)
            if ((delta.getFlags() & IJavaElementDelta.F_CLASSPATH_CHANGED) != 0) {
                logger.debug("📚 CLASSPATH CHANGED: " + project.getName());
                handleClasspathChange(javaProject);

                // Classpath 변경은 output location 변경도 포함할 수 있음
                if (callback != null) {
                    callback.onBuildPathChanged(project);
                }
            }

            // Source attachment 변경 감지
            if ((delta.getFlags() & IJavaElementDelta.F_SOURCEATTACHED) != 0 ||
                (delta.getFlags() & IJavaElementDelta.F_SOURCEDETACHED) != 0) {
                logger.debug("📎 SOURCE ATTACHMENT CHANGED: " + project.getName());
            }

            // Children 변경 감지 (build path 관련 변경 포함)
            if ((delta.getFlags() & IJavaElementDelta.F_CHILDREN) != 0) {
                // 자식 요소 변경 시 output location 변경 가능성 체크
                //checkOutputLocationChange(javaProject);
            }
        }

        // 자식 델타 처리
        IJavaElementDelta[] children = delta.getAffectedChildren();
        for (IJavaElementDelta child : children) {
            processJavaElementDelta(child);
        }
    }

    /**
     * Output location 변경 체크
     */
    private void checkOutputLocationChange(IJavaProject javaProject) {
        try {
            IProject project = javaProject.getProject();

            // 프로젝트가 이미 삭제되었는지 체크
            if (!project.exists() || !project.isOpen()) {
                return;
            }

            IPath outputLocation = javaProject.getOutputLocation();

            if (outputLocation != null) {
                String outputPath = outputLocation.removeFirstSegments(1).toString();
                logger.debug("📁 OUTPUT LOCATION: " + outputPath + " for " + project.getName());

                // 실제 변경 여부는 이전 값과 비교해야 하지만,
                // 여기서는 단순히 콜백을 호출
                if (callback != null) {
                    callback.onOutputFolderChanged(project, null, outputPath);
                }
            }
        } catch (Exception e) {
            // 에러 무시 - output location을 가져올 수 없는 경우
        }
    }

    /**
     * Classpath 변경 처리
     */
    private void handleClasspathChange(IJavaProject javaProject) {
        try {
            IProject project = javaProject.getProject();

            // 프로젝트가 이미 삭제되었는지 체크
            if (!project.exists() || !project.isOpen()) {
                logger.debug("Project already deleted or closed: " + project.getName());
                return;
            }

            IClasspathEntry[] entries = javaProject.getRawClasspath();

            logger.debug("Classpath entries for " + project.getName() + ":");

            for (IClasspathEntry entry : entries) {
                switch (entry.getEntryKind()) {
                    case IClasspathEntry.CPE_SOURCE:
                        String sourcePath = entry.getPath().removeFirstSegments(1).toString();
                        logger.debug("  - Source: " + sourcePath);
                        break;

                    case IClasspathEntry.CPE_LIBRARY:
                        String libPath = entry.getPath().toString();
                        logger.debug("  - Library: " + libPath);
                        break;

                    case IClasspathEntry.CPE_PROJECT:
                        logger.debug("  - Project ref: " + entry.getPath());
                        break;

                    case IClasspathEntry.CPE_VARIABLE:
                        logger.debug("  - Variable: " + entry.getPath());
                        break;

                    case IClasspathEntry.CPE_CONTAINER:
                        logger.debug("  - Container: " + entry.getPath());
                        break;
                }
            }

            if (callback != null) {
                callback.onClasspathChanged(project, null, entries);
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * 리소스 델타 방문자 - 세부 변경사항 감지
     */
    private class DetailedDeltaVisitor implements IResourceDeltaVisitor {
        @Override
        public boolean visit(IResourceDelta delta) throws CoreException {
            IResource resource = delta.getResource();

            // 리소스가 null인 경우 처리
            if (resource == null) {
                return false;
            }

            IProject project = resource.getProject();

            // 모니터링 대상 체크
            if (project != null && !monitoredProjects.isEmpty() && !monitoredProjects.contains(project)) {
                return false;
            }

            // .classpath 파일 변경 감지
            if (resource instanceof IFile && resource.getName().equals(".classpath")) {
                logger.debug("⚙️ .CLASSPATH FILE CHANGED: " + project.getName());
                handleClasspathFileChange(project);
                return false;
            }

            // .project 파일 변경 감지 (Nature 변경 등)
            if (resource instanceof IFile && resource.getName().equals(".project")) {
                logger.debug("⚙️ .PROJECT FILE CHANGED: " + project.getName());
                handleProjectFileChange(project);
                return false;
            }

            // build.properties 파일 변경 감지
            if (resource instanceof IFile && resource.getName().equals("build.properties")) {
                logger.debug("🔧 BUILD.PROPERTIES CHANGED: " + project.getName());
                if (callback != null) {
                    callback.onProjectFileChanged(project, "build.properties");
                }
                return false;
            }

            /*
            // 폴더 생성/삭제 감지
            if (resource instanceof IFolder) {
                IFolder folder = (IFolder) resource;
                handleFolderChange(project, folder, delta.getKind());
                return true; // 하위 리소스도 방문
            }
            */

            /*
            // 프로젝트 레벨 변경
            if (resource instanceof IProject) {
                handleProjectLevelChange((IProject) resource, delta);
                return true; // 하위 리소스도 방문
            }
            */

            return true;
        }

        private void handleClasspathFileChange(IProject project) {
            try {
                // 프로젝트 존재 여부 체크 - hasNature 호출 전에 반드시 체크
                if (project == null || !project.exists()) {
                    return;
                }

                // isOpen() 체크도 exists() 체크 후에 수행
                if (!project.isOpen()) {
                    return;
                }

                if (project.hasNature(JavaCore.NATURE_ID)) {
                    IJavaProject javaProject = JavaCore.create(project);
                    handleClasspathChange(javaProject);
                }

                if (callback != null) {
                    callback.onProjectFileChanged(project, ".classpath");
                }
            } catch (CoreException e) {
                // Nature 체크 시 발생하는 예외 무시
                logger.debug("Cannot access project nature: " + project.getName());
            } catch (Exception e) {
                // 기타 예외 처리
                logger.debug("Error handling classpath change: " + e.getMessage());
            }
        }

        private void handleProjectFileChange(IProject project) {
            try {
                // 프로젝트 null 체크와 존재 여부 체크
                if (project == null || !project.exists()) {
                    return;
                }

                // isOpen() 체크
                if (!project.isOpen()) {
                    return;
                }

                // Nature 변경 확인
                String[] natures = project.getDescription().getNatureIds();
                logger.debug("Project natures: " + Arrays.toString(natures));

                if (callback != null) {
                    callback.onProjectFileChanged(project, ".project");
                }
            } catch (CoreException e) {
                logger.debug("Cannot access project description: " + project.getName());
            } catch (Exception e) {
                logger.debug("Error handling project file change: " + e.getMessage());
            }
        }

        private void handleFolderChange(IProject project, IFolder folder, int changeKind) {
            if (project == null) return;

            // 프로젝트가 이미 삭제되었는지 체크
            if (!project.exists()) {
                return;
            }

            IPath folderPath = folder.getProjectRelativePath();
            String pathStr = folderPath.toString();

            switch (changeKind) {
                case IResourceDelta.ADDED:
                    logger.debug("📁➕ FOLDER CREATED: " + pathStr + " in " + project.getName());

                    // src 폴더 관련 체크
                    if (pathStr.contains("src") || pathStr.contains("source")) {
                        if (callback != null) {
                            callback.onFolderCreated(project, pathStr);
                            // 새 소스 폴더일 가능성 체크
                            checkIfSourceFolder(project, folder);
                        }
                    }
                    break;

                case IResourceDelta.REMOVED:
                    logger.debug("📁➖ FOLDER DELETED: " + pathStr + " in " + project.getName());
                    if (callback != null) {
                        callback.onFolderDeleted(project, pathStr);
                    }
                    break;

                case IResourceDelta.CHANGED:
                    // 폴더 내용 변경은 너무 빈번하므로 특별한 경우만 처리
                    break;
            }
        }

        private void checkIfSourceFolder(IProject project, IFolder folder) {
            try {
                // 프로젝트와 폴더 null 체크 및 존재 여부 체크
                if (project == null || !project.exists()) {
                    return;
                }

                if (!project.isOpen() || folder == null || !folder.exists()) {
                    return;
                }

                if (project.hasNature(JavaCore.NATURE_ID)) {
                    IJavaProject javaProject = JavaCore.create(project);
                    IClasspathEntry[] entries = javaProject.getRawClasspath();

                    for (IClasspathEntry entry : entries) {
                        if (entry.getEntryKind() == IClasspathEntry.CPE_SOURCE) {
                            IPath sourcePath = entry.getPath();
                            if (sourcePath.equals(folder.getFullPath())) {
                                logger.debug("✅ New SOURCE FOLDER detected: " + folder.getName());
                                if (callback != null) {
                                    callback.onSourceFolderAdded(project, folder.getProjectRelativePath().toString());
                                }
                            }
                        }
                    }
                }
            } catch (CoreException e) {
                // hasNature 호출 시 프로젝트가 삭제된 경우
                logger.debug("Cannot check source folder - project not accessible: " + project.getName());
            } catch (Exception e) {
                // 기타 예외
                logger.debug("Error checking source folder: " + e.getMessage());
            }
        }

        private void handleProjectLevelChange(IProject project, IResourceDelta delta) {
            // 프로젝트 null 체크 및 존재 여부 체크
            if (project == null || !project.exists()) {
                return;
            }

            int flags = delta.getFlags();

            // 프로젝트 설명 변경 (Nature, Build Spec 등)
            if ((flags & IResourceDelta.DESCRIPTION) != 0) {
                logger.debug("🔄 PROJECT DESCRIPTION CHANGED: " + project.getName());
                try {
                    if (project.isOpen()) {
                        String[] natures = project.getDescription().getNatureIds();
                        logger.debug("  Current natures: " + Arrays.toString(natures));
                    }
                } catch (CoreException e) {
                    logger.debug("Cannot access project description: " + project.getName());
                }
            }
        }
    }
}