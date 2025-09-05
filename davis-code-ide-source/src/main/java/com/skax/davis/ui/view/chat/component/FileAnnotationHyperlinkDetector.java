package com.skax.davis.ui.view.chat.component;

import org.eclipse.core.resources.IResource;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.hyperlink.IHyperlink;
import org.eclipse.jface.text.hyperlink.URLHyperlink;
import org.eclipse.lsp4e.LSPEclipseUtils;
import org.eclipse.lsp4j.Location;
import org.eclipse.mylyn.internal.wikitext.ui.viewer.AnnotationHyperlinkDetector;

public class FileAnnotationHyperlinkDetector extends AnnotationHyperlinkDetector {
	
	protected IHyperlink createUrlHyperlink(IRegion region, String href) {
		return new FileHyperlink(region, href);
	}

	private class FileHyperlink extends URLHyperlink {
		
		public FileHyperlink(IRegion region, String urlString) {
			super(region, LSPEclipseUtils.toUri(urlString).toString());
		}

		public void open() {
			String urlString = this.getURLString();
			if (urlString.startsWith("file://")) {
				IResource targetResource = LSPEclipseUtils.findResourceFor(urlString);
				if (targetResource != null && targetResource.getType() == 1) {
					Location location = new Location();
					location.setUri(urlString);
					LSPEclipseUtils.openInEditor(location);
					return;
				}
			}
			super.open();
		}
	}
	
}
