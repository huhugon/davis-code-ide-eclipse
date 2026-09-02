package com.skax.davis.runtime.update;

import java.util.ArrayList;
import java.util.List;

/**
 * 설정 화면의 채널 드롭다운이 무엇을 보이고 무엇을 저장해도 되는지 (DC-1558).
 *
 * <p>SWT와 분리해 순수 단위 테스트가 가능하게 둔다.
 *
 * <p>핵심 규약 두 가지:
 * <ul>
 *   <li><b>채널을 확정할 수 없으면 목록은 {@code 정식} 하나.</b> 조회 실패·404·목표 0건이
 *       모두 같다. 서버가 갖고 있다고 말한 적 없는 채널을 고를 수 있는 것처럼 보이면 안 된다.</li>
 *   <li><b>확정 불가 상태의 표시값으로 저장이 굳지 않는다.</b> {@link #isKnown()}이 거짓이면
 *       저장 경로가 이 값을 쓰지 않는다 — 사용자가 아무것도 안 했는데 받는 것이 바뀌면 안 된다.</li>
 * </ul>
 */
public final class UpdateChannelView {

    /** 서버 목록에 없는 항목에 붙는 꼬리표 — 표시 전용이며 저장값에는 절대 들어가지 않는다. */
    private static final String MISSING_SUFFIX = " (이 서버에 없음)";

    private final List<String> options;
    private final String selected;
    private final boolean known;
    private final boolean resolved;
    private final List<String> serverChannels;

    private UpdateChannelView(List<String> options, String selected, boolean known, boolean resolved,
                              List<String> serverChannels) {
        this.options = options;
        this.selected = selected;
        this.known = known;
        this.resolved = resolved;
        this.serverChannels = serverChannels;
    }

    /**
     * 서버 응답과 저장값으로 화면 상태를 만든다.
     *
     * @param catalog    채널 목록 조회 결과. 조회 실패·404면 null
     * @param stableOnly 기존 "Stable 버전만" 설정 — 선택 상태 표시에만 쓴다
     * @param stored     이 서버에 대해 저장된 채널. 미설정이면 null
     */
    public static UpdateChannelView of(ChannelCatalog catalog, boolean stableOnly, String stored) {
        final List<String> serverChannels = collectChannels(catalog);
        String serverEffective = serverChannels.isEmpty() ? null : legacyResolution(catalog, stableOnly);

        String normalizedStored = (stored != null && !stored.trim().isEmpty()) ? stored.trim() : null;

        // 표시값: 저장된 값 > 서버가 알려준 현재 유효 채널 > 보수적 기본값(정식)
        String selected = normalizedStored != null ? normalizedStored
                : (serverEffective != null ? serverEffective : UpdateChannels.RELEASE);

        List<String> base = serverChannels.isEmpty() ? UpdateChannels.FALLBACK_CHANNELS : serverChannels;
        List<String> options = UpdateChannels.merged(base, selected);

        // 저장해도 되는가 = 표시값이 추정값이 아닌가.
        // (저장돼 있다 || 서버가 알려줬다) — "사용자가 직접 골랐다"는 화면 쪽에서 더해진다.
        boolean known = normalizedStored != null || serverEffective != null;

        return new UpdateChannelView(options, selected, known, catalog != null, serverChannels);
    }

    /** 두 종류(runtime/eclipse)의 합집합. 계약 순서를 유지한다. */
    private static List<String> collectChannels(ChannelCatalog catalog) {
        List<String> combined = new ArrayList<>();
        if (catalog != null && catalog.categories != null) {
            for (ChannelCatalog.CategoryChannels category : catalog.categories.values()) {
                if (category != null && category.channels != null) {
                    combined.addAll(category.channels);
                }
            }
        }
        return UpdateChannels.sorted(combined);
    }

    /**
     * 옛 설정의 번역 결과 — <b>runtime 기준</b>이다.
     *
     * <p>이 설정이 실제로 지배하는 것은 런타임뿐이므로(플러그인 채널은 등록한 p2 업데이트
     * 사이트 주소가 정한다) runtime의 번역 결과가 곧 "지금 받고 있는 것"이다.
     */
    private static String legacyResolution(ChannelCatalog catalog, boolean stableOnly) {
        if (catalog == null || catalog.categories == null) {
            return null;
        }
        ChannelCatalog.CategoryChannels runtime = catalog.categories.get("runtime");
        if (runtime == null || runtime.legacyResolution == null) {
            return null;
        }
        String value = stableOnly ? runtime.legacyResolution.stable : runtime.legacyResolution.newest;
        return (value != null && !value.trim().isEmpty()) ? value.trim() : null;
    }

    /** 드롭다운 항목 (원시 채널 값). 저장된 값은 서버 목록에 없어도 반드시 들어 있다. */
    public List<String> options() {
        return options;
    }

    /** 선택 상태로 보일 채널 (원시 값). 언제나 {@link #options()} 안에 있다. */
    public String selected() {
        return selected;
    }

    /**
     * 이 채널이 <b>서버가 준 목록에 없는데도</b> 항목으로 들어와 있는가.
     *
     * <p>병합 때문에 목록에 남아 있는 값(저장해 둔 값, 옛 설정이 가리키는 유효 채널)을
     * 서버가 실제로 갖고 있는 값과 구분하기 위한 것이다. 목록을 받지 못한 상태
     * ({@link #isResolved()}가 거짓)에서는 <b>언제나 거짓</b>이다 — 무엇이 있는지 모르면서
     * "없다"고 단정하면 거짓말이 된다.
     *
     * <p>목표 0건(정상 200 + 빈 배열)은 "서버가 아무 채널도 갖고 있지 않다"를 실제로 알려준
     * 것이므로 참이 된다.
     */
    public boolean isMissingFromServer(String channel) {
        return resolved && channel != null && !serverChannels.contains(channel);
    }

    /**
     * 드롭다운에 그릴 표시 이름. 서버 목록에 없는 값이면 꼬리표가 붙는다.
     *
     * <p><b>표시 전용이다.</b> 저장할 채널 값은 이 문자열이 아니라 {@link #options()} 의
     * 같은 인덱스에서 가져와야 한다 — 라벨을 역매핑하면 꼬리표에 깨진다.
     */
    public String label(String channel) {
        String name = UpdateChannels.displayName(channel);
        return isMissingFromServer(channel) ? name + MISSING_SUFFIX : name;
    }

    /**
     * 표시값이 근거 있는 값인가. 거짓이면 사용자가 직접 고르기 전까지 저장하지 않는다.
     */
    public boolean isKnown() {
        return known;
    }

    /** 서버 응답을 받았는가. 거짓이면 안내 문구를 덧붙인다. */
    public boolean isResolved() {
        return resolved;
    }
}
