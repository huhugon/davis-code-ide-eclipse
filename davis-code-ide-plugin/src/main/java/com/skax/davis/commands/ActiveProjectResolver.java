package com.skax.davis.commands;

import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ResourcesPlugin;

import com.skax.davis.ui.util.SwtUtils;
import com.skax.davis.util.EditorInfoExtractor;

public class ActiveProjectResolver {

    /**
     * 코드 블록 실행 대상 프로젝트를 해석한다.
     *
     * <p><b>반드시 UI 스레드에서 실행돼야 한다.</b> 내부의
     * {@code PlatformUI.getWorkbench().getActiveWorkbenchWindow()} 는 UI 스레드가 아니면
     * 예외가 아니라 조용히 {@code null} 을 돌려준다(Platform 사양 — {@code Workbench.java} 의
     * "Return null if called from a non-UI thread", Bug 57384). 그러면 액티브 에디터 분기가
     * 통째로 죽고 늘 "워크스페이스의 첫 번째 열린 프로젝트" 로 떨어진다.
     *
     * <p>코드 블록 Run 은 {@code RunCodeCommandFunction} 이 띄운 워커 스레드에서 들어오므로
     * (BrowserFunction 이 UI 스레드를 3초간 붙잡지 않도록 오프로딩한 결과다) 여기서 다시
     * UI 스레드로 올려야 한다. {@code SwtUtils.invokeOnDisplayThread} 는 이미 UI 스레드면
     * 인라인 실행하므로 재진입 교착이 없다.
     */
    public ActiveProjectInfo resolve() {
        AtomicReference<ActiveProjectInfo> result = new AtomicReference<>();
        try {
            SwtUtils.invokeOnDisplayThread(() -> result.set(resolveOnUiThread()));
            return result.get();
        } catch (RuntimeException | LinkageError e) {
            // 워크벤치 미기동 / Display dispose 등 — 액티브 에디터는 못 잡지만
            // 워크스페이스 폴백은 UI 스레드 없이도 동작하므로 그대로 시도한다.
            return resolveOnUiThread();
        }
    }

    private ActiveProjectInfo resolveOnUiThread() {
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
