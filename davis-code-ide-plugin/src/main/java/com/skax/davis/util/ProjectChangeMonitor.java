package com.skax.davis.util;

import org.eclipse.core.resources.IProject;
import org.eclipse.jdt.core.ElementChangedEvent;
import org.eclipse.jdt.core.IElementChangedListener;
import org.eclipse.jdt.core.IJavaElementDelta;
import org.eclipse.jdt.core.JavaCore;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 프로젝트 변경사항 모니터링
 * Observer 패턴을 사용하여 여러 WebSocketManager에게 이벤트 전파
 */
public class ProjectChangeMonitor {

    private static final Logger logger = LoggerFactory.getLogger(ProjectChangeMonitor.class);

    /**
     * 프로젝트 변경 이벤트를 수신하는 리스너 인터페이스
     */
    public interface ProjectEventListener {
        void onProjectAdded(IProject project);
        void onProjectUpdated(IProject project);
        void onProjectRemoved(IProject project);
    }

    private ProjectChangeListener listener;
    private boolean isMonitoring = false;
    private ClasspathChangedListener classpathListener;

    // 프로젝트 이벤트를 구독하는 리스너들
    private java.util.Set<ProjectEventListener> projectEventListeners = java.util.concurrent.ConcurrentHashMap.newKeySet();

    // 중복 이벤트 방지를 위한 최근 처리된 프로젝트 추적
    private java.util.Set<String> recentlyProcessedProjects = java.util.concurrent.ConcurrentHashMap.newKeySet();

    // 공유 스케줄러 (이벤트마다 새로 생성하지 않고 재사용)
    private java.util.concurrent.ScheduledExecutorService sharedScheduler;


