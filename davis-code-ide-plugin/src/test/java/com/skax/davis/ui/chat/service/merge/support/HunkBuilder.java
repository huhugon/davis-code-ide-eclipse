package com.skax.davis.ui.chat.service.merge.support;

import java.util.ArrayList;
import java.util.List;

import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.HunkHeaderInfo;
import com.skax.davis.ui.diff.model.HunkInfo;

/**
 * 테스트에서 HunkInfo를 가독성 있게 조립하기 위한 빌더.
 *
 * 사용 예:
 *   HunkInfo hunk = HunkBuilder.of("h1")
 *       .context(1, 1, "A")
 *       .delete(2, "B")
 *       .insert(2, "X")
 *       .context(3, 3, "C")
 *       .build();
 */
public class HunkBuilder {

    private final String id;
    private final List<ChangeInfo> changes = new ArrayList<>();

    private HunkBuilder(String id) {
        this.id = id;
    }

    public static HunkBuilder of(String id) {
        return new HunkBuilder(id);
    }

    public HunkBuilder context(int oldLine, int newLine, String content) {
        return addChange("context", oldLine, newLine, content);
    }

    public HunkBuilder delete(int oldLine, String content) {
        return addChange("delete", oldLine, null, content);
    }

    public HunkBuilder insert(int newLine, String content) {
        return addChange("insert", null, newLine, content);
    }

    private HunkBuilder addChange(String type, Integer oldLine, Integer newLine, String content) {
        ChangeInfo ci = new ChangeInfo();
        ci.setType(type);
        ci.setOldLineNumber(oldLine);
        ci.setNewLineNumber(newLine);
        ci.setContent(content);
        changes.add(ci);
        return this;
    }

    public HunkInfo build() {
        HunkInfo hunk = new HunkInfo();
        hunk.setId(id);
        hunk.setStatus("pending");
        HunkHeaderInfo header = new HunkHeaderInfo();
        hunk.setHeader(header);
        hunk.setChanges(new ArrayList<>(changes));
        return hunk;
    }
}
