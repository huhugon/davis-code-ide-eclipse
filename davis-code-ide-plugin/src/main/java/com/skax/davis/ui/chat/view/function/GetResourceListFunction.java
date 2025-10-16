package com.skax.davis.ui.chat.view.function;

import java.util.List;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.model.ChatTargetResourceItem;
import com.skax.davis.ui.chat.service.ChatTargetResourceRepository;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to get the list of resources added to the chat context.
 * This function returns a JSON array of all resources in the repository.
 */
public class GetResourceListFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(GetResourceListFunction.class);
	private final ChatContentView chatView;

	public GetResourceListFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		try {
			// JSON 형태로 리소스 목록 반환
			ChatTargetResourceRepository repository = ChatTargetResourceRepository.getInstance();
			List<ChatTargetResourceItem> resources = repository.getAllResources();

			StringBuilder jsonBuilder = new StringBuilder();
			jsonBuilder.append("[");

			for (int i = 0; i < resources.size(); i++) {
				ChatTargetResourceItem item = resources.get(i);
				if (i > 0) jsonBuilder.append(",");

				jsonBuilder.append("{");
				jsonBuilder.append("\"name\":\"").append(escapeJson(item.getName())).append("\",");
				jsonBuilder.append("\"type\":\"").append(item.getType().toString()).append("\",");
				jsonBuilder.append("\"relativePath\":\"").append(escapeJson(item.getRelativePath())).append("\",");
				jsonBuilder.append("\"absolutePath\":\"").append(escapeJson(item.getAbsolutePath())).append("\",");
				jsonBuilder.append("\"projectName\":\"").append(item.getProject() != null ? escapeJson(item.getProject().getName()) : "").append("\",");
				jsonBuilder.append("\"selectionStart\":").append(item.getSelectionStart() != null ? item.getSelectionStart() : "null").append(",");
				jsonBuilder.append("\"selectionEnd\":").append(item.getSelectionEnd() != null ? item.getSelectionEnd() : "null");
				jsonBuilder.append("}");
			}

			jsonBuilder.append("]");
			return jsonBuilder.toString();
		} catch (Exception e) {
			logger.error("Error getting resource list", e);
			return "[]";
		}
	}

	private String escapeJson(String text) {
		if (text == null) return "";
		return text.replace("\\", "\\\\")
				   .replace("\"", "\\\"")
				   .replace("\n", "\\n")
				   .replace("\r", "\\r")
				   .replace("\t", "\\t");
	}
}
