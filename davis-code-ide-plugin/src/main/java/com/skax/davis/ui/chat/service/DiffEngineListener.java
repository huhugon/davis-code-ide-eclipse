package com.skax.davis.ui.chat.service;

import java.util.Map;

import com.skax.davis.ui.diff.model.ApplyFileContentNotification;
import com.skax.davis.ui.diff.model.ChangeSetInfo;

public interface DiffEngineListener {
    void onChangeSetParsed(ChangeSetInfo changeSet);
    void onFileContentReceived(ApplyFileContentNotification notification);
    void onConflictDetected(Map<String, Object> data);
}
