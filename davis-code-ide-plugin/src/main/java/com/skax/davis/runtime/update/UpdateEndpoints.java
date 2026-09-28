package com.skax.davis.runtime.update;

/**
 * 런타임 갱신 관련 Backend 엔드포인트 주소 조립.
 *
 * <p>Eclipse Platform/OSGi 의존성이 없는 순수 로직이라 단위 테스트가 가능하다.
 * {@link VersionChecker}는 이 클래스로 주소를 만든다.
 */
public final class UpdateEndpoints {

    private UpdateEndpoints() {
    }

    /**
     * @param adminApiUrl 끝 슬래시 없이 {@code /api} 로 끝나는 Admin API 기준 주소
     * @return {@code POST} check-update 엔드포인트 주소
     */
    public static String checkUpdate(String adminApiUrl) {
        return adminApiUrl + "/deployments/runtime/check-update";
    }
}
