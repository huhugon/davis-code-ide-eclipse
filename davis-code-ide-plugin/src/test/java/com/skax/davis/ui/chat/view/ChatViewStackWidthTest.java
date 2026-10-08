package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ChatViewStackWidthTest {

    @Test
    void widensNarrowStackToTargetShare() {
        // Outline 묶음 2500 · 편집기 영역 7500 → 채팅 묶음이 영역의 45% 가 되는 가중치
        double widened = ChatViewStackWidth.widenedWeight(2500, 7500);

        assertEquals(ChatViewStackWidth.TARGET_SHARE, widened / (widened + 7500), 1e-9);
    }

    @Test
    void keepsStackThatIsAlreadyWideEnough() {
        assertEquals(9000, ChatViewStackWidth.widenedWeight(9000, 7500), 1e-9);
    }

    @Test
    void keepsWeightWhenSiblingsHaveNoWeight() {
        assertEquals(2500, ChatViewStackWidth.widenedWeight(2500, 0), 1e-9);
    }
}
