#!/usr/bin/env python3
"""Davis Code Eclipse IDE Plugin - Guide PDF Generator (with images)"""

import os
import sys
from datetime import datetime

try:
    from fpdf import FPDF
except ImportError:
    os.system(f"{sys.executable} -m pip install fpdf2")
    from fpdf import FPDF

VERSION = "2.5.0"
BASE_DIR = os.path.dirname(os.path.abspath(__file__))
IMG_DIR = os.path.join(BASE_DIR, "images")


class DavisGuide(FPDF):
    def __init__(self, title, version, guide_type):
        super().__init__()
        self.doc_title = title
        self.version = version
        self.guide_type = guide_type
        self.chapter_num = 0
        self._setup_fonts()
        self.set_auto_page_break(auto=True, margin=25)
        self.set_margins(20, 20, 20)

    def _setup_fonts(self):
        font_paths = [
            ("C:/Windows/Fonts/malgun.ttf", "C:/Windows/Fonts/malgunbd.ttf"),
            ("C:/Windows/Fonts/NanumGothic.ttf", "C:/Windows/Fonts/NanumGothicBold.ttf"),
        ]
        for regular, bold in font_paths:
            if os.path.exists(regular):
                self.add_font("Korean", "", regular)
                self.add_font("Korean", "B", bold if os.path.exists(bold) else regular)
                return

    def header(self):
        if self.page_no() > 1:
            self.set_font("Korean", "B", 8)
            self.set_text_color(120, 120, 120)
            self.cell(0, 8, f"Davis Code - {self.guide_type}", align="L")
            self.cell(0, 8, f"v{self.version}", align="R", new_x="LMARGIN", new_y="NEXT")
            self.set_draw_color(200, 200, 200)
            self.line(20, 18, 190, 18)
            self.ln(5)

    def footer(self):
        if self.page_no() > 1:
            self.set_y(-20)
            self.set_font("Korean", "", 8)
            self.set_text_color(150, 150, 150)
            self.cell(0, 10, f"- {self.page_no() - 1} -", align="C")

    def cover_page(self):
        self.add_page()
        self.ln(60)
        self.set_font("Korean", "B", 28)
        self.set_text_color(30, 30, 30)
        self.cell(0, 15, "Davis Code", align="C", new_x="LMARGIN", new_y="NEXT")
        self.ln(5)
        self.set_font("Korean", "B", 18)
        self.set_text_color(80, 80, 80)
        self.cell(0, 12, "Eclipse IDE Plugin", align="C", new_x="LMARGIN", new_y="NEXT")
        self.ln(15)
        self.set_font("Korean", "B", 22)
        self.set_text_color(50, 100, 200)
        self.cell(0, 12, self.guide_type, align="C", new_x="LMARGIN", new_y="NEXT")
        self.ln(40)
        self.set_font("Korean", "", 12)
        self.set_text_color(100, 100, 100)
        self.cell(0, 8, f"Version {self.version}", align="C", new_x="LMARGIN", new_y="NEXT")
        self.cell(0, 8, datetime.now().strftime("%Y-%m-%d"), align="C", new_x="LMARGIN", new_y="NEXT")
        self.ln(20)
        self.set_font("Korean", "", 11)
        self.cell(0, 8, "SK C&C  |  AI ITS\ud601\uc2e0\ud300", align="C", new_x="LMARGIN", new_y="NEXT")

    def chapter_title(self, title):
        self.chapter_num += 1
        full_title = f"{self.chapter_num}. {title}"
        # Each chapter starts on a new page
        self.add_page()
        self.set_font("Korean", "B", 16)
        self.set_text_color(30, 30, 30)
        self.cell(0, 12, full_title, new_x="LMARGIN", new_y="NEXT")
        self.set_draw_color(50, 100, 200)
        self.line(20, self.get_y(), 190, self.get_y())
        self.ln(6)

    def section_title(self, title):
        self.ln(3)
        self.set_font("Korean", "B", 13)
        self.set_text_color(50, 50, 50)
        self.cell(0, 10, title, new_x="LMARGIN", new_y="NEXT")
        self.ln(2)

    def body_text(self, text):
        self.set_font("Korean", "", 10)
        self.set_text_color(50, 50, 50)
        self.multi_cell(0, 6, text)
        self.ln(3)

    def bullet_list(self, items):
        self.set_font("Korean", "", 10)
        self.set_text_color(50, 50, 50)
        for item in items:
            self.set_x(25)
            self.multi_cell(0, 6, f"\u2022  {item}")
            self.ln(1)
        self.ln(2)

    def add_table(self, headers, rows, col_widths=None):
        if col_widths is None:
            col_widths = [170 / len(headers)] * len(headers)
        self.set_font("Korean", "B", 9)
        self.set_fill_color(240, 243, 247)
        self.set_text_color(30, 30, 30)
        for i, header in enumerate(headers):
            self.cell(col_widths[i], 8, header, border=1, fill=True, align="C")
        self.ln()
        self.set_font("Korean", "", 9)
        self.set_text_color(50, 50, 50)
        for row in rows:
            for i, cell in enumerate(row):
                self.cell(col_widths[i], 8, str(cell), border=1)
            self.ln()
        self.ln(4)

    def add_image(self, filename, caption):
        """Insert image with unified width (140mm) and page-break safety."""
        IMG_WIDTH = 140  # Fixed width for all images (mm)
        img_path = os.path.join(IMG_DIR, filename)
        if os.path.exists(img_path):
            # Calculate image height to check page space
            from PIL import Image as PILImage
            try:
                with PILImage.open(img_path) as img:
                    w_px, h_px = img.size
                img_h = IMG_WIDTH * (h_px / w_px)  # Proportional height in mm
            except Exception:
                img_h = 100  # Fallback estimate

            # Need space for: image + caption + margin
            needed = img_h + 15
            available = 297 - 25 - self.get_y()  # A4 height - bottom margin - current Y
            if needed > available:
                self.add_page()

            # Center the image horizontally: (page_width - img_width) / 2
            x_offset = (210 - IMG_WIDTH) / 2
            self.image(img_path, x=x_offset, w=IMG_WIDTH)
            self.ln(2)
            self.set_font("Korean", "", 9)
            self.set_text_color(100, 100, 100)
            self.cell(0, 6, f"[\uadf8\ub9bc] {caption}", align="C", new_x="LMARGIN", new_y="NEXT")
            self.ln(6)
            return True
        else:
            self.set_font("Korean", "", 9)
            self.set_text_color(150, 150, 150)
            self.set_fill_color(245, 245, 245)
            self.cell(0, 8, f"  [\uc2a4\ud06c\ub9b0\uc0f7: {caption}]", fill=True, new_x="LMARGIN", new_y="NEXT")
            self.ln(4)
            return False

    def info_box(self, title, text, box_type="info"):
        colors = {
            "info": (220, 235, 255, 50, 100, 200),
            "warning": (255, 245, 220, 200, 150, 50),
            "tip": (220, 255, 230, 50, 150, 80),
        }
        bg_r, bg_g, bg_b, br, bg, bb = colors.get(box_type, colors["info"])
        self.set_fill_color(bg_r, bg_g, bg_b)
        self.set_font("Korean", "B", 10)
        self.set_text_color(br, bg, bb)
        self.cell(170, 7, f"  {title}", new_x="LMARGIN", new_y="NEXT", fill=True, border="LTR")
        self.set_font("Korean", "", 9)
        self.set_text_color(60, 60, 60)
        self.set_x(20)
        self.multi_cell(170, 5, f"  {text}", fill=True, border="LBR")
        self.ln(4)


