package com.skax.davis.ui.chat.protocol;

/**
 * Constants for Chat domain actions
 */
public class ChatAction {

    /** Client requests chat message */
    public static final String CHAT_REQUEST = "chat_request";

    /** Server indicates streaming start */
    public static final String STREAM_START = "stream_start";

    /** Server sends streaming chunk */
    public static final String STREAM_CHUNK = "stream_chunk";

    /** Server indicates streaming end */
    public static final String STREAM_END = "stream_end";

    /** Client requests streaming cancellation */
    public static final String STREAM_CANCEL = "stream_cancel";

    /** Server sends code diff information */
    public static final String CODE_DIFF = "code_diff";

    /** Server sends acknowledgment */
    public static final String ACK = "ack";

    /** Error occurred */
    public static final String ERROR = "error";

    private ChatAction() {
        // Utility class - prevent instantiation
    }
}