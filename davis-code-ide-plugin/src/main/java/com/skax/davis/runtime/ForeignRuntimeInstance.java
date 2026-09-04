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

    public ForeignRuntimeInstance(int port, long pid, String controller) {
        this.port = port;
        this.pid = pid;
        this.controller = controller == null ? "" : controller;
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
     * 사용자에게 보여줄 IDE 이름. 모르는 controller 는 원시 값을 그대로 쓰고,
     * 값이 없으면 소유자를 단정하지 않는다.
     */
    public String getDisplayName() {
        switch (controller) {
            case "vscode":
                return "VS Code";
            case "eclipse":
                return "Eclipse";
            case "intellij":
                return "IntelliJ";
            case "":
                return "알 수 없는 IDE";
            default:
                return controller;
        }
    }

    @Override
    public String toString() {
        return getDisplayName() + " (port=" + port + ", pid=" + pid + ")";
    }
}
