package com.skax.davis.util;

import java.util.List;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.IWorkbenchWindowActionDelegate;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 프로젝트 정보 추출 사용 예제
 */
public class ProjectInfoExample implements IWorkbenchWindowActionDelegate {

    private static final Logger logger = LoggerFactory.getLogger(ProjectInfoExample.class);

    @Override
    public void run(IAction action) {
        // 1. 모든 프로젝트 정보 출력
        printAllProjects();

        // 2. 특정 프로젝트 정보 출력
        printSpecificProject("davis-code-ide-plugin");

        // 3. JSON 형태로 출력
        exportToJson();
    }

    /**
     * 모든 프로젝트 정보 출력
     */
    private void printAllProjects() {
        logger.debug("=== All Projects in Workspace ===");

        List<ProjectInfoExtractor.ProjectInfo> projects = ProjectInfoExtractor.getAllProjectsInfo();

        for (ProjectInfoExtractor.ProjectInfo project : projects) {
            logger.debug(project.toString());
            logger.debug("----------------------------------------");
        }
    }

    /**
     * 특정 프로젝트 정보 출력
     */
    private void printSpecificProject(String projectName) {
        logger.debug("=== Specific Project: " + projectName + " ===");

        ProjectInfoExtractor.ProjectInfo info = ProjectInfoExtractor.getProjectInfo(projectName);

        if (info != null) {
            logger.debug(info.toString());
        } else {
            logger.debug("Project not found: " + projectName);
        }
    }

    /**
     * JSON 형태로 프로젝트 정보 출력
     */
    private void exportToJson() {
        logger.debug("=== Projects Info in JSON Format ===");

        List<ProjectInfoExtractor.ProjectInfo> projects = ProjectInfoExtractor.getAllProjectsInfo();

        logger.debug("{");
        logger.debug("  \"projects\": [");

        for (int i = 0; i < projects.size(); i++) {
            ProjectInfoExtractor.ProjectInfo project = projects.get(i);

            logger.debug("    {");
            logger.debug("      \"name\": \"" + project.name + "\",");
            logger.debug("      \"isOpen\": " + project.isOpen + ",");
            logger.debug("      \"isJavaProject\": " + project.isJavaProject + ",");
            logger.debug("      \"natures\": [" + arrayToJsonArray(project.natures) + "],");
            logger.debug("      \"buildCommands\": [" + arrayToJsonArray(project.buildCommands) + "],");
            logger.debug("      \"sourcePaths\": [" + listToJsonArray(project.sourcePaths) + "],");
            logger.debug("      \"libraryPaths\": [" + listToJsonArray(project.libraryPaths) + "],");
            logger.debug("      \"outputPath\": \"" + (project.outputPath != null ? project.outputPath : "") + "\"");
            System.out.print("    }");

            if (i < projects.size() - 1) {
                logger.debug(",");
            } else {
                logger.debug("");
            }
        }

        logger.debug("  ]");
        logger.debug("}");
    }

    /**
     * 워크스페이스 통계 정보 출력
     */
    public static void printWorkspaceStatistics() {
        IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
        IProject[] projects = root.getProjects();

        int totalProjects = projects.length;
        int openProjects = 0;
        int javaProjects = 0;
        int pluginProjects = 0;

        for (IProject project : projects) {
            if (project.isOpen()) {
                openProjects++;

                try {
                    if (project.hasNature("org.eclipse.jdt.core.javanature")) {
                        javaProjects++;
                    }
                    if (project.hasNature("org.eclipse.pde.PluginNature")) {
                        pluginProjects++;
                    }
                } catch (Exception e) {
                    // ignore
                }
            }
        }

        logger.debug("=== Workspace Statistics ===");
        logger.debug("Total Projects: " + totalProjects);
        logger.debug("Open Projects: " + openProjects);
        logger.debug("Java Projects: " + javaProjects);
        logger.debug("Plugin Projects: " + pluginProjects);
    }

    private String arrayToJsonArray(String[] array) {
        if (array == null || array.length == 0) {
            return "";
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < array.length; i++) {
            sb.append("\"").append(array[i]).append("\"");
            if (i < array.length - 1) {
                sb.append(", ");
            }
        }
        return sb.toString();
    }

    private String listToJsonArray(List<String> list) {
        if (list == null || list.isEmpty()) {
            return "";
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            sb.append("\"").append(list.get(i)).append("\"");
            if (i < list.size() - 1) {
                sb.append(", ");
            }
        }
        return sb.toString();
    }

    @Override
    public void selectionChanged(IAction action, ISelection selection) {
        // Not needed
    }

    @Override
    public void dispose() {
        // Not needed
    }

    @Override
    public void init(IWorkbenchWindow window) {
        // Not needed
    }
}