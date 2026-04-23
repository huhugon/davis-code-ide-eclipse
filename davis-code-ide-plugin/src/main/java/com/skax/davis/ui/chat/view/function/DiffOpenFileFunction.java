package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;

/**
 * JS에서 davisDiffOpenFile(changeSetId, fileId) 호출 시
 * 해당 파일을 에디터에 여는 BrowserFunction.
 */
public class DiffOpenFileFunction extends BrowserFunction {

    private final ChatContentView view;

    public DiffOpenFileFunction(Browser browser, String name, ChatContentView view) {
        super(browser, name);
        this.view = view;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments == null || arguments.length < 2) return null;
        String changeSetId = String.valueOf(arguments[0]);
        String fileId = String.valueOf(arguments[1]);
        view.onDiffOpenFile(changeSetId, fileId);
        return null;
    }
}
