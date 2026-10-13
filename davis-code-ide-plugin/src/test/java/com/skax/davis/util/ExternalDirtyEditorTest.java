package com.skax.davis.util;

import java.lang.reflect.Proxy;
import java.net.URI;
import org.eclipse.ui.IURIEditorInput;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExternalDirtyEditorTest {
    private IURIEditorInput input(String uri) {
        return (IURIEditorInput) Proxy.newProxyInstance(IURIEditorInput.class.getClassLoader(),
                new Class<?>[]{IURIEditorInput.class}, (proxy, method, args) ->
                method.getName().equals("getURI") ? URI.create(uri) : null);
    }

    @Test void recordsUnsavedExternalFileWithoutWorkspaceResource() {
        var info = new EditorInfoExtractor.EditorInfo();
        OpenEditorSnapshot.collect(info, input(java.nio.file.Paths.get(System.getProperty("java.io.tmpdir"), "reports", "my report.txt").toUri().toString()), true);
        assertEquals(1, info.openEditors.size());
        assertEquals(info.openEditors.get(0).filePath, info.dirtyFiles.get(0));
        assertTrue(info.dirtyFiles.get(0).endsWith("/reports/my report.txt"));
    }

    @Test void savedAndNonFileEditorsDoNotCreateDirtyFileEntries() {
        var info = new EditorInfoExtractor.EditorInfo();
        OpenEditorSnapshot.collect(info, input(java.nio.file.Paths.get(System.getProperty("java.io.tmpdir"), "reports", "report.txt").toUri().toString()), false);
        OpenEditorSnapshot.collect(info, input("https://example.invalid/report"), true);
        assertEquals(1, info.openEditors.size());
        assertTrue(info.dirtyFiles.isEmpty());
    }
}
