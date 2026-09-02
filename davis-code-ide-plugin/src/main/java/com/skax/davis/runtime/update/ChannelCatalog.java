package com.skax.davis.runtime.update;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * {@code GET /api/deployments/channels} 응답 (DC-1558).
 *
 * <p>모든 중첩 타입에 {@link JsonIgnoreProperties}{@code (ignoreUnknown = true)}를 붙인다.
 * 서버가 나중에 필드를 하나만 늘려도 배포된 전 버전이 예외로 죽지 않게 하기 위함이다
 * ({@code RuntimeManifest}가 이 애노테이션 없이 배포돼 응답 본문을 영구히 못 늘리게 된 전례).
 *
 * <pre>
 * {"categories":{"runtime":{"channels":["release","staging"],
 *                           "legacy_resolution":{"stable":"release","newest":"staging"}}}}
 * </pre>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ChannelCatalog {

    public Map<String, CategoryChannels> categories;

    /** 종류(runtime/eclipse)별 채널 목록과 옛 설정 번역 결과. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class CategoryChannels {

        /** 그 종류에 목표가 실제로 지정된 채널. 0건이면 빈 배열(404가 아니다). */
        public List<String> channels;

        @JsonProperty("legacy_resolution")
        public LegacyResolution legacyResolution;
    }

    /**
     * 옛 설정이 <b>이 서버에서</b> 어느 채널로 번역되는지.
     *
     * <p>화면에 무엇을 선택 상태로 보일지에만 쓴다. 요청을 만드는 데는 쓰지 않으므로
     * 이 값이 틀리거나 못 받아도 동작은 바뀌지 않고 표시만 부정확해진다.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LegacyResolution {

        /** "Stable 버전만"을 켰을 때의 채널. */
        public String stable;

        /** "Stable 버전만"을 껐을 때의 채널. */
        public String newest;
    }
}
