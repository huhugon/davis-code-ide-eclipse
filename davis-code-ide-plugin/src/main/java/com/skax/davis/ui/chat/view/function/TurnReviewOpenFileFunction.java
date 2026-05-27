package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;

/**
 * Diff Engine V2 (DC-603): TurnReviewPanel에서 파일 경로 클릭 시 호출.
 *
 * <p>JS 호출: {@code davisTurnReviewOpenFile(turnId, absolutePath)}</p>
 * <p>Runtime이 이미 디스크에 write를 완료한 상태이므로, IDE는 reload/refresh만 수행한다.</p>
 */
public class TurnReviewOpenFileFunction extends BrowserFunction {

    private final ChatContentView view;

    public TurnReviewOpenFileFunction(Browser browser, String name, ChatContentView view) {
        super(browser, name);
        this.view = view;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments == null || arguments.length < 2) return null;
        String turnId = String.valueOf(arguments[0]);
        String absolutePath = String.valueOf(arguments[1]);
        view.onTurnReviewOpenFile(turnId, absolutePath);
        return null;
    }
}
