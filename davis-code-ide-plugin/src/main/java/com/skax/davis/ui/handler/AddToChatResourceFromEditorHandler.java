package com.skax.davis.ui.handler;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.texteditor.ITextEditor;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

import com.skax.davis.ui.chat.model.ChatTargetResourceItem;
import com.skax.davis.ui.chat.model.ChatTargetResourceItem.ResourceType;
import com.skax.davis.ui.chat.service.ChatTargetResourceRepository;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.chat.view.ChatView;

import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;

/**
 * Handler for adding editor resources to chat target repository
 */
public class AddToChatResourceFromEditorHandler extends AbstractHandler {

    private static final Logger logger = LoggerFactory.getLogger(AddToChatResourceFromEditorHandler.class);

    @Override
    public Object execute(ExecutionEvent event) throws ExecutionException {
        // Find active ChatView
        ChatContentView activeContentView = getActiveChatContentView();
        if (activeContentView == null) {
            logger.warn("No active ChatView found. Cannot add resources.");
            return null;
        }

        IEditorInput editorInput = HandlerUtil.getActiveEditorInput(event);

        if (editorInput instanceof IFileEditorInput) {
            IFileEditorInput fileInput = (IFileEditorInput) editorInput;
            IFile file = fileInput.getFile();

            // 선택영역 정보 가져오기
            Integer selectionStart = null;
            Integer selectionEnd = null;

            try {
                ITextEditor textEditor = (ITextEditor) HandlerUtil.getActiveEditor(event);
                if (textEditor != null) {
                    ISelection selection = textEditor.getSelectionProvider().getSelection();
                    if (selection instanceof ITextSelection) {
                        ITextSelection textSelection = (ITextSelection) selection;
                        if (textSelection.getLength() > 0) {
                            //selectionStart = textSelection.getOffset();
                            //selectionEnd = textSelection.getOffset() + textSelection.getLength();
                            selectionStart = textSelection.getStartLine()+1;
                            selectionEnd = textSelection.getEndLine()+1;
                            logger.debug("Text selection found: start={}, end={}", selectionStart, selectionEnd);
                        }
                    }
                }
            } catch (Exception e) {
                logger.warn("Could not extract text selection from editor", e);
            }

            addResourceToChat(activeContentView, file, selectionStart, selectionEnd);
        } else {
            logger.warn("Could not extract file resource from editor input: {}", editorInput);
        }

        return null;
    }

    /**
     * Get the active ChatContentView
     */
    private ChatContentView getActiveChatContentView() {
        try {
            IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
            IViewPart viewPart = page.findView(ChatView.ID);

            if (viewPart instanceof ChatView) {
                ChatView chatView = (ChatView) viewPart;
                return chatView.getActiveContentView();
            }
        } catch (Exception e) {
            logger.error("Error finding active ChatView", e);
        }
        return null;
    }

    private void addResourceToChat(ChatContentView contentView, IResource resource, Integer selectionStart, Integer selectionEnd) {
        try {
            ChatTargetResourceItem item = createResourceItem(resource, selectionStart, selectionEnd);
            if (item != null) {
                ChatTargetResourceRepository repository = contentView.getResourceRepository();
                repository.addResource(item);
                String selectionInfo = (selectionStart != null && selectionEnd != null)
                    ? String.format(" (selection: %d-%d)", selectionStart, selectionEnd)
                    : "";
                logger.debug("Added editor resource to chat: {}{}", item.getDisplayName(), selectionInfo);
            }
        } catch (Exception e) {
            logger.error("Error adding editor resource to chat", e);
        }
    }

    private ChatTargetResourceItem createResourceItem(IResource resource, Integer selectionStart, Integer selectionEnd) {
        if (resource == null) {
            return null;
        }

        String name = resource.getName();
        String relativePath = resource.getProjectRelativePath().toString();
        String absolutePath = resource.getLocation().toString();
        IProject project = resource.getProject();
        ResourceType type = ResourceType.FILE; // Editor resources are always files

        return new ChatTargetResourceItem(name, relativePath, absolutePath, project, type, selectionStart, selectionEnd);
    }
}