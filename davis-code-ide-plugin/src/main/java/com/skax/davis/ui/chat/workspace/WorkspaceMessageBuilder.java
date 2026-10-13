package com.skax.davis.ui.chat.workspace;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;

import com.skax.davis.ui.chat.protocol.MessageKind;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;
import com.skax.davis.ui.chat.protocol.WorkspaceAction;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.util.PluginUniqueId;
import com.skax.davis.util.ProjectInfoExtractor;

/**
 * Builder for workspace domain messages according to new WebSocket specification
 */
public class WorkspaceMessageBuilder {

    private static final Logger logger = LoggerFactory.getLogger(WorkspaceMessageBuilder.class);

    /**
     * Build workspace_sync message with all projects
     */
    public static WebSocketMessage buildWorkspaceSync() {
        String workspacePath = getWorkspacePath();
        List<Map<String, Object>> projects = collectAllProjects();

        Map<String, Object> workspace = Map.of(
            "workspacePath", workspacePath,
            "ideType", "eclipse"
        );

        Map<String, Object> data = Map.of(
            "workspace", workspace,
            "projects", projects
        );

        return WebSocketMessage.builder()
            .kind(MessageKind.WORKSPACE)
            .action(WorkspaceAction.WORKSPACE_SYNC)
            .reqId(PluginUniqueId.createReqId())
            .data(data)
            .build();
    }

    /**
     * Build project_added message with projects array
     */
    public static WebSocketMessage buildProjectAdded(List<IProject> addedProjects) {
        String workspacePath = getWorkspacePath();
        List<Map<String, Object>> projects = convertProjectsToData(addedProjects);

        Map<String, Object> workspace = Map.of(
            "workspacePath", workspacePath
        );

        Map<String, Object> data = Map.of(
            "workspace", workspace,
            "projects", projects
        );

        return WebSocketMessage.builder()
            .kind(MessageKind.WORKSPACE)
            .action(WorkspaceAction.PROJECT_ADD)
            .reqId(PluginUniqueId.createReqId())
            .data(data)
            .build();
    }

    /**
     * Build project_updated message with projects array
     */
    public static WebSocketMessage buildProjectUpdated(List<IProject> updatedProjects) {
        String workspacePath = getWorkspacePath();
        List<Map<String, Object>> projects = convertProjectsToData(updatedProjects);

        Map<String, Object> workspace = Map.of(
            "workspacePath", workspacePath
        );

        Map<String, Object> data = Map.of(
            "workspace", workspace,
            "projects", projects
        );

        return WebSocketMessage.builder()
            .kind(MessageKind.WORKSPACE)
            .action(WorkspaceAction.PROJECT_UPDATED)
            .reqId(PluginUniqueId.createReqId())
            .data(data)
            .build();
    }

    /**
     * Build project_removed message with projects array
     */
    public static WebSocketMessage buildProjectRemoved(List<IProject> removedProjects) {
        String workspacePath = getWorkspacePath();
        List<Map<String, Object>> projects = convertProjectsToMinimalData(removedProjects);

        Map<String, Object> workspace = Map.of(
            "workspacePath", workspacePath
        );

        Map<String, Object> data = Map.of(
            "workspace", workspace,
            "projects", projects
        );

        return WebSocketMessage.builder()
            .kind(MessageKind.WORKSPACE)
            .action(WorkspaceAction.PROJECT_REMOVED)
            .reqId(PluginUniqueId.createReqId())
            .data(data)
            .build();
    }

    /**
     * Build set_permission_mode message (DC-654)
     */
    public static WebSocketMessage buildSetPermissionMode(String mode) {
        Map<String, Object> data = Map.of("mode", mode);

        return WebSocketMessage.builder()
            .kind(MessageKind.WORKSPACE)
            .action(WorkspaceAction.SET_PERMISSION_MODE)
            .reqId(PluginUniqueId.createReqId())
            .data(data)
            .build();
    }

    /**
     * Build project_added message for single project
     */
    public static WebSocketMessage buildProjectAdded(IProject project) {
        return buildProjectAdded(List.of(project));
    }

    /**
     * Build project_updated message for single project
     */
    public static WebSocketMessage buildProjectUpdated(IProject project) {
        return buildProjectUpdated(List.of(project));
    }

    /**
     * Build project_removed message for single project
     */
    public static WebSocketMessage buildProjectRemoved(IProject project) {
        return buildProjectRemoved(List.of(project));
    }

    // Private helper methods

