package com.skax.davis.ui.chat.service.merge.support;

import java.util.ArrayList;
import java.util.List;

import com.skax.davis.ui.diff.model.ChangeSetInfo;
import com.skax.davis.ui.diff.model.FileDiffInfo;
import com.skax.davis.ui.diff.model.HunkInfo;

/**
 * 테스트용 ChangeSetInfo 빌더.
 */
public class ChangeSetBuilder {

    private final String id;
    private final List<FileDiffInfo> files = new ArrayList<>();

    private ChangeSetBuilder(String id) {
        this.id = id;
    }

    public static ChangeSetBuilder of(String id) {
        return new ChangeSetBuilder(id);
    }

    public ChangeSetBuilder file(String fileId, String path, String originalCode, HunkInfo... hunks) {
        FileDiffInfo f = new FileDiffInfo();
        f.setId(fileId);
        f.setPath(path);
        f.setOperation("modify");
        f.setOriginalCode(originalCode);
        List<HunkInfo> hunkList = new ArrayList<>();
        for (HunkInfo h : hunks) hunkList.add(h);
        f.setHunks(hunkList);
        files.add(f);
        return this;
    }

    public ChangeSetInfo build() {
        ChangeSetInfo cs = new ChangeSetInfo();
        cs.setId(id);
        cs.setFiles(new ArrayList<>(files));
        int total = 0;
        for (FileDiffInfo f : files) total += f.getHunks().size();
        cs.setTotalHunks(total);
        return cs;
    }
}
