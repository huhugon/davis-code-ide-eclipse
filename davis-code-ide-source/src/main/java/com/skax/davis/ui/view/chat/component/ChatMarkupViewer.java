package com.skax.davis.ui.view.chat.component;

import java.io.StringWriter;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.hyperlink.IHyperlinkDetector;
import org.eclipse.jface.text.hyperlink.MultipleHyperlinkPresenter;
import org.eclipse.jface.text.source.AnnotationModel;
import org.eclipse.jface.text.source.IVerticalRuler;
import org.eclipse.mylyn.wikitext.markdown.MarkdownLanguage;
import org.eclipse.mylyn.wikitext.parser.DocumentBuilder;
import org.eclipse.mylyn.wikitext.parser.builder.HtmlDocumentBuilder;
import org.eclipse.mylyn.wikitext.ui.viewer.MarkupViewer;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Composite;

class ChatMarkupViewer extends MarkupViewer {
	
	public ChatMarkupViewer(Composite parent, int styles) {
		super(parent, (IVerticalRuler) null, styles);
		
		this.setMarkupLanguage(new MarkdownLanguage());
		this.setDisplayImages(false);
		
	    IHyperlinkDetector[] hyperlinkDetectors = new IHyperlinkDetector[]{new FileAnnotationHyperlinkDetector()};
		this.setHyperlinkDetectors(hyperlinkDetectors, 0);
		
		MultipleHyperlinkPresenter hyperlinkPresenter = new MultipleHyperlinkPresenter((RGB) null);
		this.setHyperlinkPresenter(hyperlinkPresenter);
	}

	public void setMarkup(String source) {
		try {
	        if (containsTable(source)) {
	            // 테이블이 있는 경우만 전처리로 HTML 테이블 변환
	            String processedSource = convertTablesToHtml(source);
	            String htmlText = this.computeHtml(processedSource);
	            this.setHtml(htmlText);
	        } else {
	            // 테이블이 없으면 기존 Mylyn 그대로 사용
	            String htmlText = this.computeHtml(source);
	            this.setHtml(htmlText);
	        }
	        
	        this.setTextPresentation(this.getTextPresentation());
			
		} catch (Throwable var3) {
			if (this.getTextPresentation() != null) {
				this.getTextPresentation().clear();
			}

			this.setDocumentNoMarkup(new Document(source), new AnnotationModel());
		}
	}

	private boolean containsTable(String markdown) {
	    // 간단한 테이블 감지
	    return markdown.contains("|") && 
	           markdown.matches("(?s).*\\|.*\\n\\|[\\s\\-\\|:]+\\|.*");
	}

	private String computeHtml(String markupContent) {
		StringWriter out = new StringWriter();
		HtmlDocumentBuilder builder = new HtmlDocumentBuilder(out);
		builder.setFilterEntityReferences(true);
		this.getParser().setBuilder(builder);
		this.getParser().parse(markupContent);
		this.getParser().setBuilder((DocumentBuilder) null);
		return out.toString();
	}
	
	private String convertTablesToHtml(String markdown) {
	    Pattern tablePattern = Pattern.compile(
	        "(?m)^\\|(.+)\\|\\s*\\n\\|([\\s\\-\\|:]+)\\|\\s*\\n((?:^\\|.+\\|\\s*\\n?)*)"
	    );
	    
	    Matcher matcher = tablePattern.matcher(markdown);
	    StringBuffer result = new StringBuffer();
	    
	    while (matcher.find()) {
	        String headerRow = matcher.group(1);
	        String dataRows = matcher.group(3);
	        
	        StringBuilder html = new StringBuilder();
	        html.append("<table border=\"3\" cellpadding=\"10\" cellspacing=\"1\" width=\"100%\">\n");
	        
	        // 헤더 처리
	        html.append("<thead><tr>");
	        String[] headers = headerRow.split("\\|");
	        for (String header : headers) {
	            String trimmed = header.trim();
	            if (!trimmed.isEmpty()) {
	            	html.append("<th bgcolor=\"#E0E0E0\">")
	                    .append(trimmed)
	                    .append("</th>");
	            }
	        }
	        html.append("</tr></thead>\n");
	        
	        // 데이터 행 처리
	        html.append("<tbody>");
	        String[] rows = dataRows.trim().split("\\n");
	        for (String row : rows) {
	            if (row.trim().startsWith("|") && row.trim().endsWith("|")) {
	                html.append("<tr>");
	                String[] cells = row.substring(1, row.length() - 1).split("\\|");
	                for (String cell : cells) {
	                    String trimmed = cell.trim();
	                    html.append("<td>")
	                        .append(trimmed)
	                        .append("</td>");
	                }
	                html.append("</tr>");
	            }
	        }
	        html.append("</tbody></table>\n");
	        
	        matcher.appendReplacement(result, Matcher.quoteReplacement(html.toString()));
	    }
	    
	    matcher.appendTail(result);
	    return result.toString();
	}	
}
