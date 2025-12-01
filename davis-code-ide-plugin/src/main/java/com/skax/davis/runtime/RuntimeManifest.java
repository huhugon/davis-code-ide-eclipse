package com.skax.davis.runtime;

import java.util.Map;

/**
 * Runtime manifest 데이터 구조
 * manifest.json 파일의 내용을 표현
 */
public class RuntimeManifest {

    public String version;
    public String releaseDate;
    public Map<String, PlatformInfo> platforms;
    public String minPluginVersion;
    public String releaseNotes;

    /**
     * 플랫폼별 정보
     */
    public static class PlatformInfo {
        public String url;  // 백엔드 API와 일치
        public long size;
        public String sha256;
    }
}