def generate_user_guide():
    pdf = DavisGuide("\uc0ac\uc6a9\uc790 \uac00\uc774\ub4dc", VERSION, "\uc0ac\uc6a9\uc790 \uac00\uc774\ub4dc")
    pdf.cover_page()

    # 1. Introduction
    pdf.chapter_title("\uc18c\uac1c")
    pdf.body_text(
        "Davis Code\ub294 Eclipse IDE\uc5d0\uc11c \ubc14\ub85c \uc0ac\uc6a9\ud560 \uc218 \uc788\ub294 AI \uae30\ubc18 \ucf54\ub529 \uc5b4\uc2dc\uc2a4\ud134\ud2b8\uc785\ub2c8\ub2e4. "
        "\uc790\uc5f0\uc5b4\ub85c \uc9c8\ubb38\ud558\uace0, \ucf54\ub4dc\ub97c \uc0dd\uc131\ud558\uace0, \uae30\uc874 \ucf54\ub4dc\ub97c \ubd84\uc11d\ud558\uace0 \uc218\uc815\ud560 \uc218 \uc788\uc2b5\ub2c8\ub2e4."
    )
    pdf.body_text("\uc8fc\uc694 \uae30\ub2a5:")
    pdf.bullet_list([
        "AI\uc640 \uc790\uc5f0\uc5b4\ub85c \ub300\ud654\ud558\uba70 \ucf54\ub4dc \uc791\uc131 \ubc0f \uc218\uc815",
        "\ud504\ub85c\uc81d\ud2b8 \ud30c\uc77c\uc744 \ucee8\ud14d\uc2a4\ud2b8\ub85c \uc81c\uacf5\ud558\uc5ec \uc815\ud655\ud55c \ub2f5\ubcc0 \ud68d\ub4dd",
        "\ucf54\ub4dc \ube14\ub85d \ubcf5\uc0ac, \ud3b8\uc9d1\uae30 \uc0bd\uc785, Diff \ube44\uad50 \uae30\ub2a5",
        "Edit / Quick / Agent 3\uac00\uc9c0 \ubaa8\ub4dc \uc9c0\uc6d0",
    ])

    # 2. Install
    pdf.chapter_title("\uc124\uce58")
    pdf.section_title("\uc2dc\uc2a4\ud15c \uc694\uad6c\uc0ac\ud56d")
    pdf.bullet_list([
        "Eclipse 2020-09 \uc774\uc0c1",
        "Java 11 \uc774\uc0c1",
        "Windows / macOS / Linux",
        "\uc778\ud130\ub137 \uc5f0\uacb0 (LLM API \uc811\uadfc\uc6a9)",
    ])
    pdf.section_title("\uc124\uce58 \ubc29\ubc95")
    pdf.body_text("1. Eclipse \uba54\ub274\uc5d0\uc11c Help > Install New Software... \ub97c \uc120\ud0dd\ud569\ub2c8\ub2e4.")
    pdf.body_text("2. Add... \ubc84\ud2bc\uc744 \ud074\ub9ad\ud558\uace0 Update Site URL \ub610\ub294 \ub85c\uceec repository \uacbd\ub85c\ub97c \uc785\ub825\ud569\ub2c8\ub2e4.")
    pdf.body_text("3. 'DAVIS Code' \ud56d\ubaa9\uc744 \uc120\ud0dd\ud558\uace0 Next > Finish \ub97c \ud074\ub9ad\ud569\ub2c8\ub2e4.")
    pdf.body_text("4. Eclipse\ub97c \uc7ac\uc2dc\uc791\ud569\ub2c8\ub2e4.")
    pdf.add_image("install-new-software.png", "Install New Software \ud654\uba74")

    # 3. Getting Started
    pdf.chapter_title("\uc2dc\uc791\ud558\uae30")
    pdf.section_title("\ucc44\ud305\ucc3d \uc5f4\uae30")
    pdf.body_text("\ub2e4\uc74c \uc911 \ud558\ub098\uc758 \ubc29\ubc95\uc73c\ub85c \ucc44\ud305\ucc3d\uc744 \uc5f4 \uc218 \uc788\uc2b5\ub2c8\ub2e4:")
    pdf.bullet_list([
        "\uba54\ub274: DAVIS-C > \ucc44\ud305\ucc3d \uc5f4\uae30",
        "\ub2e8\ucd95\ud0a4: Ctrl+Alt+D",
    ])
    pdf.add_image("chatview-main.png", "\ucc44\ud305\ucc3d \uba54\uc778 \ud654\uba74")

    pdf.section_title("\uc5f0\uacb0 \uc0c1\ud0dc \ud655\uc778")
    pdf.body_text("\ud558\ub2e8 \ud234\ubc14\uc758 \uc0c9\uc0c1 \ud45c\uc2dc\ub85c \uc5f0\uacb0 \uc0c1\ud0dc\ub97c \ud655\uc778\ud560 \uc218 \uc788\uc2b5\ub2c8\ub2e4:")
    pdf.add_table(
        ["\uc0c9\uc0c1", "\uc0c1\ud0dc", "\uc124\uba85"],
        [
            ["\ucd08\ub85d\uc0c9 \u25cf", "\uc5f0\uacb0\ub428", "\uc815\uc0c1 \uc0ac\uc6a9 \uac00\ub2a5"],
            ["\ub178\ub780\uc0c9 \u25cf", "\uc5f0\uacb0 \uc911", "\uc7a0\uc2dc \ub300\uae30"],
            ["\ube68\uac04\uc0c9 \u25cf", "\uc5f0\uacb0 \ub04a\uae40", "\uc124\uc815 \ud655\uc778 \ud544\uc694"],
        ],
        [30, 50, 90],
    )
    pdf.add_image("status-indicator.png", "\uc5f0\uacb0 \uc0c1\ud0dc \ud45c\uc2dc")

    # 4. Chat Usage
    pdf.chapter_title("\ucc44\ud305 \uc0ac\uc6a9\ubc95")
    pdf.section_title("\uba54\uc2dc\uc9c0 \uc785\ub825 \ubc0f \uc804\uc1a1")
    pdf.add_table(
        ["\ub3d9\uc791", "\ubc29\ubc95"],
        [
            ["\uba54\uc2dc\uc9c0 \uc804\uc1a1", "Enter \ud0a4"],
            ["\uc904\ubc14\uafc8", "Shift + Enter"],
            ["\uc751\ub2f5 \ucde8\uc18c", "Esc \ud0a4"],
            ["\ucc44\ud305 \uc9c0\uc6b0\uae30", "Ctrl + L"],
        ],
        [50, 120],
    )

    pdf.section_title("\ubaa8\ub4dc \uc120\ud0dd")
    pdf.body_text("\ud558\ub2e8 \uc624\ub978\ucabd\uc758 \ubaa8\ub4dc \ubc84\ud2bc\uc744 \ud074\ub9ad\ud558\uac70\ub098 \u2191+Tab\uc73c\ub85c \ubaa8\ub4dc\ub97c \uc804\ud658\ud560 \uc218 \uc788\uc2b5\ub2c8\ub2e4:")
    pdf.add_table(
        ["\ubaa8\ub4dc", "\uc124\uba85", "\ud1a0\ud070 \uc608\uc0b0"],
        [
            ["Edit", "\ud30c\uc77c \ud3b8\uc9d1, \ub9ac\ud329\ud1a0\ub9c1", "~9.5K"],
            ["Quick", "\uac04\ub2e8\ud55c \uc9c8\ubb38, \uac1c\ub150 \uc124\uba85", "~1.7K"],
            ["Agent", "\uba40\ud2f0\uc2a4\ud15d \uc790\uc728 \uc791\uc5c5", "~21K"],
        ],
        [35, 100, 35],
    )
    pdf.add_image("mode-selector.png", "\ubaa8\ub4dc \uc120\ud0dd \ud31d\uc5c5")

    pdf.section_title("\ucf54\ub4dc \ube14\ub85d \ud65c\uc6a9")
    pdf.body_text("AI \uc751\ub2f5\uc5d0 \ud3ec\ud568\ub41c \ucf54\ub4dc \ube14\ub85d\uc5d0\uc11c \ub2e4\uc74c \ub3d9\uc791\uc744 \uc218\ud589\ud560 \uc218 \uc788\uc2b5\ub2c8\ub2e4:")
    pdf.bullet_list([
        "\ubcf5\uc0ac: \ucf54\ub4dc\ub97c \ud074\ub9bd\ubcf4\ub4dc\uc5d0 \ubcf5\uc0ac",
        "\uc0bd\uc785: \ud604\uc7ac \uc5f4\ub9b0 \ud3b8\uc9d1\uae30\uc5d0 \ucf54\ub4dc \uc0bd\uc785",
        "Diff: \uae30\uc874 \ucf54\ub4dc\uc640 \ube44\uad50\ud558\uc5ec \ucc28\uc774\uc810 \ud655\uc778",
        "\uc0c8 \ud30c\uc77c: \ucf54\ub4dc\ub85c \uc0c8 \ud30c\uc77c \uc0dd\uc131",
    ])
    pdf.add_image("code-block-actions.png", "\ucf54\ub4dc \ube14\ub85d \uc561\uc158 \ubc84\ud2bc")

    # 5. Resource Management
    pdf.chapter_title("\ub9ac\uc18c\uc2a4 \uad00\ub9ac")
    pdf.body_text(
        "AI\uc5d0\uac8c \ud504\ub85c\uc81d\ud2b8 \ud30c\uc77c\uc774\ub098 \ud3f4\ub354\ub97c \ucee8\ud14d\uc2a4\ud2b8\ub85c \uc81c\uacf5\ud558\uba74 "
        "\ub354 \uc815\ud655\ud558\uace0 \ud504\ub85c\uc81d\ud2b8\uc5d0 \ub9de\ub294 \ub2f5\ubcc0\uc744 \ubc1b\uc744 \uc218 \uc788\uc2b5\ub2c8\ub2e4."
    )
    pdf.section_title("\ub9ac\uc18c\uc2a4 \ucd94\uac00 \ubc29\ubc95")
    pdf.bullet_list([
        "\ucc44\ud305 \uc785\ub825\ucc3d\uc5d0 @ \ub97c \uc785\ub825\ud558\uc5ec \ud30c\uc77c \uac80\uc0c9",
        "\ud0d0\uc0c9\uae30\uc5d0\uc11c \ud30c\uc77c \uc6b0\ud074\ub9ad > DAVIS-C > \ub9ac\uc18c\uc2a4 \uc9c0\uc815",
        "\ud558\ub2e8 + \ubc84\ud2bc \ud074\ub9ad\ud558\uc5ec \ub9ac\uc18c\uc2a4 \uad00\ub9ac \ud31d\uc5c5\uc5d0\uc11c \ucd94\uac00",
    ])
    pdf.add_image("at-file-search.png", "@ \ud30c\uc77c \uac80\uc0c9 \uc790\ub3d9\uc644\uc131")
    pdf.add_image("context-menu-resource.png", "\ucee8\ud14d\uc2a4\ud2b8 \uba54\ub274 - \ub9ac\uc18c\uc2a4 \uc9c0\uc815")
    pdf.add_image("resource-popup.png", "\ub9ac\uc18c\uc2a4 \uad00\ub9ac \ud31d\uc5c5")

    # 6. Shortcuts
    pdf.chapter_title("\ub2e8\ucd95\ud0a4 \ubaa9\ub85d")
    pdf.add_table(
        ["\ub2e8\ucd95\ud0a4", "\uae30\ub2a5"],
        [
            ["Ctrl+Alt+D", "\ucc44\ud305\ucc3d \uc5f4\uae30"],
            ["Enter", "\uba54\uc2dc\uc9c0 \uc804\uc1a1"],
            ["Shift+Enter", "\uc904\ubc14\uafc8"],
            ["Esc", "\uc751\ub2f5 \ucde8\uc18c"],
            ["Ctrl+L", "\ucc44\ud305 \uc9c0\uc6b0\uae30"],
            ["\u2191+Tab", "\ubaa8\ub4dc \uc804\ud658"],
            ["@", "\ud30c\uc77c \uac80\uc0c9"],
        ],
        [50, 120],
    )

    # 7. Settings
    pdf.chapter_title("\uc124\uc815")
    pdf.body_text("\uba54\ub274 DAVIS-C > \uc124\uc815... \uc5d0\uc11c \ub2e4\uc74c \ud56d\ubaa9\uc744 \uc124\uc815\ud560 \uc218 \uc788\uc2b5\ub2c8\ub2e4:")
    pdf.add_table(
        ["\uc124\uc815 \ud56d\ubaa9", "\uc124\uba85", "\uae30\ubcf8\uac12"],
        [
            ["Dark Theme", "\ub2e4\ud06c \ud14c\ub9c8 \ud65c\uc131\ud654", "true"],
            ["Debug Log", "\ub514\ubc84\uadf8 \ub85c\uadf8 \ucd9c\ub825", "false"],
            ["Runtime I/F Log", "\ud1b5\uc2e0 \ub85c\uadf8 \ucd9c\ub825", "false"],
            ["Runtime Port", "Runtime \uc11c\ube44\uc2a4 \ud3ec\ud2b8", "8000 (\uc790\ub3d9)"],
        ],
        [45, 85, 40],
    )
    pdf.add_image("settings-page.png", "DAVIS Code \uc124\uc815 \ud654\uba74")

    # 8. Troubleshooting
    pdf.chapter_title("\ubb38\uc81c \ud574\uacb0")
    pdf.section_title("\ucc44\ud305\ucc3d\uc774 \uc5f4\ub9ac\uc9c0 \uc54a\uc744 \ub54c")
    pdf.bullet_list([
        "Eclipse\ub97c \uc7ac\uc2dc\uc791\ud569\ub2c8\ub2e4.",
        "Window > Show View > Other > DAVIS Code \uc5d0\uc11c \uc9c1\uc811 \uc5f4\ub2c8\ub2e4.",
    ])
    pdf.section_title("\uc5f0\uacb0\uc774 \uc548 \ub420 \ub54c (\ube68\uac04\uc0c9 \uc0c1\ud0dc)")
    pdf.bullet_list([
        "Runtime\uc774 \uc2e4\ud589 \uc911\uc778\uc9c0 \ud655\uc778\ud569\ub2c8\ub2e4.",
        "DAVIS-C > Runtime > \uc7ac\uc2dc\uc791\uc744 \uc2dc\ub3c4\ud569\ub2c8\ub2e4.",
        "\uc124\uc815\uc5d0\uc11c Runtime Port\uac00 \uc62c\ubc14\ub978\uc9c0 \ud655\uc778\ud569\ub2c8\ub2e4.",
    ])
    pdf.section_title("\ubc84\uadf8 \ub9ac\ud3ec\ud2b8")
    pdf.body_text(
        "\ubb38\uc81c\uac00 \uc9c0\uc18d\ub418\uba74 \ucc44\ud305\ucc3d \uc0c1\ub2e8\uc758 \ubc84\uadf8 \ub9ac\ud3ec\ud2b8 \ubc84\ud2bc\uc744 \ud074\ub9ad\ud558\uc5ec "
        "\uc99d\uc0c1\uacfc \uc7ac\ud604 \ubc29\ubc95\uc744 \uc81c\ucd9c\ud574 \uc8fc\uc138\uc694."
    )

    # Save
    date_str = datetime.now().strftime("%Y%m%d")
    filename = f"Davis-Code-\uc0ac\uc6a9\uc790\uac00\uc774\ub4dc-v{VERSION}-{date_str}.pdf"
    filepath = os.path.join(BASE_DIR, filename)
    pdf.output(filepath)
    return filepath