    /**
     * Workspace root path as sent in workspace_sync.
     *
     * 슬래시 자동완성(SkillsSearchProvider)도 이 값을 그대로 실어 보낸다 — 런타임이 들고
     * 있는 문자열과 어긋나면 매칭에 실패해 워크스페이스 로컬 스킬이 통째로 빠진다.
     * 값이 갈라지지 않도록 출처를 하나로 둔다.
     */
    public static String getWorkspacePath() {
        try {
            IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
            return root.getLocation().toString();
        } catch (Exception e) {
            logger.error("Failed to get workspace path", e);
            return "";
        }
    }

    private static List<Map<String, Object>> collectAllProjects() {
        List<Map<String, Object>> projects = new ArrayList<>();

        try {
            IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
            IProject[] allProjects = root.getProjects();

            for (IProject project : allProjects) {
                if (project.isOpen()) {
                    Map<String, Object> projectData = convertProjectToData(project);
                    if (projectData != null) {
                        projects.add(projectData);
                    }
                }
            }
        } catch (Exception e) {
            logger.error("Failed to collect all projects", e);
        }

        return projects;
    }

    private static List<Map<String, Object>> convertProjectsToData(List<IProject> projects) {
        List<Map<String, Object>> projectDataList = new ArrayList<>();

        for (IProject project : projects) {
            Map<String, Object> projectData = convertProjectToData(project);
            if (projectData != null) {
                projectDataList.add(projectData);
            }
        }

        return projectDataList;
    }

    private static List<Map<String, Object>> convertProjectsToMinimalData(List<IProject> projects) {
        List<Map<String, Object>> projectDataList = new ArrayList<>();

        for (IProject project : projects) {
            Map<String, Object> projectData = new HashMap<>();
            projectData.put("projectName", project.getName());
            projectData.put("projectPath", project.getLocation() != null ? project.getLocation().toString() : "");
            projectDataList.add(projectData);
        }

        return projectDataList;
    }

    private static Map<String, Object> convertProjectToData(IProject project) {
        try {
            ProjectInfoExtractor.ProjectInfo info = ProjectInfoExtractor.extractProjectInfo(project);
            if (info == null) {
                return null;
            }

            Map<String, Object> projectData = new HashMap<>();
            projectData.put("projectName", project.getName());
            projectData.put("projectPath", project.getLocation() != null ? project.getLocation().toString() : "");
            projectData.put("sourceFolders", info.sourcePaths);	//getMainSourcePath(info.sourcePaths));
            projectData.put("language", detectLanguage(info));
            //projectData.put("ideType", "eclipse");
            projectData.put("description", project.getName() + " Eclipse project");

            // Extra information
            Map<String, Object> extra = new HashMap<>();
            //extra.put("test_root", getTestSourcePath(info.sourcePaths));
            //extra.put("resource_root", "src/main/resources");
            extra.put("output_path", info.outputPath != null ? info.outputPath : "");
            extra.put("natures", info.natures != null ? String.join(",", info.natures) : "");
            //extra.put("is_java_project", info.isJavaProject);

            projectData.put("extra", extra);

            return projectData;

        } catch (Exception e) {
            logger.error("Failed to convert project to data: " + project.getName(), e);
            return null;
        }
    }

    private static String getMainSourcePath(List<String> sourcePaths) {
        if (sourcePaths == null || sourcePaths.isEmpty()) {
            return "src/main/java";  // default
        }

        // Find main source path (prefer src/main/java or src)
        for (String path : sourcePaths) {
            if (path.contains("src/main/java")) {
                return path;
            }
        }

        for (String path : sourcePaths) {
            if (path.equals("src") || path.startsWith("src/")) {
                return path;
            }
        }

        return sourcePaths.get(0);  // fallback to first path
    }

    private static String getTestSourcePath(List<String> sourcePaths) {
        if (sourcePaths == null || sourcePaths.isEmpty()) {
            return "src/test/java";  // default
        }

        // Find test source path
        for (String path : sourcePaths) {
            if (path.contains("test") || path.contains("Test")) {
                return path;
            }
        }

        return "src/test/java";  // default
    }

    private static String detectLanguage(ProjectInfoExtractor.ProjectInfo info) {
        if (info.isJavaProject) {
            return "java";
        }

        // Check natures for other languages
        if (info.natures != null) {
            for (String nature : info.natures) {
                if (nature.contains("javascript") || nature.contains("js")) {
                    return "javascript";
                } else if (nature.contains("python")) {
                    return "python";
                } else if (nature.contains("cpp") || nature.contains("c++")) {
                    return "cpp";
                }
            }
        }

        return "java";  // default
    }
}