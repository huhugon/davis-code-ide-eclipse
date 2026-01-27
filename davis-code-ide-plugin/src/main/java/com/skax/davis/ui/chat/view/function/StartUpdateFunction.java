package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;

import com.skax.davis.runtime.update.UpdateManager;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to start the Runtime update process.
 *
 * JavaScript에서 호출:
 * - davisStartUpdate() : 업데이트 다운로드 및 설치 시작
 */
public class StartUpdateFunction extends BrowserFunction {

    private static final Logger logger = LoggerFactory.getLogger(StartUpdateFunction.class);

    private final Browser browser;
    private final ChatContentView view;

    public StartUpdateFunction(Browser browser, String name, ChatContentView view) {
        super(browser, name);
        this.browser = browser;
        this.view = view;
    }

    @Override
    public Object function(Object[] arguments) {
        logger.info("StartUpdateFunction called - initiating update");

        Display.getDefault().asyncExec(() -> {
            Shell shell = browser.getShell();
            if (shell != null && !shell.isDisposed()) {
                // UpdateManager 싱글톤을 사용하여 업데이트 수행
                UpdateManager.getInstance().checkAndPerformUpdate(shell);
            }
        });

        return null;
    }
}
