package com.skax.davis.util;

import java.util.List;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.IWorkbenchWindowActionDelegate;

/**
 * 프로젝트 정보 추출 사용 예제
 */
public class ProjectInfoExample implements IWorkbenchWindowActionDelegate {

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
        System.out.println("=== All Projects in Workspace ===");

        List<ProjectInfoExtractor.ProjectInfo> projects = ProjectInfoExtractor.getAllProjectsInfo();

        for (ProjectInfoExtractor.ProjectInfo project : projects) {
            System.out.println(project.toString());
            System.out.println("----------------------------------------");
        }
    }

    /**
     * 특정 프로젝트 정보 출력
     */
    private void printSpecificProject(String projectName) {
        System.out.println("=== Specific Project: " + projectName + " ===");

        ProjectInfoExtractor.ProjectInfo info = ProjectInfoExtractor.getProjectInfo(projectName);

        if (info != null) {
            System.out.println(info.toString());
        } else {
            System.out.println("Project not found: " + projectName);
        }
    }

    /**
     * JSON 형태로 프로젝트 정보 출력
     */
    private void exportToJson() {
        System.out.println("=== Projects Info in JSON Format ===");

        List<ProjectInfoExtractor.ProjectInfo> projects = ProjectInfoExtractor.getAllProjectsInfo();

        System.out.println("{");
        System.out.println("  \"projects\": [");

        for (int i = 0; i < projects.size(); i++) {
            ProjectInfoExtractor.ProjectInfo project = projects.get(i);

            System.out.println("    {");
            System.out.println("      \"name\": \"" + project.name + "\",");
            System.out.println("      \"isOpen\": " + project.isOpen + ",");
            System.out.println("      \"isJavaProject\": " + project.isJavaProject + ",");
            System.out.println("      \"natures\": [" + arrayToJsonArray(project.natures) + "],");
            System.out.println("      \"buildCommands\": [" + arrayToJsonArray(project.buildCommands) + "],");
            System.out.println("      \"sourcePaths\": [" + listToJsonArray(project.sourcePaths) + "],");
            System.out.println("      \"libraryPaths\": [" + listToJsonArray(project.libraryPaths) + "],");
            System.out.println("      \"outputPath\": \"" + (project.outputPath != null ? project.outputPath : "") + "\"");
            System.out.print("    }");

            if (i < projects.size() - 1) {
                System.out.println(",");
            } else {
                System.out.println();
            }
        }

        System.out.println("  ]");
        System.out.println("}");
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

        System.out.println("=== Workspace Statistics ===");
        System.out.println("Total Projects: " + totalProjects);
        System.out.println("Open Projects: " + openProjects);
        System.out.println("Java Projects: " + javaProjects);
        System.out.println("Plugin Projects: " + pluginProjects);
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