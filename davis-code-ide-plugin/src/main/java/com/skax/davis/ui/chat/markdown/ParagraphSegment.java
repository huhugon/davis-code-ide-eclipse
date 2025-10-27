package com.skax.davis.ui.chat.markdown;

import java.util.Objects;

/**
 * 마크다운 텍스트의 단락 세그먼트를 나타내는 불변 객체입니다.
 *
 * <p>단락은 다음 패턴을 기준으로 분리됩니다:
 * <ul>
 *   <li>코드블록 종료 후 빈 줄: {@code ```\n\n}</li>
 *   <li>마커 패턴: {@code XMARKERX...XENDX} 전후</li>
 * </ul>
 *
 * <p>스트리밍 환경에서 마지막 단락은 {@code isComplete=false}로 표시되어
 * 아직 완성되지 않았음을 나타냅니다.
 *
 * @author Davis Code IDE Team
 * @since 1.0
 */
public final class ParagraphSegment {

    private final String content;
    private final boolean isComplete;
    private final int startIndex;
    private final int endIndex;

    /**
     * 단락 세그먼트를 생성합니다.
     *
     * @param content 단락의 마크다운 텍스트 내용
     * @param isComplete 완성된 단락이면 {@code true}, 진행 중이면 {@code false}
     * @param startIndex 원본 텍스트에서의 시작 위치 (inclusive)
     * @param endIndex 원본 텍스트에서의 종료 위치 (exclusive)
     * @throws IllegalArgumentException content가 null인 경우
     * @throws IllegalArgumentException startIndex가 음수이거나 endIndex보다 큰 경우
     */
    public ParagraphSegment(String content, boolean isComplete, int startIndex, int endIndex) {
        if (content == null) {
            throw new IllegalArgumentException("Content cannot be null");
        }
        if (startIndex < 0) {
            throw new IllegalArgumentException("Start index cannot be negative: " + startIndex);
        }
        if (startIndex > endIndex) {
            throw new IllegalArgumentException(
                "Start index (" + startIndex + ") cannot be greater than end index (" + endIndex + ")"
            );
        }

        this.content = content;
        this.isComplete = isComplete;
        this.startIndex = startIndex;
        this.endIndex = endIndex;
    }

    /**
     * 단락의 마크다운 텍스트 내용을 반환합니다.
     *
     * @return 마크다운 텍스트 (null이 아님)
     */
    public String getContent() {
        return content;
    }

    /**
     * 단락이 완성되었는지 여부를 반환합니다.
     *
     * @return 완성된 단락이면 {@code true}, 진행 중이면 {@code false}
     */
    public boolean isComplete() {
        return isComplete;
    }

    /**
     * 원본 텍스트에서의 시작 위치를 반환합니다.
     *
     * @return 시작 인덱스 (inclusive, 0 이상)
     */
    public int getStartIndex() {
        return startIndex;
    }

    /**
     * 원본 텍스트에서의 종료 위치를 반환합니다.
     *
     * @return 종료 인덱스 (exclusive)
     */
    public int getEndIndex() {
        return endIndex;
    }

    /**
     * 단락의 길이를 반환합니다.
     *
     * @return 텍스트 길이 (바이트가 아닌 문자 수)
     */
    public int getLength() {
        return endIndex - startIndex;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (obj == null || getClass() != obj.getClass()) {
            return false;
        }
        ParagraphSegment that = (ParagraphSegment) obj;
        return isComplete == that.isComplete
            && startIndex == that.startIndex
            && endIndex == that.endIndex
            && Objects.equals(content, that.content);
    }

    @Override
    public int hashCode() {
        return Objects.hash(content, isComplete, startIndex, endIndex);
    }

    @Override
    public String toString() {
        return "ParagraphSegment{" +
            "contentLength=" + content.length() +
            ", isComplete=" + isComplete +
            ", startIndex=" + startIndex +
            ", endIndex=" + endIndex +
            ", preview='" + getContentPreview() + '\'' +
            '}';
    }

    /**
     * 디버깅을 위한 내용 미리보기를 반환합니다.
     *
     * @return 첫 50자 또는 전체 내용 (줄바꿈은 공백으로 치환)
     */
    private String getContentPreview() {
        String preview = content.length() > 50
            ? content.substring(0, 50) + "..."
            : content;
        return preview.replace('\n', ' ').replace('\r', ' ');
    }
}
