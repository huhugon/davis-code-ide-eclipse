package com.skax.davis.commands;

/**
 * 네이티브 터미널 폴백이 실행할 argv 를 만드는 순수 로직.
 *
 * <p><b>계약: 어떤 플랫폼의 argv 에도 사용자 명령이 들어가지 않는다.</b> 명령은 클립보드로만
 * 전달되고 실행 여부는 사용자가 Enter 로 결정한다. Runtime 이 {@code ide_terminal} 채널의
 * 워크스페이스 경계를 완화하는 근거가 "엔터 없이 붙여넣기만 되므로 직접 실행이 아니다" 이므로,
 * 폴백이 명령을 실행해 버리면 그 전제가 무너진다.
 *
 * <p>예전 Linux 폴백은 {@code bash -c "<command>; exec bash"} 로 즉시 실행했고, macOS 폴백은
 * 명령을 어디에도 쓰지 않아 통째로 버렸다. 두 회귀가 다시 들어오지 않도록 argv 생성을 이 클래스로
 * 떼어 단위 테스트로 고정한다({@code EclipseCommandExecutor} 는 {@code Platform.getLog()} 에
 * 의존해 OSGi 밖에서 로드되지 않으므로 그 안에 두면 테스트할 수 없다).
 */
final class NativeTerminalCommands {

    private NativeTerminalCommands() {
    }

    /** Windows: 작업 디렉터리는 {@code ProcessBuilder.directory()} 로 지정한다. */
    static String[] windows() {
        return new String[] {"cmd.exe", "/c", "start", "AXGentic Code Terminal", "cmd.exe"};
    }

    /** macOS: Terminal.app 을 작업 디렉터리에서 연다. */
    static String[] mac(String dirPath) {
        return new String[] {"open", "-a", "Terminal", dirPath};
    }

    /**
     * Linux 터미널 에뮬레이터 후보. 앞에서부터 시도해 첫 성공에서 멈춘다.
     * 각 후보는 작업 디렉터리만 지정하고 실행할 명령은 넘기지 않는다.
     */
    static String[][] linuxCandidates(String dirPath) {
        return new String[][] {
            {"gnome-terminal", "--working-directory=" + dirPath},
            {"konsole", "--workdir", dirPath},
            {"xfce4-terminal", "--working-directory=" + dirPath},
            {"x-terminal-emulator"},
            {"xterm"},
        };
    }
}
