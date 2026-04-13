package com.skax.davis.ui.chat.editor;

import java.util.HashMap;
import java.util.Map;
import org.eclipse.swt.custom.StyledTextLineSpacingProvider;

/**
 * 삭제 라인을 표시하기 위한 추가 공간을 확보합니다.
 *
 * StyledText.setLineSpacingProvider()로 등록하면,
 * 특정 라인 아래에 삭제 라인 수 × lineHeight만큼 추가 공간이 생깁니다.
 * 그 공간에 DiffPaintListener가 삭제 코드를 빨강 배경으로 그립니다.
 */
public class DiffLineSpacingProvider implements StyledTextLineSpacingProvider {

    // key: widgetLineIndex (insert 첫 라인 바로 위 라인, 0-based)
    // value: 삭제 라인 수 × lineHeight (확보할 추가 공간 픽셀)
    private final Map<Integer, Integer> extraSpacings = new HashMap<>();

    @Override
    public Integer getLineSpacing(int lineIndex) {
        return extraSpacings.get(lineIndex);  // null이면 기본 간격
    }

    /**
     * 특정 라인 아래에 삭제 라인 공간을 확보합니다.
     * @param lineIndex 실제 라인 인덱스 (0-based). 이 라인 아래에 공간이 추가됨
     * @param deleteLineCount 삭제 라인 수
     * @param lineHeight 에디터 한 줄 높이 (px)
     */
    public void setSpacing(int lineIndex, int deleteLineCount, int lineHeight) {
        if (deleteLineCount > 0) {
            extraSpacings.put(lineIndex, deleteLineCount * lineHeight);
        }
    }

    public void removeSpacing(int lineIndex) {
        extraSpacings.remove(lineIndex);
    }

    public void clear() {
        extraSpacings.clear();
    }

    public boolean isEmpty() {
        return extraSpacings.isEmpty();
    }

    // [임시..이관국] 디버그용
    @Override
    public String toString() {
        return extraSpacings.toString();
    }
}
