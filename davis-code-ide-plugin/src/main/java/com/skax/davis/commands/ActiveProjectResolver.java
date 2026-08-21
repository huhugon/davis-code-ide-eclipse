package com.skax.davis.commands;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ResourcesPlugin;

import com.skax.davis.util.EditorInfoExtractor;

public class ActiveProjectResolver {
    public ActiveProjectInfo resolve() {
        EditorInfoExtractor.EditorInfo info = EditorInfoExtractor.extractEditorInfo();

        IProject project = null;
        if (info.activeEditor != null && info.activeEditor.project != null) {
            project = info.activeEditor.project;
        } else if (info.activeProject != null && !info.activeProject.trim().isEmpty()) {
            project = ResourcesPlugin.getWorkspace().getRoot().getProject(info.activeProject);
        }

        if (project == null || !project.exists()) {
            IProject[] projects = ResourcesPlugin.getWorkspace().getRoot().getProjects();
            for (IProject candidate : projects) {
                if (candidate != null && candidate.exists() && candidate.isOpen()) {
                    project = candidate;
                    break;
                }
            }
        }

        if (project == null || !project.exists()) {
            return null;
        }
        String path = project.getLocation() != null ? project.getLocation().toOSString() : null;
        if (path == null || path.trim().isEmpty()) {
            return null;
        }
        return new ActiveProjectInfo(project.getName(), path);
    }
}
