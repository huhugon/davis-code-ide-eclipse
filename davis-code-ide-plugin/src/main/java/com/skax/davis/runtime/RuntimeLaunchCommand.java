package com.skax.davis.runtime;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Runtime 실행 프로세스의 명령 인자 배열을 조립하는 순수 로직.
 *
 * <p>Eclipse Platform/OSGi 의존성이 없어 단위 테스트가 가능하다
 * ({@link com.skax.davis.runtime.update.VersionComparator}와 동일 패턴).
 *
 * <p>명령을 셸(/bin/sh -c) 문자열이 아니라 인자 배열로 구성해
 * {@link ProcessBuilder#ProcessBuilder(List)}에 그대로 넘긴다. 각 인자는 셸 해석을
 * 거치지 않고 리터럴로 전달되므로, 경로에 공백·작은따옴표·한글 등이 있어도 명령이
 * 깨지거나 임의 명령이 주입될 여지가 없다 (DC-1402).
 *
 * <p>macOS도 이 배열 방식으로 직접 실행한다. 런타임 산출물은 서명된 채 나오고 설치는 아카이브를
 * Java 라이브러리로 풀어 격리 속성을 풀린 파일로 옮기지 않으므로, 실행 시 셸 우회가 필요하지 않다.
 */
public final class RuntimeLaunchCommand {

    /** Runtime 에 새 세션으로 옮기라고 요청하는 환경 변수. 이름과 값의 정본은 Runtime(run.py)이다. */
    static final String NEW_SESSION_ENV = "DAVIS_RUNTIME_NEW_SESSION";

    private RuntimeLaunchCommand() {
    }

    /**
     * Runtime 이 기동 초기에 Eclipse 의 프로세스 그룹에서 빠지도록(POSIX setsid) 요청한다.
     *
     * <p>{@link ProcessBuilder} 는 자식의 프로세스 그룹을 정할 수 없어, 그대로 두면 Runtime 이 Eclipse 와
     * 같은 그룹에 남는다. 그러면 Eclipse 를 띄운 터미널의 Ctrl+C·터미널 닫기가 Runtime 에도 가서, 다른
     * 클라이언트가 쓰는 중이어도 함께 끝난다. 이 변수를 모르는 구버전 Runtime 은 무시하고 예전처럼 동작한다.
     * Windows 는 Java 가 자식을 창 없는 자기 콘솔로 띄워 부모 콘솔의 Ctrl+C 가 가지 않으므로 해당하지 않는다.
     *
     * @param env 기동할 프로세스의 환경 변수({@link ProcessBuilder#environment()})
     */
    public static void requestNewSession(Map<String, String> env) {
        env.put(NEW_SESSION_ENV, "1");
    }

    /**
     * Runtime 실행 명령 인자 배열을 만든다.
     *
     * @param executablePath 실행 파일 절대 경로
     * @param port           수신 포트
     * @param instanceDir    인스턴스 디렉토리 경로
     * @return {@code [executablePath, "--port", <port>, "--instance-dir", instanceDir]}
     */
    public static List<String> build(String executablePath, int port, String instanceDir) {
        return Arrays.asList(
            executablePath,
            "--port", String.valueOf(port),
            "--instance-dir", instanceDir
        );
    }
}
