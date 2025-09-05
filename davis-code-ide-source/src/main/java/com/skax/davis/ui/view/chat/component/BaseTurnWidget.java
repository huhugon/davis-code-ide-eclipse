package com.skax.davis.ui.view.chat.component;

import org.apache.commons.lang3.StringUtils;
import org.eclipse.jface.text.Document;
import org.eclipse.jface.text.source.SourceViewer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.skax.davis.ui.service.ChatServiceManager;
import com.skax.davis.ui.util.SwtUtils;
import com.skax.davis.ui.util.UiUtils;

public abstract class BaseTurnWidget extends Composite {
	
	protected static final String CODE_BLOCK_ANNOTATION = "```";
	
	private static final Logger logger = LoggerFactory.getLogger(BaseTurnWidget.class);
	
	protected ChatServiceManager serviceManager = null;
	protected SourceViewer currentTextBlock = null;
	protected SourceViewerComposite currentCodeBlock = null;
	
	protected StringBuilder messageBuffer = new StringBuilder();
	protected StringBuilder mdContentBuilder = new StringBuilder();
	
	private boolean inThinkBlock = false;
	private boolean thinkingDisplayed = false;
	
	protected boolean inCodeBlock = false;
	protected boolean isDavis = false;
	protected String turnId = null;
	protected int codeBlockIndex = 0;
	protected Image icon = null;
	protected Font boldFont = null;

	protected BaseTurnWidget(Composite parent, int style, ChatServiceManager serviceManager, String turnId, boolean isDavis) {
		super(parent, style);
		
		this.serviceManager = serviceManager;
		this.isDavis = isDavis;
		this.turnId = turnId;
		this.codeBlockIndex = 1;
		
		GridLayout gl = new GridLayout(1, true);
		gl.marginRight = 5;
		gl.marginLeft = 5;
		this.setLayout(gl);
		this.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));
		
		this.createContent();
		this.layout();
	}

	public String getTurnId() {
		return this.turnId;
	}

	private void createContent() {
		Composite cmpTitle = new Composite(this, SWT.NONE);
		GridLayout titleLayout = new GridLayout(2, false);
		titleLayout.marginLeft = -5;
		cmpTitle.setLayout(titleLayout);
		cmpTitle.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));
		
//		AvatarService avatarService = this.serviceManager.getAvatarService();
		this.icon = UiUtils.buildImageFromPngPath("/icons/chat/server_avatar.png");
		Label lblAvatar = this.createAvatarLabel(cmpTitle);
		lblAvatar.setImage(this.icon);
		
		Label lblRoleName = new Label(cmpTitle, SWT.NONE);
		String name = this.getRoleName();
		lblRoleName.setText(name);
		
		if (this.boldFont == null) {
			this.boldFont = UiUtils.getBoldFont(this.getDisplay(), lblRoleName.getFont());
		}

		GridData roleNameGridData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		roleNameGridData.horizontalIndent = 0;
		lblRoleName.setLayoutData(roleNameGridData);
		lblRoleName.setFont(this.boldFont);
		lblRoleName.addDisposeListener((e) -> {
			this.boldFont.dispose();
		});
	}

