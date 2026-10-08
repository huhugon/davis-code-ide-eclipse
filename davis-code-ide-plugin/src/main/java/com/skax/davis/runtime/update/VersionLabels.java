package com.skax.davis.runtime.update;

/**
 * 버전·업데이트 표시 문구.
 *
 * <p>런타임은 CLI 와 같은 설치 파일·같은 버전으로 배포되므로 사용자에게는 런타임이 곧 제품 "AXGentic Code" 다.
 * 플러그인은 따로 버전을 가지므로 "Eclipse 플러그인" 으로 부른다. 런타임 프로세스 동작(시작·종료·재시작·로그)을
 * 설명하는 문구는 여기에 두지 않는다.
 *
 * <p>런타임 버전 안내는 방향 없는 문구("현재 A → B 로 변경")로 쓴다. 서버가 정한 목표 버전은 현재보다 높을 수도
 * 낮을 수도 있으므로(관리자 되돌리기 등) "새 버전·최신 버전·업데이트 가능" 처럼 올림을 전제한 표현을 쓰지 않는다.
 *
 * <p>static 로거 같은 Eclipse Platform 의존 필드를 두지 않는다 — 단위 시험에서 바로 불러 쓴다.
 */
public final class VersionLabels {

    public static final String PRODUCT = "AXGentic Code";
    public static final String PLUGIN = "Eclipse 플러그인";

    public static final String PRODUCT_INFO_TITLE = PRODUCT + " 정보";
    public static final String PLUGIN_INFO_TITLE = PLUGIN + " 정보";

    public static final String UPDATING_TASK = PRODUCT + " 버전 변경 중";
    public static final String CHANGE_TITLE = "버전 변경";
    public static final String NO_CHANGE_TITLE = "변경할 버전 없음";
    public static final String COMPLETED_TITLE = "변경 완료";
    public static final String FAILED_TITLE = "버전 변경 실패";
    public static final String VERSION_UNKNOWN = PRODUCT + " 버전을 확인할 수 없습니다.";

    public static final String ADMIN_URL_DESCRIPTION = PRODUCT + " 배포 및 업데이트를 위한 Admin Backend 서버 URL";
    public static final String AUTO_UPDATE_DESCRIPTION = "Eclipse 시작 시 " + PRODUCT + " 업데이트를 자동으로 확인합니다.";

    private VersionLabels() {
    }

    public static String upToDate(String currentVersion) {
        return "변경할 " + PRODUCT + " 버전이 없습니다.\n\n현재 버전: " + currentVersion;
    }

    public static String versionChange(String currentVersion, String targetVersion) {
        return PRODUCT + " 버전을 바꿀 수 있습니다.\n\n"
            + "현재 " + currentVersion + " → " + targetVersion + " 로 변경\n\n"
            + "지금 변경할까요?\n"
            + "(진행 중인 세션이 중단됩니다)";
    }

    public static String downloading(String version) {
        return PRODUCT + " " + version + " 다운로드 중...";
    }

    public static String updateCompleted(String version) {
        return PRODUCT + "가 버전 " + version + " 으로 변경되었습니다.";
    }

    public static String updateFailed(String cause) {
        return PRODUCT + " 버전 변경에 실패했습니다:\n" + cause;
    }

    public static String tooOld(String version, String minRequired) {
        return PRODUCT + " " + version + " 버전이 너무 오래되었습니다.\n"
            + "최소 " + minRequired + " 이상이 필요합니다.\n\n"
            + "StatusLine 메뉴에서 " + PRODUCT + "를 업데이트하세요.";
    }
}
