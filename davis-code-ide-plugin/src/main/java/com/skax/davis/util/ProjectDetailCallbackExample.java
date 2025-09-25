package com.skax.davis.util;

import java.util.HashMap;
import java.util.Map;

import org.eclipse.core.resources.IProject;
import org.eclipse.jdt.core.IClasspathEntry;

/**
 * ProjectDetailChangeCallback 구현 예시들
 */
public class ProjectDetailCallbackExample {

    /**
     * 1. 기본 구현 - 모든 이벤트를 로깅만 하는 단순한 버전
     */
    public static class SimpleLoggingCallback implements ProjectDetailChangeListener.ProjectDetailChangeCallback {

        @Override
        public void onSourceFolderAdded(IProject project, String sourcePath) {
            System.out.println("[SOURCE] Added: " + sourcePath + " in " + project.getName());
        }

        @Override
        public void onSourceFolderRemoved(IProject project, String sourcePath) {
            System.out.println("[SOURCE] Removed: " + sourcePath + " from " + project.getName());
        }

        @Override
        public void onSourceFolderChanged(IProject project, String oldPath, String newPath) {
            System.out.println("[SOURCE] Changed: " + oldPath + " → " + newPath + " in " + project.getName());
        }

        @Override
        public void onOutputFolderChanged(IProject project, String oldPath, String newPath) {
            System.out.println("[OUTPUT] Changed: " + oldPath + " → " + newPath + " in " + project.getName());
        }

        @Override
        public void onLibraryAdded(IProject project, String libraryPath) {
            System.out.println("[LIB] Added: " + libraryPath + " to " + project.getName());
        }

        @Override
        public void onLibraryRemoved(IProject project, String libraryPath) {
            System.out.println("[LIB] Removed: " + libraryPath + " from " + project.getName());
        }

        @Override
        public void onClasspathChanged(IProject project, IClasspathEntry[] oldEntries, IClasspathEntry[] newEntries) {
            System.out.println("[CLASSPATH] Changed in " + project.getName());
        }

        @Override
        public void onBuildPathChanged(IProject project) {
            System.out.println("[BUILD PATH] Changed in " + project.getName());
        }

        @Override
        public void onNatureAdded(IProject project, String natureId) {
            System.out.println("[NATURE] Added: " + natureId + " to " + project.getName());
        }

        @Override
        public void onNatureRemoved(IProject project, String natureId) {
            System.out.println("[NATURE] Removed: " + natureId + " from " + project.getName());
        }

        @Override
        public void onProjectFileChanged(IProject project, String fileName) {
            System.out.println("[FILE] Changed: " + fileName + " in " + project.getName());
        }

        @Override
        public void onFolderCreated(IProject project, String folderPath) {
            System.out.println("[FOLDER] Created: " + folderPath + " in " + project.getName());
        }

        @Override
        public void onFolderDeleted(IProject project, String folderPath) {
            System.out.println("[FOLDER] Deleted: " + folderPath + " from " + project.getName());
        }
    }

    /**
     * 2. 선택적 구현 - 특정 이벤트만 처리하는 버전
     */
    public static class SelectiveCallback implements ProjectDetailChangeListener.ProjectDetailChangeCallback {

        // 관심있는 이벤트만 구현
        @Override
        public void onSourceFolderAdded(IProject project, String sourcePath) {
            System.out.println("✨ New source folder detected: " + sourcePath);
            // 새 소스 폴더에 대한 특별한 처리
            createPackageStructure(project, sourcePath);
        }

        @Override
        public void onLibraryAdded(IProject project, String libraryPath) {
            System.out.println("📚 New library detected: " + libraryPath);
            // 라이브러리 검증
            validateLibrary(project, libraryPath);
        }

        // 나머지는 빈 구현
        @Override
        public void onSourceFolderRemoved(IProject project, String sourcePath) {}
        @Override
        public void onSourceFolderChanged(IProject project, String oldPath, String newPath) {}
        @Override
        public void onOutputFolderChanged(IProject project, String oldPath, String newPath) {}
        @Override
        public void onLibraryRemoved(IProject project, String libraryPath) {}
        @Override
        public void onClasspathChanged(IProject project, IClasspathEntry[] oldEntries, IClasspathEntry[] newEntries) {}
        @Override
        public void onBuildPathChanged(IProject project) {}
        @Override
        public void onNatureAdded(IProject project, String natureId) {}
        @Override
        public void onNatureRemoved(IProject project, String natureId) {}
        @Override
        public void onProjectFileChanged(IProject project, String fileName) {}
        @Override
        public void onFolderCreated(IProject project, String folderPath) {}
        @Override
        public void onFolderDeleted(IProject project, String folderPath) {}

        private void createPackageStructure(IProject project, String sourcePath) {
            // 실제 구현: 기본 패키지 구조 생성
            System.out.println("  Creating default package structure in " + sourcePath);
        }

