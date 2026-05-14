package com.skax.davis.ui.handler;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.handlers.HandlerUtil;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.chat.view.ChatView;

public class SendFeedbackHandler extends AbstractHandler {

    @Override
    public Object execute(ExecutionEvent event) throws ExecutionException {
        IWorkbenchWindow window = HandlerUtil.getActiveWorkbenchWindowChecked(event);
        IWorkbenchPage page = window.getActivePage();

        IViewPart viewPart = page.findView(ChatView.ID);
        if (viewPart == null) {
            try {
                viewPart = page.showView(ChatView.ID);
            } catch (PartInitException e) {
                throw new ExecutionException("Failed to open Chat View", e);
            }
        }

        if (viewPart instanceof ChatView) {
            ChatView chatView = (ChatView) viewPart;
            ChatContentView contentView = chatView.getActiveContentView();
            if (contentView != null) {
                contentView.openFeedbackOverlay();
            }
        }

        return null;
    }
}
