package com.skax.davis.ui.chat.protocol;

public class DiffAction {
    public static final String DIFF_PARSE = "diff_parse";
    public static final String DIFF_VALIDATE = "diff_validate";
    public static final String HUNK_DECIDE = "hunk_decide";
    public static final String CHANGESET_APPLY = "changeset_apply";
    public static final String CHANGESET_ROLLBACK = "changeset_rollback";

    private DiffAction() {}
}
