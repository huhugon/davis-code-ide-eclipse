package com.skax.davis.runtime;

/**
 * 이 IDE 세션이 소유하지 않은, 살아있는 Runtime 인스턴스 한 건.
 *
 * <p>Runtime 설치 디렉토리(<code>~/.davis-code/runtime</code>)는 모든 IDE가 공유하고
 * 포트별로 갈리는 것은 <code>instances/&lt;port&gt;/</code> 뿐이다. 따라서 다른 IDE가
 * 띄운 런타임이 하나라도 살아 있으면 그 프로세스가 공유 <code>davis-runtime.exe</code>를
 * 잠그고 있어 Windows가 교체를 거부한다(AccessDeniedException). 설치 전에 그런 인스턴스를
 * 찾아 사용자에게 알리기 위한 값 객체다.</p>
 */
public final class ForeignRuntimeInstance {

    private final int port;
    private final long pid;
    private final String controller;
    /**
     * runtime.json 의 {@code executable} — 이 인스턴스가 실행 중인 실행 파일의 절대 경로.
     *
     * <p>없으면 빈 문자열이다. 그 경우 어느 설치본을 잡고 있는지 알 수 없으므로 잠금 주체로
     * 본다 — 모르는 것을 안전하다고 읽으면 설치가 잠금 오류로 실패한다.
     */
    private final String executable;

    public ForeignRuntimeInstance(int port, long pid, String controller) {
        this(port, pid, controller, "");
    }

    public ForeignRuntimeInstance(int port, long pid, String controller, String executable) {
        this.port = port;
        this.pid = pid;
        this.controller = controller == null ? "" : controller;
        this.executable = executable == null ? "" : executable;
    }

    /**
     * 이 인스턴스가 실행 중인 실행 파일의 절대 경로. 알 수 없으면 빈 문자열.
     *
     * @see #locksInstallDir(java.nio.file.Path)
     */
    public String getExecutable() {
        return executable;
    }

    /**
     * 이 인스턴스가 {@code installDir} 의 파일을 잡고 있는가 — 종료가 필요한지의 판정.
     *
     * <p>보장하는 것: 실행 파일 경로가 그 디렉터리 안이면 {@code true}. 보장하지 않는 것:
     * 다른 이유(데이터 자리 점유 등)로 설치가 막히는 경우까지는 보지 않는다.
     *
     * <p><b>경로를 모르면 {@code true} 로 본다.</b> 구버전 런타임이 {@code executable} 을
     * 쓰지 않던 시절의 runtime.json 이 남아 있을 수 있고, 그때 "안 잡고 있다" 로 읽으면
     * 설치가 잠금 오류로 실패한다. 불필요한 종료 요구가 조용한 실패보다 낫다.
     */
    public boolean locksInstallDir(java.nio.file.Path installDir) {
        if (executable.isEmpty()) {
            return true;
        }
        // 심볼릭 링크를 풀어 양쪽을 같은 표기로 맞춘다 — macOS 의 /var → /private/var 처럼
        // 같은 디렉터리가 다른 문자열로 기록되면 같은 버전이 "안 잡고 있다" 로 분류된다.
        java.nio.file.Path parent =
                RuntimeLayout.canonical(java.nio.file.Paths.get(executable)).getParent();
        if (parent == null) {
            return true;
        }
        java.nio.file.Path target = RuntimeLayout.canonical(installDir);
        // 설치본은 버전 디렉터리 바로 아래이거나 그 안의 dist/ 하위다 — 설치 위치 해석이
        // 두 자리를 모두 후보로 보므로(RuntimeLayout.installedExecutable) 판정도 둘을 본다.
        // 한쪽만 보면 dist/ 배치를 실행 중인 인스턴스가 "안 잡고 있다" 로 분류돼, 설치가
        // 종료 요구 없이 잠금 오류로 실패한다.
        return parent.equals(target) || parent.equals(target.resolve(RuntimeLayout.LEGACY_SUBDIR));
    }

    public int getPort() {
        return port;
    }

    public long getPid() {
        return pid;
    }

    /** runtime.json 의 {@code controller} 값 (예: {@code vscode}, {@code eclipse}). 없으면 빈 문자열. */
    public String getController() {
        return controller;
    }

    /**
     * 사용자에게 보여줄 클라이언트 이름. controller 는 각 클라이언트가 런타임에 넘기는 {@code DAVIS_CONTROLLER} 값이다
     * (CLI 는 {@code axgentic-app}, 데스크톱 앱은 {@code desktop}). 런타임은 값이 없으면 {@code unknown} 을 기록한다.
     * 모르는 controller 는 원시 값을 그대로 쓰고, 값이 없으면 소유자를 단정하지 않는다.
     */
    public String getDisplayName() {
        switch (controller) {
            case "vscode":
                return "VS Code";
            case "eclipse":
                return "Eclipse";
            case "intellij":
                return "IntelliJ";
            case "axgentic-app":
                return "AXGentic Code CLI";
            case "desktop":
                return "AXGentic Code 데스크톱 앱";
            case "":
            case "unknown":
                return "알 수 없는 클라이언트";
            default:
                return controller;
        }
    }

    @Override
    public String toString() {
        return getDisplayName() + " (port=" + port + ", pid=" + pid + ")";
    }
}
