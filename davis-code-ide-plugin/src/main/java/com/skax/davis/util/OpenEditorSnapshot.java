package com.skax.davis.util;

import org.eclipse.core.resources.IFile;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.IURIEditorInput;

/** Collect file-backed editor state without requiring an active OSGi logger. */
final class OpenEditorSnapshot {
    static void collect(EditorInfoExtractor.EditorInfo info, IEditorInput input, boolean dirty) {
        String filePath = null;
        if (input instanceof IFileEditorInput) {
            IFile file = ((IFileEditorInput) input).getFile();
            if (file != null && file.getLocation() != null) {
                filePath = file.getLocation().toOSString().replace('\\', '/');
            }
        } else if (input instanceof IURIEditorInput) {
            java.net.URI uri = ((IURIEditorInput) input).getURI();
            if (uri != null && "file".equalsIgnoreCase(uri.getScheme())) {
                try {
                    filePath = java.nio.file.Paths.get(uri).toAbsolutePath().normalize()
                            .toString().replace('\\', '/');
                } catch (IllegalArgumentException ignored) {
                    // Non-local or unsupported file URI: no filesystem path to report.
                }
            }
        }
        if (filePath != null) {
            info.openEditors.add(new EditorInfoExtractor.OpenEditor(filePath));
            if (dirty) info.dirtyFiles.add(filePath);
        }
    }

}
