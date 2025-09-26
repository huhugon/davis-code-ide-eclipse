package com.skax.davis.util;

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
 * 프로젝트 변경사항을 실시간으로 감지하는 리스너
 */
public class ProjectChangeListener implements IResourceChangeListener {

    private static final Logger logger = LoggerFactory.getLogger(ProjectChangeListener.class);

    private static ProjectChangeListener instance;
    private boolean isListening = false;

    public interface ProjectChangeCallback {
        void onProjectOpened(IProject project);
        void onProjectClosed(IProject project);
        void onProjectAdded(IProject project);
        void onProjectRemoved(IProject project);
        void onProjectRenamed(IProject oldProject, IProject newProject);
        void onProjectDescriptionChanged(IProject project);
        void onProjectContentChanged(IProject project);
    }

    private ProjectChangeCallback callback;

    private ProjectChangeListener() {}

    public static ProjectChangeListener getInstance() {
        if (instance == null) {
            instance = new ProjectChangeListener();
        }
        return instance;
    }

    /**
     * 프로젝트 변경 감지 시작
     */
    public void startListening(ProjectChangeCallback callback) {
        if (!isListening) {
            this.callback = callback;
            ResourcesPlugin.getWorkspace().addResourceChangeListener(
                this,
                IResourceChangeEvent.POST_CHANGE |
                IResourceChangeEvent.PRE_DELETE |
                IResourceChangeEvent.POST_BUILD
            );
            isListening = true;
            logger.debug("ProjectChangeListener started");
        }
    }

    /**
     * 프로젝트 변경 감지 중지
     */
    public void stopListening() {
        if (isListening) {
            ResourcesPlugin.getWorkspace().removeResourceChangeListener(this);
            this.callback = null;
            isListening = false;
            logger.debug("ProjectChangeListener stopped");
        }
    }

    @Override
    public void resourceChanged(IResourceChangeEvent event) {
        if (callback == null) return;

        try {
            switch (event.getType()) {
                case IResourceChangeEvent.POST_CHANGE:
                    handlePostChange(event);
                    break;

                case IResourceChangeEvent.PRE_DELETE:
                    handlePreDelete(event);
                    break;

                case IResourceChangeEvent.POST_BUILD:
                    handlePostBuild(event);
                    break;
            }
        } catch (CoreException e) {
            e.printStackTrace();
        }
    }

    private void handlePostChange(IResourceChangeEvent event) throws CoreException {
        IResourceDelta delta = event.getDelta();
        if (delta != null) {
            delta.accept(new ProjectDeltaVisitor());
        }
    }

    private void handlePreDelete(IResourceChangeEvent event) {
        IResource resource = event.getResource();
        if (resource instanceof IProject) {
            IProject project = (IProject) resource;
            logger.debug("Project will be deleted: " + project.getName());
            if (callback != null) {
                callback.onProjectRemoved(project);
            }
        }
    }

    private void handlePostBuild(IResourceChangeEvent event) {
        // 빌드 후 처리가 필요한 경우
    }

    /**
     * 리소스 델타를 순회하며 프로젝트 변경사항 감지
     */
    private class ProjectDeltaVisitor implements IResourceDeltaVisitor {
        @Override
        public boolean visit(IResourceDelta delta) throws CoreException {
            IResource resource = delta.getResource();

            // 프로젝트 레벨 변경사항만 처리
            if (resource instanceof IProject) {
                IProject project = (IProject) resource;
                handleProjectDelta(project, delta);
                return true; // 하위 리소스도 방문
            }

            // 프로젝트 하위 리소스 변경 (내용 변경)
            if (resource.getType() != IResource.ROOT) {
                IProject project = resource.getProject();
                if (project != null && project.exists()) {
                    // 프로젝트 내용 변경 알림 (너무 빈번할 수 있으므로 필요시만)
                    // callback.onProjectContentChanged(project);
                }
            }

            return true;
        }

        private void handleProjectDelta(IProject project, IResourceDelta delta) {
            int kind = delta.getKind();
            int flags = delta.getFlags();

            switch (kind) {
                case IResourceDelta.ADDED:
                    logger.debug("Project added: " + project.getName());
                    if (callback != null) {
                        callback.onProjectAdded(project);
                    }
                    break;

                case IResourceDelta.REMOVED:
                    logger.debug("Project removed: " + project.getName());
                    if (callback != null) {
                        callback.onProjectRemoved(project);
                    }
                    break;

                case IResourceDelta.CHANGED:
                    handleProjectChanged(project, flags);
                    break;
            }
        }

        private void handleProjectChanged(IProject project, int flags) {
            if ((flags & IResourceDelta.OPEN) != 0) {
                if (project.isOpen()) {
                    logger.debug("Project opened: " + project.getName());
                    if (callback != null) {
                        callback.onProjectOpened(project);
                    }
                } else {
                    logger.debug("Project closed: " + project.getName());
                    if (callback != null) {
                        callback.onProjectClosed(project);
                    }
                }
            }

            if ((flags & IResourceDelta.DESCRIPTION) != 0) {
                logger.debug("Project description changed: " + project.getName());
                if (callback != null) {
                    callback.onProjectDescriptionChanged(project);
                }
            }

            if ((flags & IResourceDelta.MOVED_FROM) != 0) {
                logger.debug("Project moved/renamed from: " + project.getName());
                // 이전 이름 정보는 delta.getMovedFromPath()로 가져올 수 있음
                if (callback != null) {
                    // callback.onProjectRenamed(oldProject, project); // 구현 필요
                }
            }

            if ((flags & IResourceDelta.MOVED_TO) != 0) {
                logger.debug("Project moved/renamed to: " + project.getName());
            }

            // 기타 변경사항
            if ((flags & IResourceDelta.CONTENT) != 0) {
                logger.debug("Project content changed: " + project.getName());
                if (callback != null) {
                    callback.onProjectContentChanged(project);
                }
            }
        }
    }

    /**
     * 현재 리스닝 상태 확인
     */
    public boolean isListening() {
        return isListening;
    }

    /**
     * 콜백 변경
     */
    public void setCallback(ProjectChangeCallback callback) {
        this.callback = callback;
    }
}