        private void validateLibrary(IProject project, String libraryPath) {
            // 실제 구현: 라이브러리 유효성 검증
            System.out.println("  Validating library: " + libraryPath);
        }
    }

    /**
     * 3. 상태 추적 구현 - 프로젝트별 상태를 관리하는 버전
     */
    public static class StatefulCallback implements ProjectDetailChangeListener.ProjectDetailChangeCallback {

        private Map<IProject, ProjectState> projectStates = new HashMap<>();

        private static class ProjectState {
            int sourceCount = 0;
            int libraryCount = 0;
            boolean hasJavaNature = false;
            long lastModified = System.currentTimeMillis();
        }

        private ProjectState getOrCreateState(IProject project) {
            return projectStates.computeIfAbsent(project, p -> new ProjectState());
        }

        @Override
        public void onSourceFolderAdded(IProject project, String sourcePath) {
            ProjectState state = getOrCreateState(project);
            state.sourceCount++;
            state.lastModified = System.currentTimeMillis();

            System.out.println("📁 Project " + project.getName() + " now has " +
                             state.sourceCount + " source folders");
        }

        @Override
        public void onSourceFolderRemoved(IProject project, String sourcePath) {
            ProjectState state = getOrCreateState(project);
            state.sourceCount--;
            state.lastModified = System.currentTimeMillis();

            System.out.println("📁 Project " + project.getName() + " now has " +
                             state.sourceCount + " source folders");
        }

        @Override
        public void onLibraryAdded(IProject project, String libraryPath) {
            ProjectState state = getOrCreateState(project);
            state.libraryCount++;
            state.lastModified = System.currentTimeMillis();

            System.out.println("📚 Project " + project.getName() + " now has " +
                             state.libraryCount + " libraries");
        }

        @Override
        public void onLibraryRemoved(IProject project, String libraryPath) {
            ProjectState state = getOrCreateState(project);
            state.libraryCount--;
            state.lastModified = System.currentTimeMillis();

            System.out.println("📚 Project " + project.getName() + " now has " +
                             state.libraryCount + " libraries");
        }

        @Override
        public void onNatureAdded(IProject project, String natureId) {
            ProjectState state = getOrCreateState(project);
            if ("org.eclipse.jdt.core.javanature".equals(natureId)) {
                state.hasJavaNature = true;
                System.out.println("☕ Project " + project.getName() + " is now a Java project");
            }
        }

        @Override
        public void onNatureRemoved(IProject project, String natureId) {
            ProjectState state = getOrCreateState(project);
            if ("org.eclipse.jdt.core.javanature".equals(natureId)) {
                state.hasJavaNature = false;
                System.out.println("❌ Project " + project.getName() + " is no longer a Java project");
            }
        }

        @Override
        public void onSourceFolderChanged(IProject project, String oldPath, String newPath) {
            ProjectState state = getOrCreateState(project);
            state.lastModified = System.currentTimeMillis();
            System.out.println("📝 Source folder renamed: " + oldPath + " → " + newPath +
                             " in " + project.getName());
        }

        @Override
        public void onOutputFolderChanged(IProject project, String oldPath, String newPath) {
            ProjectState state = getOrCreateState(project);
            state.lastModified = System.currentTimeMillis();
            System.out.println("📂 Output folder changed: " + oldPath + " → " + newPath +
                             " in " + project.getName());
        }

        @Override
        public void onClasspathChanged(IProject project, IClasspathEntry[] oldEntries, IClasspathEntry[] newEntries) {
            ProjectState state = getOrCreateState(project);
            state.lastModified = System.currentTimeMillis();

            // 새로운 classpath 분석
            if (newEntries != null) {
                int sourceCount = 0;
                int libCount = 0;

                for (IClasspathEntry entry : newEntries) {
                    switch (entry.getEntryKind()) {
                        case IClasspathEntry.CPE_SOURCE:
                            sourceCount++;
                            break;
                        case IClasspathEntry.CPE_LIBRARY:
                            libCount++;
                            break;
                    }
                }

                state.sourceCount = sourceCount;
                state.libraryCount = libCount;

                System.out.println("🔄 Classpath updated for " + project.getName() +
                                 ": " + sourceCount + " sources, " + libCount + " libraries");
            }
        }

        @Override
        public void onBuildPathChanged(IProject project) {
            ProjectState state = getOrCreateState(project);
            state.lastModified = System.currentTimeMillis();
            System.out.println("🔨 Build path changed for " + project.getName());
        }

        @Override
        public void onProjectFileChanged(IProject project, String fileName) {
            ProjectState state = getOrCreateState(project);
            state.lastModified = System.currentTimeMillis();

            System.out.println("📄 " + fileName + " changed in " + project.getName());

            // 특정 파일 변경에 대한 특별한 처리
            switch (fileName) {
                case ".classpath":
                    System.out.println("  → Classpath configuration updated");
                    break;
                case ".project":
                    System.out.println("  → Project nature or build commands may have changed");
                    break;
                case "build.properties":
                    System.out.println("  → Build configuration updated");
                    break;
            }
        }

