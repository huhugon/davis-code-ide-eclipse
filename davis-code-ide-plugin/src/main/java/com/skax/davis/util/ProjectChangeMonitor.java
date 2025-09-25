package com.skax.davis.util;

import org.eclipse.core.resources.IProject;
import org.eclipse.jdt.core.ElementChangedEvent;
import org.eclipse.jdt.core.IElementChangedListener;
import org.eclipse.jdt.core.IJavaElementDelta;
import org.eclipse.jdt.core.JavaCore;
import com.skax.davis.ui.chat.service.ChatWebSocketManager;

/**
 * 프로젝트 변경사항 모니터링 사용 예제
 */
public class ProjectChangeMonitor {

    private ProjectChangeListener listener;
    private boolean isMonitoring = false;
    private ChatWebSocketManager webSocketManager;
    private ClasspathChangedListener classpathListener;

    // 중복 이벤트 방지를 위한 최근 처리된 프로젝트 추적
    private java.util.Set<String> recentlyProcessedProjects = java.util.concurrent.ConcurrentHashMap.newKeySet();


    public ProjectChangeMonitor() {
        this.listener = ProjectChangeListener.getInstance();
        this.webSocketManager = ChatWebSocketManager.getInstance();
        this.classpathListener = new ClasspathChangedListener();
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
            System.out.println("Project monitoring started (including classpath changes)");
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
            System.out.println("Project monitoring stopped (including classpath changes)");
        }
    }

    /**
     * 프로젝트 변경 콜백 구현
     */
    private class ProjectChangeCallbackImpl implements ProjectChangeListener.ProjectChangeCallback {

        @Override
        public void onProjectOpened(IProject project) {
            System.out.println("✅ PROJECT OPENED: " + project.getName());

            // 프로젝트가 열렸을 때 수행할 작업
            printProjectInfo(project);

            // 예: 프로젝트 정보를 UI에 업데이트
            // updateProjectListUI();

            // 예: 프로젝트별 설정 로드
            // loadProjectSettings(project);
        }

        @Override
        public void onProjectClosed(IProject project) {
            System.out.println("❌ PROJECT CLOSED: " + project.getName());

            // 프로젝트가 닫혔을 때 수행할 작업
            // 예: 리소스 정리, 캐시 클리어 등
            // clearProjectCache(project);

            // 예: UI에서 프로젝트 제거
            // removeProjectFromUI(project);
        }

        @Override
        public void onProjectAdded(IProject project) {
            System.out.println("➕ PROJECT ADDED: " + project.getName());

            // 중복 이벤트 방지
            String projectKey = "added:" + project.getName();
            if (isRecentlyProcessed(projectKey)) {
                System.out.println("⚠️ Skipping duplicate project added event: " + project.getName());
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
            System.out.println("🗑️ PROJECT REMOVED: " + project.getName());

            // 중복 이벤트 방지: 최근 500ms 내에 같은 프로젝트가 처리되었으면 skip
            String projectKey = "removed:" + project.getName();
            if (isRecentlyProcessed(projectKey)) {
                System.out.println("⚠️ Skipping duplicate project removed event: " + project.getName());
                return;
            }

            // 프로젝트가 삭제되었을 때
            // WebSocket으로 project_removed 메시지 전송
            sendProjectRemovedMessage(project);

            markAsProcessed(projectKey);
        }

        @Override
        public void onProjectRenamed(IProject oldProject, IProject newProject) {
            System.out.println("📝 PROJECT RENAMED: " +
                oldProject.getName() + " → " + newProject.getName());

            // 프로젝트 이름이 변경되었을 때
            // 예: 설정 파일 경로 업데이트, 캐시 키 변경 등
            // updateProjectReferences(oldProject, newProject);
        }

        @Override
        public void onProjectDescriptionChanged(IProject project) {
            System.out.println("⚙️ PROJECT DESCRIPTION CHANGED: " + project.getName());

            // 중복 이벤트 방지
            String projectKey = "updated:" + project.getName();
            if (isRecentlyProcessed(projectKey)) {
                System.out.println("⚠️ Skipping duplicate project updated event: " + project.getName());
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
                    System.out.println("  - Project Type: " +
                        (project.hasNature("org.eclipse.jdt.core.javanature") ? "Java" : "General"));
                    System.out.println("  - Plugin Project: " +
                        project.hasNature("org.eclipse.pde.PluginNature"));
                } else {
                    System.out.println("  - Project is closed");
                }
            } catch (Exception e) {
                System.out.println("  - Error reading project info: " + e.getMessage());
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
                    System.out.println("Target project opened: " + projectName);
                }
            }

            @Override
            public void onProjectClosed(IProject project) {
                if (project.getName().equals(projectName)) {
                    System.out.println("Target project closed: " + projectName);
                }
            }

            @Override
            public void onProjectAdded(IProject project) {
                if (project.getName().equals(projectName)) {
                    System.out.println("Target project added: " + projectName);
                }
            }

            @Override
            public void onProjectRemoved(IProject project) {
                if (project.getName().equals(projectName)) {
                    System.out.println("Target project removed: " + projectName);
                }
            }

            @Override
            public void onProjectRenamed(IProject oldProject, IProject newProject) {
                if (oldProject.getName().equals(projectName) ||
                    newProject.getName().equals(projectName)) {
                    System.out.println("Target project renamed");
                }
            }

            @Override
            public void onProjectDescriptionChanged(IProject project) {
                if (project.getName().equals(projectName)) {
                    System.out.println("Target project description changed: " + projectName);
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
                    System.out.println("📁 CLASSPATH CHANGED: " + project.getName());

                    // 중복 이벤트 방지
                    String projectKey = "classpath:" + project.getName();
                    if (isRecentlyProcessed(projectKey)) {
                        System.out.println("⚠️ Skipping duplicate classpath changed event: " + project.getName());
                        return;
                    }

                    // WebSocket으로 project_updated 메시지 전송
                    sendProjectUpdatedMessage(project);
                    markAsProcessed(projectKey);

                } catch (Exception e) {
                    System.err.println("❌ Failed to process classpath change: " + e.getMessage());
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
     */
    private void markAsProcessed(String projectKey) {
        recentlyProcessedProjects.add(projectKey);

        // 500ms 후에 자동으로 제거하여 메모리 누수 방지
        java.util.concurrent.ScheduledExecutorService scheduler =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
        scheduler.schedule(() -> {
            recentlyProcessedProjects.remove(projectKey);
            scheduler.shutdown();
        }, 500, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    /**
     * WebSocket을 통해 project added 메시지 전송
     */
    private void sendProjectAddedMessage(IProject project) {
        if (webSocketManager != null && webSocketManager.isConnected()) {
            try {
                String reqId = webSocketManager.sendProjectAdded(project);
                System.out.println("📤 Project added message sent, reqId: " + reqId);
            } catch (Exception e) {
                System.err.println("❌ Failed to send project added message: " + e.getMessage());
            }
        } else {
            System.out.println("⚠️ WebSocket not connected, skipping project added message");
        }
    }

    /**
     * WebSocket을 통해 project updated 메시지 전송
     */
    private void sendProjectUpdatedMessage(IProject project) {
        if (webSocketManager != null && webSocketManager.isConnected()) {
            try {
                String reqId = webSocketManager.sendProjectUpdated(project);
                System.out.println("📤 Project updated message sent, reqId: " + reqId);
            } catch (Exception e) {
                System.err.println("❌ Failed to send project updated message: " + e.getMessage());
            }
        } else {
            System.out.println("⚠️ WebSocket not connected, skipping project updated message");
        }
    }

    /**
     * WebSocket을 통해 project removed 메시지 전송
     */
    private void sendProjectRemovedMessage(IProject project) {
        if (webSocketManager != null && webSocketManager.isConnected()) {
            try {
                String reqId = webSocketManager.sendProjectRemoved(project);
                System.out.println("📤 Project removed message sent, reqId: " + reqId);
            } catch (Exception e) {
                System.err.println("❌ Failed to send project removed message: " + e.getMessage());
            }
        } else {
            System.out.println("⚠️ WebSocket not connected, skipping project removed message");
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