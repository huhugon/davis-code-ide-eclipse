package com.skax.davis.ui.chat.view;

import java.util.List;

import org.eclipse.e4.ui.model.application.ui.MUIElement;
import org.eclipse.e4.ui.model.application.ui.advanced.MPerspective;
import org.eclipse.e4.ui.model.application.ui.advanced.MPlaceholder;
import org.eclipse.e4.ui.model.application.ui.basic.MPartSashContainer;
import org.eclipse.e4.ui.model.application.ui.basic.MPartStack;
import org.eclipse.e4.ui.model.application.ui.basic.MWindow;
import org.eclipse.e4.ui.workbench.modeling.EModelService;
import org.eclipse.ui.IWorkbenchWindow;

/**
 * plugin.xml 퍼스펙티브 확장은 채팅 뷰를 Outline 탭 묶음에 넣는다. 그 묶음 폭은 Outline 에 맞춰져 있어
 * 채팅 머리글이 두 줄로 꺾이고 오른쪽 버튼이 잘리므로, 묶음이 처음 생겼을 때 한 번만 채팅을 쓸 만한 폭으로 넓히고
 * 채팅 탭을 앞에 둔다.
 *
 * <p>넓힌 묶음에는 태그를 남겨 이후 사용자가 바꾼 폭을 덮어쓰지 않는다. 태그는 퍼스펙티브 모델과 함께
 * 저장되므로 Reset Perspective 로 묶음이 새로 생기면 다시 적용된다. Outline 이 없는 묶음(사용자가 채팅을
 * 다른 자리로 옮긴 경우)과 사용자가 닫아 둔 채팅 자리는 건드리지 않는다.
 */
public final class ChatViewInitialLayout {

	static final String OUTLINE_VIEW_ID = "org.eclipse.ui.views.ContentOutline";
	static final String WIDENED_TAG = "axgentic.chatView.widened";

	private ChatViewInitialLayout() {
	}

	/** 창의 현재 퍼스펙티브에서 채팅 뷰가 든 Outline 묶음을 처음 한 번 넓히고 채팅 탭을 앞에 둔다. */
	public static void apply(IWorkbenchWindow window) {
		MWindow mWindow = window.getService(MWindow.class);
		EModelService models = window.getService(EModelService.class);
		if (mWindow == null || models == null) {
			return;
		}
		MPerspective perspective = models.getActivePerspective(mWindow);
		if (perspective == null) {
			return;
		}
		List<MPlaceholder> refs = models.findElements(perspective, ChatView.ID, MPlaceholder.class, null);
		if (refs.isEmpty() || !refs.get(0).isToBeRendered()) {
			return;
		}
		Object parent = refs.get(0).getParent();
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
		stack.setSelectedElement(refs.get(0));
		stack.getTags().add(WIDENED_TAG);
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
