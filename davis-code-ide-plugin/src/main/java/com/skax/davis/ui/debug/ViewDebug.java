package com.skax.davis.ui.debug;

import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.chat.view.ChatContentView;

public class ViewDebug {
	
	private ChatContentView chatView;
	private ChatWebSocketManager websocketManager;
	
	public ViewDebug(ChatContentView chatView, ChatWebSocketManager websocketManager) {
		this.chatView = chatView;
		this.websocketManager = websocketManager;
	}
	
	public void checkView() {

		/***************************************************
		 * 자동 전달 메시지 테스트 (NEW SPEC)
		 ***************************************************/

		// stream_start test
		String streamStartMessage = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_start\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.962724+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"message\": \"stream started\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamStartMessage);

		try {
			Thread.sleep(500);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}

		// stream_chunk test 1
		String streamChunkMessage1 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n# planner agent started\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage1);

		
		String toolCallMsg = "{\"kind\":\"chat\",\"action\":\"stream_chunk\",\"replyTo\":\"c87095f9-4bdd-43a9-a5a0-279d9e496450\",\"data\":{\"messageType\":\"tool_call\",\"message\":\"file_search 실행 중...\",\"toolName\":\"file_search\",\"toolArgs\":{\"query\":\"BubbleSort.java\",\"max_results\":5},\"toolCallId\":\"ba9d849a-0a71-4dfa-ae6a-f3aa1cff4985\"},\"streamId\":\"3010c5d7841c462996691990c86d7128\",\"timestamp\":\"2025-10-01T02:02:29.049032+00:00\"}";
		this.websocketManager.testMessage(toolCallMsg);
		
		
		try {
			Thread.sleep(1000);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}
		
		
		String toolResultMsg = "{\"kind\":\"chat\",\"action\":\"stream_chunk\",\"replyTo\":\"c87095f9-4bdd-43a9-a5a0-279d9e496450\",\"data\":{\"messageType\":\"tool_result\",\"message\":\"file_search completed\",\"toolName\":\"file_search\",\"result\":{\"content\":[\"검색 결과가 없습니다.\"]},\"toolCallId\":\"ba9d849a-0a71-4dfa-ae6a-f3aa1cff4985\",\"success\":true,\"error\":null},\"streamId\":\"3010c5d7841c462996691990c86d7128\",\"timestamp\":\"2025-10-01T02:02:29.051824+00:00\"}";
		this.websocketManager.testMessage(toolResultMsg);
		
		
		try {
			Thread.sleep(1000);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}
		
		
		// stream_chunk test msg1
		String streamChunkMessage_msg0 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n일단 하나 보시고,\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_msg0);
		
		
		// stream_chunk test codeblock1
		String streamChunkMessage_codeblock1 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n```java\\npublic class TestCode {\\n private final int GO = 1; \\n}\\n ```\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_codeblock1);
		
		try {
			Thread.sleep(1000);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}
		
		// stream_chunk test code1
		String streamChunkMessage_code1 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n코드 가이드 1\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_code1);

		
		
		
		// agent_task_start test
		String agentTaskStartMessage = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\",\n" +
		"  \"timestamp\": \"2025-09-22T10:00:16.706540+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"agent_task_start\",\n" +
		"    \"message\": \"코드 분석 작업을 시작합니다...\",\n" +
		"    \"agentName\": \"code_analyzer\",\n" +
		"    \"taskDescription\": \"Java 소스코드 구조 분석 및 의존성 파악\",\n" +
		"    \"taskId\": \"task-3f9b9ea26ae5437a93ce61457cab654b\",\n" +
		"    \"taskParams\": {\n" +
		"      \"target_path\": \"src/main/java/nexbank/xyz\",\n" +
		"      \"analysis_depth\": \"deep\"\n" +
		"    }\n" +
		"  }\n" +
		"}";
		this.websocketManager.testMessage(agentTaskStartMessage);

		
		try {
			Thread.sleep(1000);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}
		
		// agent_task_end test
		String agentTaskEndMessage = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\",\n" +
		"  \"timestamp\": \"2025-09-22T10:00:18.450320+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"agent_task_end\",\n" +
		"    \"message\": \"코드 분석 작업이 완료되었습니다.\",\n" +
		"    \"agentName\": \"code_analyzer\",\n" +
		"    \"taskId\": \"task-3f9b9ea26ae5437a93ce61457cab654b\",\n" +
		"    \"result\": {\n" +
		"      \"analyzed_files\": 15,\n" +
		"      \"dependencies_found\": 8,\n" +
		"      \"issues_detected\": 2\n" +
		"    },\n" +
		"    \"success\": true,\n" +
		"    \"error\": \"\",\n" +
		"    \"duration\": 1.743\n" +
		"  }\n" +
		"}";
		this.websocketManager.testMessage(agentTaskEndMessage);

		//code_diff type test (new spec)
		String newCodeDiffMessage1 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\",\n" +
		"  \"timestamp\": \"2025-09-22T10:00:19.120450+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"code_diff\",\n" +
		"    \"message\": \"소스코드가 수정되었습니다.\",\n" +
		"    \"filePath\": \"test/src/main/java/nexbank/xyz/xyzac/FUBranchManager.java\",\n" +
		"    \"modifiedCode\": \"public class FUBranchManager {\\n    private String branchCode;\\n    private String branchName;\\n    private String regionCode;\\n    private Logger logger;\\n    private DatabaseConnection dbConnection;\\n    private CacheManager cacheManager;\\n    private ValidationService validationService;\\n    private AuditLogger auditLogger;\\n    \\n    public FUBranchManager(String branchCode) {\\n        this.branchCode = branchCode;\\n        this.logger = LoggerFactory.getLogger(FUBranchManager.class);\\n        this.dbConnection = new DatabaseConnection();\\n        this.cacheManager = CacheManager.getInstance();\\n        this.validationService = new ValidationService();\\n        this.auditLogger = new AuditLogger();\\n    }\\n    \\n    public void process() {\\n        logger.debug(\\\"Processing branch: \\\" + branchCode);\\n        try {\\n            validateBranchCode();\\n            loadBranchData();\\n            performBusinessLogic();\\n            updateCache();\\n            auditLogger.log(\\\"Branch processed successfully: \\\" + branchCode);\\n        } catch (ValidationException e) {\\n            logger.error(\\\"Validation failed for branch: \\\" + branchCode, e);\\n            throw new BranchProcessingException(\\\"Failed to process branch\\\", e);\\n        } catch (Exception e) {\\n            logger.error(\\\"Unexpected error processing branch: \\\" + branchCode, e);\\n            rollback();\\n            throw new BranchProcessingException(\\\"Unexpected error occurred\\\", e);\\n        }\\n    }\\n    \\n    private void validateBranchCode() throws ValidationException {\\n        if (branchCode == null || branchCode.trim().isEmpty()) {\\n            throw new ValidationException(\\\"Branch code cannot be null or empty\\\");\\n        }\\n        if (!validationService.isValidBranchCode(branchCode)) {\\n            throw new ValidationException(\\\"Invalid branch code format: \\\" + branchCode);\\n        }\\n        logger.debug(\\\"Branch code validation passed\\\");\\n    }\\n    \\n    private void loadBranchData() {\\n        String cachedData = cacheManager.get(branchCode);\\n        if (cachedData != null) {\\n            logger.debug(\\\"Loading branch data from cache\\\");\\n            parseBranchData(cachedData);\\n        } else {\\n            logger.debug(\\\"Loading branch data from database\\\");\\n            String data = dbConnection.queryBranchData(branchCode);\\n            parseBranchData(data);\\n            cacheManager.put(branchCode, data);\\n        }\\n    }\\n    \\n    private void parseBranchData(String data) {\\n        // Parse JSON or XML data\\n        this.branchName = extractField(data, \\\"branchName\\\");\\n        this.regionCode = extractField(data, \\\"regionCode\\\");\\n        logger.debug(\\\"Branch data parsed: \\\" + branchName);\\n    }\\n    \\n    private String extractField(String data, String fieldName) {\\n        // Simple field extraction logic\\n        return data.contains(fieldName) ? data.split(fieldName)[1].split(\\\",\\\")[0] : \\\"\\\";\\n    }\\n    \\n    private void performBusinessLogic() {\\n        logger.debug(\\\"Executing business logic for branch: \\\" + branchName);\\n        calculateMetrics();\\n        applyBusinessRules();\\n        generateReports();\\n    }\\n    \\n    private void calculateMetrics() {\\n        logger.debug(\\\"Calculating branch metrics\\\");\\n        // Complex calculation logic here\\n    }\\n    \\n    private void applyBusinessRules() {\\n        logger.debug(\\\"Applying business rules\\\");\\n        // Business rule engine logic\\n    }\\n    \\n    private void generateReports() {\\n        logger.debug(\\\"Generating reports for branch\\\");\\n        // Report generation logic\\n    }\\n    \\n    private void updateCache() {\\n        logger.debug(\\\"Updating cache for branch: \\\" + branchCode);\\n        cacheManager.invalidate(branchCode);\\n    }\\n    \\n    private void rollback() {\\n        logger.warn(\\\"Rolling back changes for branch: \\\" + branchCode);\\n        // Rollback logic\\n    }\\n    \\n    public String getBranchCode() {\\n        return branchCode;\\n    }\\n    \\n    public void setBranchCode(String branchCode) {\\n        this.branchCode = branchCode;\\n    }\\n    \\n    public String getBranchName() {\\n        return branchName;\\n    }\\n    \\n    public String getRegionCode() {\\n        return regionCode;\\n    }\\n}\",\n" +
		"    \"originalCode\": \"public class FUBranchManager {\\n    private String branchCode;\\n    \\n    public void process() {\\n        // old implementation\\n    }\\n}\",\n" +
		"    \"diff\": \"@@ -1,6 +1,8 @@\\n public class FUBranchManager {\\n     private String branchCode;\\n+    private Logger logger;\\n     \\n     public void process() {\\n-        // old implementation\\n+        logger.debug(\\\\\\\"Processing branch: \\\\\\\" + branchCode);\\n+        // new implementation\\n     }\\n }\"\n" +
		"  }\n" +
		"}";
		this.websocketManager.testMessage(newCodeDiffMessage1);

		
		// stream_chunk test code2
		String streamChunkMessage_code2 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n코드 가이드 2\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_code2);
		
		//code_diff type test 2 (new spec)
		String newCodeDiffMessage2 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\",\n" +
		"  \"timestamp\": \"2025-01-27T12:01:00Z\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"code_diff\",\n" +
		"    \"message\": \"CSS 파일이 수정되었습니다.\",\n" +
		"    \"filePath\": \"test\\\\css\\\\dark2.min.css\",\n" +
		"    \"modifiedCode\": \".dark-theme { background: #1e1e1e; color: #ffffff; }\"\n" +
		"  }\n" +
		"}";
		this.websocketManager.testMessage(newCodeDiffMessage2);
		
		
		// stream_chunk test msg1
		String streamChunkMessage_msg1 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n코드를 리뷰하세요...\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_msg1);


		// Markdown link test 1 - Single link
		String markdownLinkMessage1 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n자세한 내용은 [위키백과](https://ko.wikipedia.org/wiki/%EB%B2%84%EB%B8%94_%EC%A0%95%EB%A0%AC)를 참고하세요.\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(markdownLinkMessage1);

		try {
			Thread.sleep(500);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}

		// Markdown link test 2 - Multiple links
		String markdownLinkMessage2 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n참고 자료:\\n- [Eclipse 공식 문서](https://www.eclipse.org/documentation/)\\n- [Java API 문서](https://docs.oracle.com/en/java/)\\n- [GitHub Repository](https://github.com/)\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(markdownLinkMessage2);

		try {
			Thread.sleep(500);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}

		// Markdown link test 3 - Mixed content with links
		String markdownLinkMessage3 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n더 많은 정보는 [Google](https://www.google.com)에서 검색하거나, [Stack Overflow](https://stackoverflow.com)를 활용하세요. 또한 [Mozilla Developer Network](https://developer.mozilla.org)도 좋은 리소스입니다.\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(markdownLinkMessage3);

		try {
			Thread.sleep(500);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}


		// stream_chunk test codeblock2
		String streamChunkMessage_codeblock2 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n```java\\nimport java.util.HashMap;\\n\\npublic class SuggestCode extends HashMap {\\n public final boolean FLAG = true;\\n }\\n ```\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_codeblock2);
		
		
		// stream_chunk test msg2
		String streamChunkMessage_msg2 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\na여기서 코드 2개\\n```java\\na\\nb\\n```\\n\\n```cpp\\nc\\nd\\n```\\n\\n되었다....\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_msg2);
		
		// stream_chunk test msg3
		String streamChunkMessage_msg3 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n이제 끝납니다....\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_msg3);
		
		
		// stream_chunk test 2
		String streamChunkMessage2 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:15.453027+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"```\\n\\n```markdown\\naaaaaaaaaaaaaaaaa\\nbbbbbbbbbbbbb\\n```\\n🤖 워크플로우 실행 완료\"\n" +
		//"    \"message\": \"```\\n```markdown\\naaaaaaaaaaaaaaaaa\\nbbbbbbbbbbbbb\\n```\\n🤖 워크플로우 실행 완료\"\n" +	// invalid case
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage2);

		try {
			Thread.sleep(500);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}

		// stream_end test
		String streamEndMessage = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_end\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:15.453696+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"message\": \"done\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamEndMessage);

		// error type test (NEW SPEC)
		String errorMessage = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"error\",\n" +
		"  \"data\": {\n" +
		"    \"code\": \"BAD_REQUEST\",\n" +
		"    \"message\": \"테스트 에러가 발생했습니다. 요청을 다시 확인해주세요.\",\n" +
		"    \"details\": {\n" +
		"      \"errorType\": \"TEST_ERROR\",\n" +
		"      \"stackTrace\": \"Test error for demonstration\",\n" +
		"      \"timestamp\": \"2025-09-22T09:58:41.913617+00:00\"\n" +
		"    }\n" +
		"  }\n" +
		"}";
		this.websocketManager.testMessage(errorMessage);


	
	}

}
