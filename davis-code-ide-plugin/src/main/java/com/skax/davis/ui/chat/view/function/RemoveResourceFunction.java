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
 * BrowserFunction to remove a specific resource from the chat context.
 * This function takes a resource JSON object and removes it from the repository.
 */
public class RemoveResourceFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(RemoveResourceFunction.class);
	private final ChatContentView chatView;

	public RemoveResourceFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		try {
			if (arguments.length > 0 && arguments[0] instanceof String) {
				String resourceJson = (String) arguments[0];
				// 간단한 JSON 파싱 대신 absolutePath로 리소스 찾기
				ChatTargetResourceRepository repository = ChatTargetResourceRepository.getInstance();
				List<ChatTargetResourceItem> resources = repository.getAllResources();

				// JSON에서 absolutePath 추출
				String absolutePath = extractJsonValue(resourceJson, "absolutePath");

				for (ChatTargetResourceItem item : resources) {
					if (item.getAbsolutePath().equals(absolutePath)) {
						repository.removeResource(item);
						logger.debug("Removed resource: {}", absolutePath);
						return true;
					}
				}
			}
			return false;
		} catch (Exception e) {
			logger.error("Error removing resource", e);
			return false;
		}
	}

	private String extractJsonValue(String json, String key) {
		String keyPattern = "\"" + key + "\":\"";
		int startIndex = json.indexOf(keyPattern);
		if (startIndex == -1) return "";

		startIndex += keyPattern.length();
		int endIndex = json.indexOf("\"", startIndex);
		if (endIndex == -1) return "";

		return json.substring(startIndex, endIndex);
	}
}