//	protected abstract Image getAvatar(AvatarService var1);

	protected abstract String getRoleName();

	protected abstract Label createAvatarLabel(Composite var1);

	protected abstract void createTextBlock();

	public void appendMessage(String message) {
		if (!StringUtils.isEmpty(message)) {
			this.messageBuffer.append(message);

			// 완성된 라인 처리
			int newlineIndex = 0;
			while ((newlineIndex = this.messageBuffer.indexOf("\n")) != -1) {
				logger.debug("message=================={}", messageBuffer.toString());
				
				String line = this.messageBuffer.substring(0, newlineIndex + 1);
				this.messageBuffer.delete(0, newlineIndex + 1);
				this.processMessageLine(line);
			}
			
			this.displayCurrentBuffer();
		}
	}
	
	private void displayCurrentBuffer() {
	    if (this.messageBuffer.length() > 0 && !this.inCodeBlock) {	// 코드블록 중일 때는 실시간 표시 안 함
	        String currentContent = this.messageBuffer.toString();
	        
	        // <think> 블록 시작 감지
	        if (currentContent.trim().startsWith("<think>") && !this.inThinkBlock) {
	            this.inThinkBlock = true;
	            if (!this.thinkingDisplayed) {
	                if (this.currentTextBlock == null) {
	                    this.createTextBlock();
	                }
	                this.appendTextToTextViewer("Thinking...");
	                this.thinkingDisplayed = true;
	            }
	            return;
	        }
	        
	        // <think> 블록 종료 감지
	        if (currentContent.trim().endsWith("</think>") && this.inThinkBlock) {
	            this.inThinkBlock = false;
	            this.thinkingDisplayed = false;
	            return;
	        }
	        
	        if (this.inCodeBlock) {
	            // 코드 블록 내부: 라인 단위로 코드 뷰어에 추가
	            if (this.currentCodeBlock != null) {
	                this.appendTextToSourceViewer(currentContent);
	            }
	        } else {
	            // 일반 텍스트: <think> 블록 외부만 표시
	            if (!this.inThinkBlock) {
	                if (this.currentTextBlock == null) {
	                    this.createTextBlock();
	                }
	                String tempContent = this.mdContentBuilder.toString() + currentContent;
	                this.appendTextToTextViewer(tempContent);
	            }
	        }
	    }
	}
	
	private void processMessageLine(String line) {
		SwtUtils.invokeOnDisplayThread(() -> {
			String trimmed = line.trim();
			
	        // <think> 블록 처리
	        if (trimmed.startsWith("<think>")) {
	            this.inThinkBlock = true;
	            if (!this.thinkingDisplayed) {
	                if (this.currentTextBlock == null) {
	                    this.createTextBlock();
	                }
	                this.appendTextToTextViewer("Thinking...");
	                this.thinkingDisplayed = true;
	            }
	            return;
	        } else if (trimmed.endsWith("</think>")) {
	            this.inThinkBlock = false;
	            this.thinkingDisplayed = false;
	            return;
	        }

	        // 코드 블록 시작/종료 감지
	        if (trimmed.startsWith(CODE_BLOCK_ANNOTATION)) {
	            if (this.inCodeBlock) {
	                // 코드 블록 종료
	                this.inCodeBlock = false;
	                this.currentCodeBlock = null;
	            } else {
	                // 코드 블록 시작
	                this.inCodeBlock = true;
	                this.mdContentBuilder.setLength(0);
	                this.currentTextBlock = null;
	                
	                // 언어 추출
	                String language = "plaintext";
	                if (trimmed.length() > 3) {
	                    language = trimmed.substring(3).trim();
	                    if (language.isEmpty()) {
	                        language = "plaintext";
	                    }
	                }

	                this.createCodeBlock(language);
	            }
	            
	            return;
	        } 
	        
	        if (this.inCodeBlock) {
	            // 코드 블럭 내부
	            if (this.currentCodeBlock == null) {
	                this.createCodeBlock("plaintext");
	            }
	            
	            this.appendTextToSourceViewer(line);
	            return;
	        } 
	        
        	// 일반 텍스트: <think> 블록 외부만 처리
        	if (!this.inThinkBlock) {
                if (this.currentTextBlock == null) {
                    this.createTextBlock();
                }
                this.mdContentBuilder.append(line);
                this.appendTextToTextViewer(this.mdContentBuilder.toString());
        	}

		}, this);
	}

	private void appendTextToSourceViewer(String text) {
		if (this.currentCodeBlock == null) {
			logger.error("source viewer is null to append text");
		} else {
			this.currentCodeBlock.setText(text);
		}
	}

	private void appendTextToTextViewer(String text) {
		if (this.currentTextBlock == null) {
			this.createTextBlock();
		}

		if (this.currentTextBlock instanceof ChatMarkupViewer) {
			((ChatMarkupViewer) this.currentTextBlock).setMarkup(text);
		} else {
			this.currentTextBlock.setDocument(new Document(text));
		}
	}

	private void createCodeBlock(String language) {
		SourceViewerComposite codeBlock = new SourceViewerComposite(this, 2048, language, this.turnId, this.codeBlockIndex);
		
		this.addDisposeListener((e) -> {
			codeBlock.dispose();
		});
		
		codeBlock.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		codeBlock.layout();
		
		this.currentCodeBlock = codeBlock;
		this.codeBlockIndex++;
	}

	public void notifyTurnEnd() {
		if (this.messageBuffer.length() > 0) {
	        // 불완전한 코드 블록이 있다면 강제로 닫기
	        if (this.inCodeBlock) {
	            this.messageBuffer.append("\n```\n");
	        }

	        this.processMessageLine(this.messageBuffer.toString());
			this.messageBuffer.setLength(0);
		}
	}

	public void dispose() {
		if (this.messageBuffer != null) {
			this.messageBuffer.setLength(0);
		}

		if (this.mdContentBuilder != null) {
			this.mdContentBuilder.setLength(0);
		}

		super.dispose();
	}
	
}
