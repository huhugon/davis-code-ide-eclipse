package com.skax.davis.ui.board;

import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IPersistableElement;

/**
 * DC-993: 공지 게시판 에디터 입력.
 *
 * <p>게시판은 논리적으로 단일 표면이므로 {@link #equals}/{@link #hashCode}를 상수로 두어 항상 동일
 * 입력으로 취급한다. 이렇게 하면 {@link org.eclipse.ui.IWorkbenchPage#openEditor}가 이미 열려 있는
 * 에디터를 재사용(새 탭을 만들지 않음)하고, 호출부가 최신 공지 URL 로 갱신한다. board 원본 URL/공지
 * id 는 인스턴스에 실어 나르되 identity 에는 포함하지 않는다.
 */
public class BoardEditorInput implements IEditorInput {

	private static final String NAME = "공지 게시판";

	private final String boardUrl;
	private final String licenseKey;

	public BoardEditorInput(String boardUrl, String licenseKey) {
		this.boardUrl = boardUrl;
		this.licenseKey = licenseKey;
	}

	public String getBoardUrl() {
		return boardUrl;
	}

	public String getLicenseKey() {
		return licenseKey;
	}

	@Override
	public boolean exists() {
		return false;
	}

	@Override
	public ImageDescriptor getImageDescriptor() {
		return ImageDescriptor.getMissingImageDescriptor();
	}

	@Override
	public String getName() {
		return NAME;
	}

	@Override
	public IPersistableElement getPersistable() {
		// 세션 저장/복원 대상 아님(공지 URL·라이선스 키를 영속화하지 않는다).
		return null;
	}

	@Override
	public String getToolTipText() {
		return NAME;
	}

	@Override
	public <T> T getAdapter(Class<T> adapter) {
		return null;
	}

	/**
	 * 게시판은 단일 표면이므로 모든 BoardEditorInput 을 동일 입력으로 본다 → openEditor 가 기존 탭 재사용.
	 */
	@Override
	public boolean equals(Object obj) {
		return obj instanceof BoardEditorInput;
	}

	@Override
	public int hashCode() {
		return BoardEditorInput.class.hashCode();
	}
}
