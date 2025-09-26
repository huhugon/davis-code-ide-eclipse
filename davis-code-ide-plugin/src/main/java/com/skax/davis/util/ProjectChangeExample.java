package com.skax.davis.util;

import org.eclipse.core.resources.IProject;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.IWorkbenchWindowActionDelegate;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 프로젝트 변경 모니터링 사용 예제
 */
public class ProjectChangeExample implements IWorkbenchWindowActionDelegate {

    private static final Logger logger = LoggerFactory.getLogger(ProjectChangeExample.class);

    private ProjectChangeMonitor monitor;

    @Override
    public void init(IWorkbenchWindow window) {
        monitor = ProjectChangeMonitor.getInstance();
    }

    @Override
    public void run(IAction action) {
        // 모니터링 시작/중지 토글
        if (monitor.isMonitoring()) {
            monitor.stopMonitoring();
            logger.debug("Project monitoring stopped");
        } else {
            monitor.startMonitoring();
            logger.debug("Project monitoring started");
        }
    }

    @Override
    public void selectionChanged(IAction action, ISelection selection) {
        // Not needed
    }

    @Override
    public void dispose() {
        if (monitor != null && monitor.isMonitoring()) {
            monitor.stopMonitoring();
        }
    }

    /**
     * 플러그인 시작 시 자동으로 모니터링을 시작하려면
     * StartUp 클래스에서 이 메소드를 호출
     */
    public static void initializeProjectMonitoring() {
        ProjectChangeMonitor monitor = ProjectChangeMonitor.getInstance();
        monitor.startMonitoring();
        logger.debug("Project monitoring initialized");
    }

    /**
     * 특정 이벤트만 처리하는 간단한 예제
     */
    public static void simpleExample() {
        ProjectChangeListener listener = ProjectChangeListener.getInstance();
        listener.startListening(new ProjectChangeListener.ProjectChangeCallback() {
            @Override
            public void onProjectOpened(IProject project) {
                logger.debug("Project opened: " + project.getName());
                // 필요한 처리 수행
            }

            @Override
            public void onProjectClosed(IProject project) {
                logger.debug("Project closed: " + project.getName());
                // 필요한 처리 수행
            }

            // 다른 이벤트들은 필요에 따라 구현
            @Override public void onProjectAdded(IProject project) {}
            @Override public void onProjectRemoved(IProject project) {}
            @Override public void onProjectRenamed(IProject oldProject, IProject newProject) {}
            @Override public void onProjectDescriptionChanged(IProject project) {}
            @Override public void onProjectContentChanged(IProject project) {}
        });
    }
}