package com.skax.davis.ui.chat.view;

import java.util.List;

import org.eclipse.e4.ui.model.application.ui.MUIElement;
import org.eclipse.e4.ui.model.application.ui.advanced.MPerspective;
import org.eclipse.e4.ui.model.application.ui.advanced.MPlaceholder;
import org.eclipse.e4.ui.model.application.ui.basic.MPartSashContainer;
import org.eclipse.e4.ui.model.application.ui.basic.MPartStack;
import org.eclipse.e4.ui.model.application.ui.basic.MWindow;
import org.eclipse.e4.ui.workbench.modeling.EModelService;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;

/**
 * 채팅 뷰를 처음 열 때 Outline 탭 묶음에 채팅을 쓸 만한 폭으로 둔다.
 *
 * <p>새로 만들어지는 퍼스펙티브는 plugin.xml 퍼스펙티브 확장이 채팅 뷰를 Outline 탭 묶음에 넣는다. 플러그인을
 * 설치하기 전에 만들어진 퍼스펙티브에는 확장이 적용되지 않아 showView 가 채팅을 아래쪽 탭 묶음에 넣으므로,
 * 시작할 때 채팅 자리가 없었던 퍼스펙티브에서만 연 직후 Outline 탭 묶음으로 옮긴다.
 *
 * <p>Outline 묶음 폭은 Outline 에 맞춰져 있어 채팅 머리글이 두 줄로 꺾이고 오른쪽 버튼이 잘리므로, 묶음이 처음
 * 생겼을 때 한 번만 넓히고 채팅 탭을 앞에 둔다. 넓힌 묶음에는 태그를 남겨 이후 사용자가 바꾼 폭을 덮어쓰지 않는다.
 * 태그는 퍼스펙티브 모델과 함께 저장되므로 Reset Perspective 로 묶음이 새로 생기면 다시 적용된다. Outline 이 없는
 * 묶음(사용자가 채팅을 다른 자리로 옮긴 경우)과 사용자가 닫아 둔 채팅 자리는 건드리지 않는다.
 */
public final class ChatViewInitialLayout {

	static final String OUTLINE_VIEW_ID = "org.eclipse.ui.views.ContentOutline";
	static final String WIDENED_TAG = "axgentic.chatView.widened";

	private ChatViewInitialLayout() {
	}

	/** 채팅 뷰를 열고, 현재 퍼스펙티브에 채팅 자리가 없었다면 Outline 탭 묶음으로 옮긴 뒤 {@link #apply} 한다. */
	public static void showChatView(IWorkbenchPage page) throws PartInitException {
		IWorkbenchWindow window = page.getWorkbenchWindow();
		boolean hadPlace = findPlaceholder(window, ChatView.ID) != null;
		page.showView(ChatView.ID);
		if (!hadPlace) {
			moveToOutlineStack(window);
		}
		apply(window);
	}

	/** 창의 현재 퍼스펙티브에서 채팅 뷰가 든 Outline 묶음을 처음 한 번 넓히고 채팅 탭을 앞에 둔다. */
	public static void apply(IWorkbenchWindow window) {
		MPlaceholder chat = findPlaceholder(window, ChatView.ID);
		if (chat == null || !chat.isToBeRendered()) {
			return;
		}
		Object parent = chat.getParent();
		if (!(parent instanceof MPartStack)) {
			return;
		}
		MPartStack stack = (MPartStack) parent;
		if (stack.getTags().contains(WIDENED_TAG) || !containsOutline(stack)) {
			return;
		}
		Object container = stack.getParent();
		if (container instanceof MPartSashContainer && ((MPartSashContainer) container).isHorizontal()) {
			widen(stack, (MPartSashContainer) container);
		}
		stack.setSelectedElement(chat);
		stack.getTags().add(WIDENED_TAG);
	}

	private static void moveToOutlineStack(IWorkbenchWindow window) {
		MPlaceholder chat = findPlaceholder(window, ChatView.ID);
		MPlaceholder outline = findPlaceholder(window, OUTLINE_VIEW_ID);
		EModelService models = window.getService(EModelService.class);
		if (chat == null || outline == null || !outline.isToBeRendered() || models == null) {
			return;
		}
		Object stack = outline.getParent();
		if (stack instanceof MPartStack && stack != chat.getParent()) {
			models.move(chat, (MPartStack) stack);
		}
	}

	private static MPlaceholder findPlaceholder(IWorkbenchWindow window, String viewId) {
		MWindow mWindow = window.getService(MWindow.class);
		EModelService models = window.getService(EModelService.class);
		if (mWindow == null || models == null) {
			return null;
		}
		MPerspective perspective = models.getActivePerspective(mWindow);
		if (perspective == null) {
			return null;
		}
		List<MPlaceholder> refs = models.findElements(perspective, viewId, MPlaceholder.class, null);
		return refs.isEmpty() ? null : refs.get(0);
	}

	private static boolean containsOutline(MPartStack stack) {
		return stack.getChildren().stream().anyMatch(child -> OUTLINE_VIEW_ID.equals(child.getElementId()));
	}

	private static void widen(MPartStack stack, MPartSashContainer sash) {
		double others = sash.getChildren().stream()
				.filter(child -> child != stack && child.isToBeRendered())
				.mapToDouble(ChatViewInitialLayout::weight)
				.sum();
		double widened = ChatViewStackWidth.widenedWeight(weight(stack), others);
		stack.setContainerData(Long.toString(Math.round(widened)));
	}

	private static double weight(MUIElement element) {
		try {
			return Double.parseDouble(element.getContainerData());
		} catch (NumberFormatException | NullPointerException e) {
			return 0;
		}
	}
}
