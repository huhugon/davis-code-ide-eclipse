package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;

/**
 * DC-976 — Diff Engine V2 파일 단위 undo (turn/reject with filePaths).
 * JS의 파일별 [되돌리기] 버튼 콜백.
 *
 * <p>JS 호출: {@code davisRejectTurnFile(turnId, filePath)}</p>
 * <p>turn의 해당 파일만 원복. turnFinalized=false면 turn 유지, 해당 파일만 패널에서 제거.</p>
 */
public class DiffRejectTurnFileFunction extends BrowserFunction {

    private final ChatContentView view;

    public DiffRejectTurnFileFunction(Browser browser, String name, ChatContentView view) {
        super(browser, name);
        this.view = view;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments == null || arguments.length < 2) return null;
        String turnId = String.valueOf(arguments[0]);
        String filePath = String.valueOf(arguments[1]);
        view.onDiffRejectTurnFile(turnId, filePath);
        return null;
    }
}
