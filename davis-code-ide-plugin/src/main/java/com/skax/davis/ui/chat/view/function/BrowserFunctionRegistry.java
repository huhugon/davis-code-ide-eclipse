package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;

import com.skax.davis.ui.chat.view.ChatContentView;

/**
 * Registry for managing all BrowserFunction registrations.
 * This class acts as a factory to create and register all browser functions
 * that provide integration between JavaScript and Eclipse functionality.
 */
public class BrowserFunctionRegistry {

	/**
	 * Registers all browser functions for the given browser and ChatContentView.
	 *
	 * @param browser the Browser widget to register functions with
	 * @param view the ChatContentView instance that provides context and methods
	 */
	public static void register(Browser browser, ChatContentView view) {
		// Code operation functions
		new CopyCodeFunction(browser, "davisCopyCode");
		new InsertCodeFunction(browser, "davisInsertCode", view);
		new DiffCodeFunction(browser, "davisDiffCode", view);
		new DiffCodeAutoSaveFunction(browser, "davisDiffCodeAutoSave", view);
		new RunCodeCommandFunction(browser, "davisRunCodeCommand", view);

		// Chat control functions
		new ClearChatFunction(browser, "davisClearChat", view);
		new ClearChatKeepSessionFunction(browser, "davisClearChatKeepSession", view);
		new RemoveChatSessionFunction(browser, "davisRemoveChatSession", view);
		new RenameChatSessionFunction(browser, "davisRenameChatSession", view); // DC-1043
		new ExportChatSessionFunction(browser, "davisExportChatSession", view); // 대화 Markdown 내보내기
		new SendMessageFunction(browser, "davisSendMessage", view);
		new CancelStreamFunction(browser, "davisCancelStream", view);
		// 응답 중 입력 큐잉 — 칩 제거 / 로컬 소비 후 다음 항목 flush
		new RemoveQueuedMessageFunction(browser, "davisRemoveQueuedMessage", view);
		new FlushQueuedNextFunction(browser, "davisFlushQueuedNext", view);
		new LoopCancelFunction(browser, "davisLoopCancel", view);

		// Settings and navigation functions
		new OpenSettingsFunction(browser, "davisOpenSettings");
		new RetryConnectionFunction(browser, "davisRetryConnection", view);
		new StartRuntimeFunction(browser, "davisStartRuntime", view);

		// Resource management functions
		new AddResourceByPathFunction(browser, "addResourceByPath", view);
		new OpenResourceManagementFunction(browser, "davisOpenResourceManagement", view);
		new GetResourceListFunction(browser, "getResourceList", view);
		new RemoveResourceFunction(browser, "removeResource", view);
		new ClearAllResourceListFunction(browser, "clearAllResourceList", view);

		// File operation functions
		new OpenFileInEditorFunction(browser, "openFileInEditor");
		new ShowNewFileWizardFunction(browser, "showNewFileWizard", view);

		// Image attachment functions
		new AttachImageFunction(browser, "davisAttachImage", view);
		new ClipboardPasteFunction(browser, "davisClipboardPaste", view);
		new RemoveAttachedImageFunction(browser, "davisRemoveImage", view);

		// Chat history functions
		new GetChatHistoryFunction(browser, "getChatHistory", view);

		// Welcome screen functions
		new InsertPromptFunction(browser, "davisInsertPrompt", view);

		// Autocomplete functions
		new AutocompleteSelectFunction(browser, "davisAutocompleteSelect", view);

		// HTML input container functions
		new HtmlSendMessageFunction(browser, "davisHtmlSendMessage", view);
		new SyncInputTextFunction(browser, "davisSyncInputText", view);

		// Announcement functions
		new DismissAnnouncementFunction(browser, "davisDismissAnnouncement");

		// DC-993: 공지 게시판 열기 (JS 배너 클릭 → Java SWT Browser)
		new OpenBoardFunction(browser, "davisOpenBoard");

		// Edit mode function (legacy DC-426)
		new SetEditModeFunction(browser, "davisSetEditMode", view);

		// Permission mode function (DC-654)
		new SetPermissionModeFunction(browser, "davisSetPermissionMode", view);

		// Bug report function (legacy)
		new BugReportFunction(browser, "davisSubmitBugReport");

		// Feedback functions (DC-650)
		new FeedbackEnvInfoFunction(browser, "davisGetFeedbackEnvInfo");
		new SubmitFeedbackFunction(browser, "davisSubmitFeedback");

		// Utility functions
		new ConsoleLogFunction(browser, "eclipseConsoleLog");
		new GetRuntimeUrlFunction(browser, "getRuntimeUrl");
		new OpenUpdatePageFunction(browser, "davisOpenUpdatePage");

		// Update functions (IDE-driven update architecture)
		new CheckUpdateFunction(browser, "davisCheckUpdate");
		new GetUpdateInfoFunction(browser, "davisGetUpdateInfo");
		new StartUpdateFunction(browser, "davisStartUpdate", view);

		// Diff Engine V1 functions (deprecated, V1 페이로드 호환용) — DC-603
		new DiffAcceptHunkFunction(browser, "davisDiffAcceptHunk", view);
		new DiffRejectHunkFunction(browser, "davisDiffRejectHunk", view);
		new DiffApplyAllFunction(browser, "davisDiffApplyAll", view);
		new DiffCancelFunction(browser, "davisDiffCancel", view);
		new DiffOpenFileFunction(browser, "davisDiffOpenFile", view);

		// Diff Engine V2 functions (DC-603 turn-level Accept/Reject)
		new DiffTurnDecideFunction(browser, "davisDiffTurnDecide", view);
		new DiffRewindToTurnFunction(browser, "davisDiffRewindToTurn", view);
		new TurnReviewOpenFileFunction(browser, "davisTurnReviewOpenFile", view);
		// DC-976: 파일 단위 undo (turn/reject with filePaths)
		new DiffRejectTurnFileFunction(browser, "davisRejectTurnFile", view);

		// HIL user_question / user_answer (ask_user interrupt)
		new UserQuestionDisplayedFunction(browser, "davisUserQuestionDisplayed", view);
		new UserAnswerFunction(browser, "davisUserAnswer", view);

		// Tool approval (tool_permission ask interrupt)
		new ToolApprovalDisplayedFunction(browser, "davisToolApprovalDisplayed", view);
		new ToolApprovalResponseFunction(browser, "davisToolApprovalResponse", view);

		// DC-776: Plan approval (propose_plan interrupt)
		new PlanApprovalDisplayedFunction(browser, "dPlanApprovalDisplayed", view);
		new PlanApprovalResponseFunction(browser, "dPlanApprovalResponse", view);
	}
}
