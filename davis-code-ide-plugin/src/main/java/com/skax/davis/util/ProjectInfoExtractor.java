package com.skax.davis.util;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.JavaModelException;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class ProjectInfoExtractor {

    private static final Logger logger = LoggerFactory.getLogger(ProjectInfoExtractor.class);

    public static class ProjectInfo {
        public String name;
        public String[] natures;
        public String[] buildCommands;
        public List<String> sourcePaths = new ArrayList<>();
        public List<String> libraryPaths = new ArrayList<>();
        public String outputPath;
        public boolean isOpen;
        public boolean isJavaProject;

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder();
            sb.append("Project: ").append(name).append("\n");
            sb.append("Open: ").append(isOpen).append("\n");
            sb.append("Java Project: ").append(isJavaProject).append("\n");
            sb.append("Natures: ").append(String.join(", ", natures)).append("\n");
            sb.append("Build Commands: ").append(String.join(", ", buildCommands)).append("\n");
            sb.append("Source Paths: ").append(String.join(", ", sourcePaths)).append("\n");
            sb.append("Library Paths: ").append(String.join(", ", libraryPaths)).append("\n");
            sb.append("Output Path: ").append(outputPath).append("\n");
            return sb.toString();
        }
    }

    /**
     * 워크스페이스의 모든 프로젝트 정보 추출
     */
    public static List<ProjectInfo> getAllProjectsInfo() {
        List<ProjectInfo> projectInfos = new ArrayList<>();

        IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
        IProject[] projects = root.getProjects();

        for (IProject project : projects) {
            ProjectInfo info = extractProjectInfo(project);
            if (info != null) {
                projectInfos.add(info);
            }
        }

        return projectInfos;
    }

    /**
     * 특정 프로젝트 정보 추출
     */
    public static ProjectInfo getProjectInfo(String projectName) {
        IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
        IProject project = root.getProject(projectName);

        if (project.exists()) {
            return extractProjectInfo(project);
        }

        return null;
    }

    /**
     * 현재 활성 프로젝트 정보 추출
     */
    public static ProjectInfo getCurrentProjectInfo() {
        // 현재 선택된 프로젝트를 가져오는 로직
        // 실제 구현은 UI 컨텍스트에 따라 달라질 수 있음
        return null; // 구현 필요
    }

    public static ProjectInfo extractProjectInfo(IProject project) {
        ProjectInfo info = new ProjectInfo();

        try {
            info.name = project.getName();
            info.isOpen = project.isOpen();

            if (!info.isOpen) {
                return info; // 닫힌 프로젝트는 추가 정보 접근 불가
            }

            // 프로젝트 설명 정보
            IProjectDescription description = project.getDescription();
            info.natures = description.getNatureIds();

            // 빌드 명령어들
            String[] buildCommands = new String[description.getBuildSpec().length];
            for (int i = 0; i < description.getBuildSpec().length; i++) {
                buildCommands[i] = description.getBuildSpec()[i].getBuilderName();
            }
            info.buildCommands = buildCommands;

            // Java 프로젝트인지 확인
            info.isJavaProject = project.hasNature(JavaCore.NATURE_ID);

            // Java 프로젝트라면 클래스패스 정보 추출
            if (info.isJavaProject) {
                IJavaProject javaProject = JavaCore.create(project);
                extractJavaProjectInfo(javaProject, info);
            }

        } catch (CoreException e) {
            e.printStackTrace();
            return null;
        }

        return info;
    }

    private static void extractJavaProjectInfo(IJavaProject javaProject, ProjectInfo info) {
        try {
            // 클래스패스 엔트리들 분석
            IClasspathEntry[] classpathEntries = javaProject.getRawClasspath();

            for (IClasspathEntry entry : classpathEntries) {
                switch (entry.getEntryKind()) {
                    case IClasspathEntry.CPE_SOURCE:
                        // 소스 폴더
                        IPath sourcePath = entry.getPath();
                        // 프로젝트 상대 경로로 변환
                        if (sourcePath.segmentCount() > 1) {
                            String relativePath = sourcePath.removeFirstSegments(1).toString();
                            info.sourcePaths.add(relativePath);
                        }
                        break;

                    case IClasspathEntry.CPE_LIBRARY:
                        // 라이브러리 JAR
                        IPath libPath = entry.getPath();
                        if (libPath.segmentCount() > 1) {
                            String relativePath = libPath.removeFirstSegments(1).toString();
                            info.libraryPaths.add(relativePath);
                        } else {
                            info.libraryPaths.add(libPath.toString());
                        }
                        break;

                    case IClasspathEntry.CPE_CONTAINER:
                        // JRE, PDE 등 컨테이너
                        info.libraryPaths.add(entry.getPath().toString() + " (container)");
                        break;

                    default:
                        break;
                }
            }

            // 출력 경로
            IPath outputPath = javaProject.getOutputLocation();
            if (outputPath.segmentCount() > 1) {
                info.outputPath = outputPath.removeFirstSegments(1).toString();
            } else {
                info.outputPath = outputPath.toString();
            }

        } catch (JavaModelException e) {
            e.printStackTrace();
        }
    }

    /**
     * 프로젝트 정보를 콘솔에 출력
     */
    public static void printAllProjectsInfo() {
        List<ProjectInfo> projects = getAllProjectsInfo();

        logger.debug("=== Workspace Projects Info ===");
        for (ProjectInfo project : projects) {
            logger.debug(project.toString());
            logger.debug("---");
        }
    }

    /**
     * 특정 프로젝트 정보를 콘솔에 출력
     */
    public static void printProjectInfo(String projectName) {
        ProjectInfo info = getProjectInfo(projectName);

        if (info != null) {
            logger.debug("=== Project Info: " + projectName + " ===");
            logger.debug(info.toString());
        } else {
            logger.debug("Project not found: " + projectName);
        }
    }
}