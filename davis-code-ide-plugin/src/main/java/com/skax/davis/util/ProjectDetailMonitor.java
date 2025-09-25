package com.skax.davis.util;

import org.eclipse.core.resources.IProject;
import org.eclipse.jdt.core.IClasspathEntry;

/**
 * 프로젝트 세부 변경사항 모니터 사용 예제
 */
public class ProjectDetailMonitor {

    private ProjectDetailChangeListener listener;
    private boolean isMonitoring = false;

    public ProjectDetailMonitor() {
        this.listener = ProjectDetailChangeListener.getInstance();
    }

    /**
     * 모든 프로젝트의 세부 변경사항 모니터링 시작
     */
    public void startDetailMonitoring() {
        if (!isMonitoring) {
            listener.startListening(new DetailChangeCallbackImpl());
            isMonitoring = true;
            System.out.println("Project detail monitoring started");
        }
    }

    /**
     * 특정 프로젝트만 모니터링
     */
    public void startMonitoringProject(IProject project) {
        listener.startListeningForProject(project, new DetailChangeCallbackImpl());
        isMonitoring = true;
        System.out.println("Monitoring project: " + project.getName());
    }

    /**
     * 모니터링 중지
     */
    public void stopMonitoring() {
        if (isMonitoring) {
            listener.stopListening();
            isMonitoring = false;
            System.out.println("Project detail monitoring stopped");
        }
    }

    /**
     * 세부 변경사항 콜백 구현
     */
    private class DetailChangeCallbackImpl implements ProjectDetailChangeListener.ProjectDetailChangeCallback {

        @Override
        public void onSourceFolderAdded(IProject project, String sourcePath) {
            System.out.println("✅ SOURCE FOLDER ADDED");
            System.out.println("  Project: " + project.getName());
            System.out.println("  Path: " + sourcePath);

            // 예: 새 소스 폴더에 대한 처리
            // - 자동으로 패키지 구조 생성
            // - 템플릿 파일 추가
            // - 인덱싱 시작
        }

        @Override
        public void onSourceFolderRemoved(IProject project, String sourcePath) {
            System.out.println("❌ SOURCE FOLDER REMOVED");
            System.out.println("  Project: " + project.getName());
            System.out.println("  Path: " + sourcePath);

            // 예: 제거된 소스 폴더 처리
            // - 캐시 정리
            // - 인덱스 업데이트
        }

        @Override
        public void onSourceFolderChanged(IProject project, String oldPath, String newPath) {
            System.out.println("📝 SOURCE FOLDER CHANGED");
            System.out.println("  Project: " + project.getName());
            System.out.println("  Old: " + oldPath + " → New: " + newPath);

            // 예: 경로 변경 처리
            // - 참조 업데이트
            // - 설정 파일 경로 수정
        }

        @Override
        public void onOutputFolderChanged(IProject project, String oldPath, String newPath) {
            System.out.println("📁 OUTPUT FOLDER CHANGED");
            System.out.println("  Project: " + project.getName());
            System.out.println("  Old: " + oldPath + " → New: " + newPath);

            // 예: 출력 폴더 변경 처리
            // - 빌드 설정 업데이트
            // - 클린 빌드 수행
        }

        @Override
        public void onLibraryAdded(IProject project, String libraryPath) {
            System.out.println("📚 LIBRARY ADDED");
            System.out.println("  Project: " + project.getName());
            System.out.println("  Library: " + libraryPath);

            // 예: 새 라이브러리 처리
            // - 의존성 체크
            // - 자동 완성 업데이트
        }

        @Override
        public void onLibraryRemoved(IProject project, String libraryPath) {
            System.out.println("📚 LIBRARY REMOVED");
            System.out.println("  Project: " + project.getName());
            System.out.println("  Library: " + libraryPath);

            // 예: 제거된 라이브러리 처리
            // - 의존성 경고
            // - 컴파일 에러 체크
        }

        @Override
        public void onClasspathChanged(IProject project, IClasspathEntry[] oldEntries, IClasspathEntry[] newEntries) {
            System.out.println("🔄 CLASSPATH CHANGED");
            System.out.println("  Project: " + project.getName());

            if (newEntries != null) {
                System.out.println("  New classpath entries:");
                for (IClasspathEntry entry : newEntries) {
                    String type = getEntryType(entry.getEntryKind());
                    System.out.println("    - " + type + ": " + entry.getPath());
                }
            }

            // 예: Classpath 변경 처리
            // - 프로젝트 재빌드
            // - 의존성 재분석
        }

        @Override
        public void onBuildPathChanged(IProject project) {
            System.out.println("🔨 BUILD PATH CHANGED");
            System.out.println("  Project: " + project.getName());

            // 예: 빌드 경로 변경 처리
            // - 빌드 스크립트 업데이트
            // - 자동 빌드 트리거
        }

        @Override
        public void onNatureAdded(IProject project, String natureId) {
            System.out.println("➕ NATURE ADDED");
            System.out.println("  Project: " + project.getName());
            System.out.println("  Nature: " + natureId);

            // 예: Nature 추가 처리
            // - Java Nature 추가 시 → Java 관련 기능 활성화
            // - Maven Nature 추가 시 → pom.xml 생성
        }

        @Override
        public void onNatureRemoved(IProject project, String natureId) {
            System.out.println("➖ NATURE REMOVED");
            System.out.println("  Project: " + project.getName());
            System.out.println("  Nature: " + natureId);

            // 예: Nature 제거 처리
            // - 관련 기능 비활성화
            // - 설정 정리
        }

        @Override
        public void onProjectFileChanged(IProject project, String fileName) {
            System.out.println("📄 PROJECT FILE CHANGED");
            System.out.println("  Project: " + project.getName());
            System.out.println("  File: " + fileName);

            // 예: 프로젝트 파일 변경 처리
            switch (fileName) {
                case ".classpath":
                    System.out.println("  → Classpath configuration updated");
                    break;
                case ".project":
                    System.out.println("  → Project configuration updated");
                    break;
                case "build.properties":
                    System.out.println("  → Build properties updated");
                    break;
            }
        }

        @Override
        public void onFolderCreated(IProject project, String folderPath) {
            System.out.println("📁 FOLDER CREATED");
            System.out.println("  Project: " + project.getName());
            System.out.println("  Path: " + folderPath);

            // 예: 폴더 생성 처리
            // - src 폴더인지 확인
            // - 자동으로 소스 폴더로 등록할지 체크
        }

        @Override
        public void onFolderDeleted(IProject project, String folderPath) {
            System.out.println("🗑️ FOLDER DELETED");
            System.out.println("  Project: " + project.getName());
            System.out.println("  Path: " + folderPath);

            // 예: 폴더 삭제 처리
            // - 관련 설정 정리
            // - 캐시 업데이트
        }

        private String getEntryType(int kind) {
            switch (kind) {
                case IClasspathEntry.CPE_SOURCE: return "SOURCE";
                case IClasspathEntry.CPE_LIBRARY: return "LIBRARY";
                case IClasspathEntry.CPE_PROJECT: return "PROJECT";
                case IClasspathEntry.CPE_VARIABLE: return "VARIABLE";
                case IClasspathEntry.CPE_CONTAINER: return "CONTAINER";
                default: return "UNKNOWN";
            }
        }
    }

    /**
     * 싱글톤 인스턴스
     */
    private static ProjectDetailMonitor instance;

    public static ProjectDetailMonitor getInstance() {
        if (instance == null) {
            instance = new ProjectDetailMonitor();
        }
        return instance;
    }
}