def generate_admin_guide():
    pdf = DavisGuide("\uc6b4\uc601\uc790 \uac00\uc774\ub4dc", VERSION, "\uc6b4\uc601\uc790 \uac00\uc774\ub4dc")
    pdf.cover_page()

    # 1. Architecture
    pdf.chapter_title("\uc2dc\uc2a4\ud15c \uc544\ud0a4\ud14d\ucc98")
    pdf.body_text("Davis Code\ub294 3\uac1c\uc758 \uc8fc\uc694 \ucef4\ud3ec\ub10c\ud2b8\ub85c \uad6c\uc131\ub429\ub2c8\ub2e4:")
    pdf.bullet_list([
        "Eclipse Plugin (\ud074\ub77c\uc774\uc5b8\ud2b8) - \uc0ac\uc6a9\uc790 \uc778\ud130\ud398\uc774\uc2a4",
        "Davis Runtime (\ub85c\uceec \uc11c\ubc84) - LLM API \uc911\uacc4 \ubc0f \ucf54\ub4dc \ubd84\uc11d",
        "Admin Backend (\uc911\uc559 \uad00\ub9ac) - \ub77c\uc774\uc120\uc2a4, \uc5c5\ub370\uc774\ud2b8, \uacf5\uc9c0\uc0ac\ud56d \uad00\ub9ac",
    ])
    pdf.add_image("menu-davis-c.png", "DAVIS-C \uba54\ub274 \uc804\uccb4")
    pdf.section_title("\ud1b5\uc2e0 \ud750\ub984")
    pdf.add_table(
        ["\uad6c\uac04", "\ud504\ub85c\ud1a0\ucf5c", "\uae30\ubcf8 \uc8fc\uc18c"],
        [
            ["Plugin \u2194 Runtime", "WebSocket", "ws://localhost:{port}/chat"],
            ["Plugin \u2194 Admin", "HTTPS REST", "\uc124\uc815\uc758 Admin Backend URL"],
        ],
        [50, 40, 80],
    )

    # 2. Requirements
    pdf.chapter_title("\uc2dc\uc2a4\ud15c \uc694\uad6c\uc0ac\ud56d")
    pdf.add_table(
        ["\ud56d\ubaa9", "\ucd5c\uc18c", "\uad8c\uc7a5"],
        [
            ["Eclipse", "2020-09", "2023-12 \uc774\uc0c1"],
            ["Java", "11", "21"],
            ["RAM", "4GB", "8GB \uc774\uc0c1"],
            ["\ub514\uc2a4\ud06c", "500MB", "1GB"],
            ["\ub124\ud2b8\uc6cc\ud06c", "LLM API \uc811\uadfc", "\uc548\uc815\uc801 \uc778\ud130\ub137"],
        ],
        [40, 65, 65],
    )

    # 3. Install & Deploy
    pdf.chapter_title("\uc124\uce58 \ubc0f \ubc30\ud3ec")
    pdf.section_title("Update Site \ubc29\uc2dd (\uad8c\uc7a5)")
    pdf.body_text("\uc911\uc559 \uad00\ub9ac \uc11c\ubc84\uc5d0\uc11c p2 repository\ub97c \ud638\uc2a4\ud305\ud558\uc5ec \uc77c\uad04 \ubc30\ud3ec\ud569\ub2c8\ub2e4.")
    pdf.bullet_list([
        "Admin Backend\uc5d0 \ud50c\ub7ec\uadf8\uc778 \ubc84\uc804 \ub4f1\ub85d",
        "\uc0ac\uc6a9\uc790 Eclipse\uc5d0\uc11c Update Site URL \uc124\uc815",
        "\uc790\ub3d9 \uc5c5\ub370\uc774\ud2b8 \uc54c\ub9bc \uc81c\uacf5",
    ])
    pdf.section_title("\ub85c\uceec \uc124\uce58 \ubc29\uc2dd")
    pdf.body_text("\ub124\ud2b8\uc6cc\ud06c \uc81c\ud55c \ud658\uacbd\uc5d0\uc11c JAR \ud30c\uc77c\uc744 \uc9c1\uc811 \ubc30\ud3ec\ud569\ub2c8\ub2e4:")
    pdf.bullet_list([
        "p2 repository ZIP \ud30c\uc77c \ubc30\ud3ec",
        "DAVIS-C > Runtime > \ub85c\uceec \ud30c\uc77c\ub85c \uc124\uce58... \uba54\ub274 \uc0ac\uc6a9",
    ])

    # 4. Runtime Management
    pdf.chapter_title("Runtime \uad00\ub9ac")
    pdf.section_title("Runtime \uc0c1\ud0dc")
    pdf.add_table(
        ["\uc0c1\ud0dc", "\ud45c\uc2dc", "\uad8c\uc7a5 \uc870\uce58"],
        [
            ["RUNNING", "\uc5f0\uacb0\ub428", "-"],
            ["STOPPED", "\uc911\uc9c0\ub428", "Runtime \uc2dc\uc791"],
            ["STARTING", "\uc2dc\uc791 \uc911...", "\ub300\uae30"],
            ["DEGRADED", "LLM \uc124\uc815 \ud544\uc694", "LLM \uc124\uc815"],
            ["ERROR", "\uc624\ub958", "\ub85c\uadf8 \ud655\uc778"],
            ["NOT_INSTALLED", "\ubbf8\uc124\uce58", "Runtime \uc124\uce58"],
        ],
        [45, 45, 80],
    )
    pdf.add_image("runtime-submenu.png", "Runtime \uc11c\ube0c\uba54\ub274")
    pdf.section_title("Runtime \uad00\ub9ac \uba85\ub839")
    pdf.bullet_list([
        "\uc7ac\uc2dc\uc791: DAVIS-C > Runtime > \uc7ac\uc2dc\uc791",
        "\ub85c\uadf8 \ubcf4\uae30: DAVIS-C > Runtime > \ub85c\uadf8 \ubcf4\uae30",
        "\uc124\uc815 \ud3f4\ub354 \uc5f4\uae30: DAVIS-C > Runtime > \uc124\uc815 \ud3f4\ub354 \uc5f4\uae30",
    ])

    # 5. Settings
    pdf.chapter_title("\uc124\uc815 \uad00\ub9ac")
    pdf.add_table(
        ["\uc124\uc815", "\ud0a4", "\uae30\ubcf8\uac12", "\uc124\uba85"],
        [
            ["License Key", "davis.license.key", "-", "\uc81c\ud488 \ub77c\uc774\uc120\uc2a4"],
            ["Dark Theme", "davis.dark.theme", "true", "\ub2e4\ud06c \ud14c\ub9c8"],
            ["Debug Log", "davis.debug.log.enabled", "false", "\ub514\ubc84\uadf8 \ub85c\uadf8"],
            ["Runtime Log", "runtime.if.log.enabled", "false", "\ud1b5\uc2e0 \ub85c\uadf8"],
            ["Admin URL", "admin.backend.url", "-", "\uad00\ub9ac\uc11c\ubc84 URL"],
            ["Runtime Port", "davis.runtime.port", "\uc790\ub3d9", "Runtime \ud3ec\ud2b8"],
        ],
        [32, 42, 25, 71],
    )
    pdf.add_image("runtime-settings.png", "Runtime \uc124\uc815 \ud398\uc774\uc9c0")

    # 6. Logging
    pdf.chapter_title("\ub85c\uadf8 \ubc0f \ub514\ubc84\uae45")
    pdf.section_title("\ub85c\uadf8 \ub808\ubca8 \uc124\uc815")
    pdf.body_text("\uc124\uc815 \ud398\uc774\uc9c0\uc5d0\uc11c \ub2e4\uc74c \ub85c\uadf8 \uc635\uc158\uc744 \ud65c\uc131\ud654\ud560 \uc218 \uc788\uc2b5\ub2c8\ub2e4:")
    pdf.bullet_list([
        "Debug Log Enabled - \uc0c1\uc138 \ub514\ubc84\uadf8 \ub85c\uadf8 \ucd9c\ub825",
        "Runtime I/F Log Enabled - WebSocket \ud1b5\uc2e0 \ub85c\uadf8 \ucd9c\ub825",
    ])
    pdf.info_box(
        "TIP",
        "\ubb38\uc81c \ubc1c\uc0dd \uc2dc \ub450 \uc635\uc158\uc744 \ubaa8\ub450 \ud65c\uc131\ud654\ud55c \ud6c4 Eclipse Console\uc5d0\uc11c \ub85c\uadf8\ub97c \ud655\uc778\ud558\uc138\uc694.",
        "tip",
    )

    # 7. Update
    pdf.chapter_title("\uc5c5\ub370\uc774\ud2b8 \uad00\ub9ac")
    pdf.body_text("\ud50c\ub7ec\uadf8\uc778\uc740 \uc2dc\uc791 \uc2dc \uc790\ub3d9\uc73c\ub85c \uc5c5\ub370\uc774\ud2b8\ub97c \ud655\uc778\ud569\ub2c8\ub2e4.")
    pdf.section_title("\uc218\ub3d9 \uc5c5\ub370\uc774\ud2b8")
    pdf.bullet_list([
        "DAVIS-C > Runtime > \uc5c5\ub370\uc774\ud2b8 \ud655\uc778",
        "Help > Install New Software... > Update Site URL \uc785\ub825",
    ])
    pdf.add_image("update-banner.png", "\uc5c5\ub370\uc774\ud2b8 \uc54c\ub9bc \ubc30\ub108")

    # 8. Security
    pdf.chapter_title("\ubcf4\uc548")
    pdf.bullet_list([
        "API Key\ub294 Eclipse Secure Storage\uc5d0 \uc554\ud638\ud654\ud558\uc5ec \uc800\uc7a5",
        "Runtime \ud1b5\uc2e0\uc740 localhost\ub85c \uc81c\ud55c (\uc678\ubd80 \ub178\ucd9c \uc5c6\uc74c)",
        "Admin Backend \ud1b5\uc2e0\uc740 HTTPS \uc0ac\uc6a9",
    ])
    pdf.info_box(
        "WARNING",
        "API Key\ub97c \uc18c\uc2a4 \ucf54\ub4dc\ub098 \uc124\uc815 \ud30c\uc77c\uc5d0 \uc9c1\uc811 \uc785\ub825\ud558\uc9c0 \ub9c8\uc138\uc694. \ubc18\ub4dc\uc2dc \uc124\uc815 \ud654\uba74\uc744 \ud1b5\ud574 \uc785\ub825\ud558\uc138\uc694.",
        "warning",
    )

    # Save
    date_str = datetime.now().strftime("%Y%m%d")
    filename = f"Davis-Code-\uc6b4\uc601\uc790\uac00\uc774\ub4dc-v{VERSION}-{date_str}.pdf"
    filepath = os.path.join(BASE_DIR, filename)
    pdf.output(filepath)
    return filepath


if __name__ == "__main__":
    print("Generating User Guide...")
    user_path = generate_user_guide()
    print(f"  -> {user_path}")

    print("Generating Admin Guide...")
    admin_path = generate_admin_guide()
    print(f"  -> {admin_path}")

    print("Done!")