    public ProjectChangeMonitor() {
        this.listener = ProjectChangeListener.getInstance();
        this.classpathListener = new ClasspathChangedListener();
        // 공유 스케줄러 초기화 (단일 스레드로 가볍게 운영)
        this.sharedScheduler = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ProjectChangeMonitor-Scheduler");
            t.setDaemon(true); // 데몬 스레드로 설정하여 JVM 종료 방해 방지
            return t;
        });
    }

    /**
     * 프로젝트 이벤트 리스너 등록
     */
    public void addProjectEventListener(ProjectEventListener listener) {
        projectEventListeners.add(listener);
        logger.debug("ProjectEventListener registered. Total listeners: {}", projectEventListeners.size());
    }

    /**
     * 프로젝트 이벤트 리스너 해제
     */
    public void removeProjectEventListener(ProjectEventListener listener) {
        projectEventListeners.remove(listener);
        logger.debug("ProjectEventListener unregistered. Total listeners: {}", projectEventListeners.size());
    }

    /**
     * 모니터링 시작
     */
    public void startMonitoring() {
        if (!isMonitoring) {
            listener.startListening(new ProjectChangeCallbackImpl());

            // Java Element Change Listener 등록
            JavaCore.addElementChangedListener(classpathListener);

            isMonitoring = true;
            logger.debug("Project monitoring started (including classpath changes)");
        }
    }

    /**
     * 모니터링 중지
     */
    public void stopMonitoring() {
        if (isMonitoring) {
            listener.stopListening();

            // Java Element Change Listener 해제
            JavaCore.removeElementChangedListener(classpathListener);

            isMonitoring = false;
            logger.debug("Project monitoring stopped (including classpath changes)");
        }

        // 공유 스케줄러 정리
        if (sharedScheduler != null && !sharedScheduler.isShutdown()) {
            sharedScheduler.shutdown();
            try {
                // 최대 5초 대기 후 강제 종료
                if (!sharedScheduler.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)) {
                    sharedScheduler.shutdownNow();
                    logger.warn("Shared scheduler forcefully shut down");
                }
            } catch (InterruptedException e) {
                sharedScheduler.shutdownNow();
                Thread.currentThread().interrupt();
            }
            logger.debug("Shared scheduler stopped");
        }
    }

    /**
     * 프로젝트 변경 콜백 구현
     */
    private class ProjectChangeCallbackImpl implements ProjectChangeListener.ProjectChangeCallback {

        @Override
        public void onProjectOpened(IProject project) {
            logger.debug("✅ PROJECT OPENED: " + project.getName());

            // 프로젝트가 열렸을 때 수행할 작업
            printProjectInfo(project);

            // 예: 프로젝트 정보를 UI에 업데이트
            // updateProjectListUI();

            // 예: 프로젝트별 설정 로드
            // loadProjectSettings(project);
        }

        @Override
        public void onProjectClosed(IProject project) {
            logger.debug("❌ PROJECT CLOSED: " + project.getName());

            // 프로젝트가 닫혔을 때 수행할 작업
            // 예: 리소스 정리, 캐시 클리어 등
            // clearProjectCache(project);

            // 예: UI에서 프로젝트 제거
            // removeProjectFromUI(project);
        }

        @Override
        public void onProjectAdded(IProject project) {
            logger.debug("➕ PROJECT ADDED: " + project.getName());

            // 중복 이벤트 방지
            String projectKey = "added:" + project.getName();
            if (isRecentlyProcessed(projectKey)) {
                logger.debug("⚠️ Skipping duplicate project added event: " + project.getName());
                return;
            }

            // 새 프로젝트가 추가되었을 때
            printProjectInfo(project);


            // WebSocket으로 project_added 메시지 전송
            sendProjectAddedMessage(project);
            markAsProcessed(projectKey);
        }

        @Override
        public void onProjectRemoved(IProject project) {
            logger.debug("🗑️ PROJECT REMOVED: " + project.getName());

            // 중복 이벤트 방지: 최근 500ms 내에 같은 프로젝트가 처리되었으면 skip
            String projectKey = "removed:" + project.getName();
            if (isRecentlyProcessed(projectKey)) {
                logger.debug("⚠️ Skipping duplicate project removed event: " + project.getName());
                return;
            }

            // 프로젝트가 삭제되었을 때
            // WebSocket으로 project_removed 메시지 전송
            sendProjectRemovedMessage(project);

            markAsProcessed(projectKey);
        }

        @Override
        public void onProjectRenamed(IProject oldProject, IProject newProject) {
            logger.debug("📝 PROJECT RENAMED: " +
                oldProject.getName() + " → " + newProject.getName());

            // 프로젝트 이름이 변경되었을 때
            // 예: 설정 파일 경로 업데이트, 캐시 키 변경 등
            // updateProjectReferences(oldProject, newProject);
        }

        @Override
        public void onProjectDescriptionChanged(IProject project) {
            logger.debug("⚙️ PROJECT DESCRIPTION CHANGED: " + project.getName());

            // 중복 이벤트 방지
            String projectKey = "updated:" + project.getName();
            if (isRecentlyProcessed(projectKey)) {
                logger.debug("⚠️ Skipping duplicate project updated event: " + project.getName());
                return;
            }

            // 프로젝트 설명(.project 파일)이 변경되었을 때
            printProjectInfo(project);

            // WebSocket으로 project_updated 메시지 전송 (Nature 변경, Build Command 변경 등)
            sendProjectUpdatedMessage(project);
            markAsProcessed(projectKey);
        }

        @Override
        public void onProjectContentChanged(IProject project) {
            // 프로젝트 내용이 변경되었을 때 (파일 추가/삭제/수정)
            // 너무 빈번하게 호출될 수 있으므로 주의
            // System.out.println("📄 PROJECT CONTENT CHANGED: " + project.getName());

            // 예: 실시간 인덱싱, 자동 빌드 등
            // reindexProject(project);
        }

        private void printProjectInfo(IProject project) {
            try {
                if (project.isOpen()) {
                    logger.debug("  - Project Type: " +
                        (project.hasNature("org.eclipse.jdt.core.javanature") ? "Java" : "General"));
                    logger.debug("  - Plugin Project: " +
                        project.hasNature("org.eclipse.pde.PluginNature"));
                } else {
                    logger.debug("  - Project is closed");
                }
            } catch (Exception e) {
                logger.debug("  - Error reading project info: " + e.getMessage());
            }
        }
    }

    /**
     * 특정 프로젝트만 모니터링하는 버전
     */
    public void startMonitoringSpecificProject(String projectName) {
        listener.startListening(new ProjectChangeListener.ProjectChangeCallback() {
            @Override
            public void onProjectOpened(IProject project) {
                if (project.getName().equals(projectName)) {
                    logger.debug("Target project opened: " + projectName);
                }
            }

            @Override
            public void onProjectClosed(IProject project) {
                if (project.getName().equals(projectName)) {
                    logger.debug("Target project closed: " + projectName);
                }
            }

            @Override
            public void onProjectAdded(IProject project) {
                if (project.getName().equals(projectName)) {
                    logger.debug("Target project added: " + projectName);
                }
            }

            @Override
            public void onProjectRemoved(IProject project) {
                if (project.getName().equals(projectName)) {
                    logger.debug("Target project removed: " + projectName);
                }
            }

            @Override
            public void onProjectRenamed(IProject oldProject, IProject newProject) {
                if (oldProject.getName().equals(projectName) ||
                    newProject.getName().equals(projectName)) {
                    logger.debug("Target project renamed");
                }
            }

            @Override
            public void onProjectDescriptionChanged(IProject project) {
                if (project.getName().equals(projectName)) {
                    logger.debug("Target project description changed: " + projectName);
                }
            }

            @Override
            public void onProjectContentChanged(IProject project) {
                if (project.getName().equals(projectName)) {
                    // System.out.println("Target project content changed: " + projectName);
                }
            }
        });
    }

    /**
     * 현재 모니터링 상태 확인
     */
    public boolean isMonitoring() {
        return isMonitoring;
    }

    /**
     * Classpath 변경을 감지하는 리스너
     */
    private class ClasspathChangedListener implements IElementChangedListener {

        @Override
        public void elementChanged(ElementChangedEvent event) {
            processDelta(event.getDelta());
        }

        private void processDelta(IJavaElementDelta delta) {
            // Classpath 변경 감지
            if ((delta.getFlags() & IJavaElementDelta.F_CLASSPATH_CHANGED) != 0) {
                try {
                    IProject project = delta.getElement().getJavaProject().getProject();
                    logger.debug("📁 CLASSPATH CHANGED: " + project.getName());

                    // 중복 이벤트 방지
                    String projectKey = "classpath:" + project.getName();
                    if (isRecentlyProcessed(projectKey)) {
                        logger.debug("⚠️ Skipping duplicate classpath changed event: " + project.getName());
                        return;
                    }

                    // WebSocket으로 project_updated 메시지 전송
                    sendProjectUpdatedMessage(project);
                    markAsProcessed(projectKey);

                } catch (Exception e) {
                    logger.debug("❌ Failed to process classpath change: " + e.getMessage());
                }
            }

            // 하위 델타들도 처리
            for (IJavaElementDelta child : delta.getAffectedChildren()) {
                processDelta(child);
            }
        }
    }

    /**
     * 중복 이벤트 방지를 위한 최근 처리 확인
     */
    private boolean isRecentlyProcessed(String projectKey) {
        return recentlyProcessedProjects.contains(projectKey);
    }

    /**
     * 프로젝트를 처리된 것으로 마킹하고, 500ms 후 자동으로 제거
     * 공유 스케줄러를 사용하여 경량 스케줄링 구현 (매번 스레드 생성 방지)
     */
    private void markAsProcessed(String projectKey) {
        recentlyProcessedProjects.add(projectKey);

        // 공유 스케줄러를 사용하여 500ms 후에 자동으로 제거
        // 단일 공유 스케줄러 재사용으로 스레드 생성 오버헤드 제거
        if (sharedScheduler != null && !sharedScheduler.isShutdown()) {
            sharedScheduler.schedule(() -> {
                recentlyProcessedProjects.remove(projectKey);
            }, 500, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
    }

    /**
     * 등록된 모든 리스너에게 project added 이벤트 전파
     */
    private void sendProjectAddedMessage(IProject project) {
        logger.debug("📤 Broadcasting project added event to {} listeners", projectEventListeners.size());
        for (ProjectEventListener listener : projectEventListeners) {
            try {
                listener.onProjectAdded(project);
            } catch (Exception e) {
                logger.error("❌ Failed to notify listener of project added: " + e.getMessage(), e);
            }
        }
    }

    /**
     * 등록된 모든 리스너에게 project updated 이벤트 전파
     */
    private void sendProjectUpdatedMessage(IProject project) {
        logger.debug("📤 Broadcasting project updated event to {} listeners", projectEventListeners.size());
        for (ProjectEventListener listener : projectEventListeners) {
            try {
                listener.onProjectUpdated(project);
            } catch (Exception e) {
                logger.error("❌ Failed to notify listener of project updated: " + e.getMessage(), e);
            }
        }
    }

    /**
     * 등록된 모든 리스너에게 project removed 이벤트 전파
     */
    private void sendProjectRemovedMessage(IProject project) {
        logger.debug("📤 Broadcasting project removed event to {} listeners", projectEventListeners.size());
        for (ProjectEventListener listener : projectEventListeners) {
            try {
                listener.onProjectRemoved(project);
            } catch (Exception e) {
                logger.error("❌ Failed to notify listener of project removed: " + e.getMessage(), e);
            }
        }
    }

    /**
     * 싱글톤 인스턴스
     */
    private static ProjectChangeMonitor instance;

    public static ProjectChangeMonitor getInstance() {
        if (instance == null) {
            instance = new ProjectChangeMonitor();
        }
        return instance;
    }
}