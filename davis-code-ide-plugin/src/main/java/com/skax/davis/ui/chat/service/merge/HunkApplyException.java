package com.skax.davis.ui.chat.service.merge;

/**
 * HunkApplier 검증 또는 적용 실패 시 발생하는 예외.
 * 로그만으로 재현할 수 있도록 파일 경로, hunk ID, 실패 위치, 기대/실제 content를 포함한다.
 */
public class HunkApplyException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String filePath;
    private final String hunkId;
    private final int failedLineNumber;
    private final String expectedContent;
    private final String actualContent;

    public HunkApplyException(String filePath,
                              String hunkId,
                              int failedLineNumber,
                              String expectedContent,
                              String actualContent,
                              String reason) {
        super(buildMessage(filePath, hunkId, failedLineNumber, expectedContent, actualContent, reason));
        this.filePath = filePath;
        this.hunkId = hunkId;
        this.failedLineNumber = failedLineNumber;
        this.expectedContent = expectedContent;
        this.actualContent = actualContent;
    }

    private static String buildMessage(String filePath, String hunkId, int lineNumber,
                                       String expected, String actual, String reason) {
        return "[" + reason + "] file=" + filePath
            + ", hunk=" + hunkId
            + ", line=" + lineNumber
            + ", expected=" + quote(expected)
            + ", actual=" + quote(actual);
    }

    private static String quote(String s) {
        if (s == null) return "null";
        return "\"" + s.replace("\n", "\\n") + "\"";
    }

    public String getFilePath() { return filePath; }
    public String getHunkId() { return hunkId; }
    public int getFailedLineNumber() { return failedLineNumber; }
    public String getExpectedContent() { return expectedContent; }
    public String getActualContent() { return actualContent; }
}