        @Override
        public void onFolderCreated(IProject project, String folderPath) {
            ProjectState state = getOrCreateState(project);
            state.lastModified = System.currentTimeMillis();

            System.out.println("📁➕ Folder created: " + folderPath + " in " + project.getName());

            // src 관련 폴더인지 체크
            if (folderPath.contains("src") || folderPath.contains("source")) {
                System.out.println("  → Potential source folder detected");
            }
        }

        @Override
        public void onFolderDeleted(IProject project, String folderPath) {
            ProjectState state = getOrCreateState(project);
            state.lastModified = System.currentTimeMillis();

            System.out.println("📁➖ Folder deleted: " + folderPath + " from " + project.getName());

            // src 관련 폴더 삭제 체크
            if (folderPath.contains("src") || folderPath.contains("source")) {
                System.out.println("  → Source folder may have been removed");
            }
        }

        public void printStatistics() {
            System.out.println("\n=== Project Statistics ===");
            for (Map.Entry<IProject, ProjectState> entry : projectStates.entrySet()) {
                IProject project = entry.getKey();
                ProjectState state = entry.getValue();
                System.out.println("Project: " + project.getName());
                System.out.println("  Source folders: " + state.sourceCount);
                System.out.println("  Libraries: " + state.libraryCount);
                System.out.println("  Java project: " + state.hasJavaNature);
                System.out.println("  Last modified: " + new java.util.Date(state.lastModified));
            }
        }
    }

    /**
     * 4. 이벤트 필터링 구현 - 특정 조건에 맞는 이벤트만 처리
     */
    public static class FilteredCallback implements ProjectDetailChangeListener.ProjectDetailChangeCallback {

        private String targetProjectName;
        private boolean onlyJavaProjects = true;

        public FilteredCallback(String targetProjectName) {
            this.targetProjectName = targetProjectName;
        }

        private boolean shouldProcess(IProject project) {
            // 특정 프로젝트만 처리
            if (targetProjectName != null && !project.getName().equals(targetProjectName)) {
                return false;
            }

            // Java 프로젝트만 처리
            if (onlyJavaProjects) {
                try {
                    return project.hasNature("org.eclipse.jdt.core.javanature");
                } catch (Exception e) {
                    return false;
                }
            }

            return true;
        }

        @Override
        public void onSourceFolderAdded(IProject project, String sourcePath) {
            if (shouldProcess(project)) {
                System.out.println("✅ Processing source folder addition for " + project.getName());
                // 실제 처리 로직
            }
        }

        @Override
        public void onLibraryAdded(IProject project, String libraryPath) {
            if (shouldProcess(project)) {
                // Maven 라이브러리만 처리
                if (libraryPath.contains(".m2/repository")) {
                    System.out.println("📦 Maven library added: " + libraryPath);
                }
            }
        }

        // 나머지 메소드들도 동일한 패턴으로 구현
        @Override
        public void onSourceFolderRemoved(IProject project, String sourcePath) {
            if (shouldProcess(project)) {
                // 처리
            }
        }

        @Override
        public void onSourceFolderChanged(IProject project, String oldPath, String newPath) {}
        @Override
        public void onOutputFolderChanged(IProject project, String oldPath, String newPath) {}
        @Override
        public void onLibraryRemoved(IProject project, String libraryPath) {}
        @Override
        public void onClasspathChanged(IProject project, IClasspathEntry[] oldEntries, IClasspathEntry[] newEntries) {}
        @Override
        public void onBuildPathChanged(IProject project) {}
        @Override
        public void onNatureAdded(IProject project, String natureId) {}
        @Override
        public void onNatureRemoved(IProject project, String natureId) {}
        @Override
        public void onProjectFileChanged(IProject project, String fileName) {}
        @Override
        public void onFolderCreated(IProject project, String folderPath) {}
        @Override
        public void onFolderDeleted(IProject project, String folderPath) {}
    }

    /**
     * 사용 예시
     */
    public static void main(String[] args) {
        ProjectDetailChangeListener listener = ProjectDetailChangeListener.getInstance();

        // 1. 간단한 로깅
        listener.startListening(new SimpleLoggingCallback());

        // 2. 선택적 이벤트 처리
        // listener.startListening(new SelectiveCallback());

        // 3. 상태 추적
        // StatefulCallback statefulCallback = new StatefulCallback();
        // listener.startListening(statefulCallback);
        // // 나중에 통계 출력
        // statefulCallback.printStatistics();

        // 4. 특정 프로젝트만 필터링
        // listener.startListening(new FilteredCallback("MyProject"));
    }
}