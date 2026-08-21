package com.skax.davis.runtime;

import java.util.Arrays;
import java.util.List;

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
 * <p>macOS도 이 배열 방식으로 직접 실행한다. 셸 경유의 사유였던 Gatekeeper 처리는
 * 설치/업데이트 시점의 {@code RuntimeManager.applyMacOSCodeSignature}(xattr로 quarantine
 * 제거 + ad-hoc codesign)가 담당하므로, 실행 시 셸 우회가 필요하지 않다.
 */
public final class RuntimeLaunchCommand {

    private RuntimeLaunchCommand() {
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
