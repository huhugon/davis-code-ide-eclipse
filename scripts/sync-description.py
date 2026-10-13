#!/usr/bin/env python3
"""DESCRIPTION.md -> davis-code-ide-feature/feature.properties 생성.

feature.xml 의 %description 이 참조하는 값을 만든다. Tycho 빌드는 이 스크립트를
호출하지 않으므로, DESCRIPTION.md 를 고쳤으면 커밋 전에 직접 실행할 것.
(gen-oss-notices.py 와 동일한 수동 생성 패턴)
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "DESCRIPTION.md"
DST = ROOT / "davis-code-ide-feature" / "feature.properties"

body = re.sub(r"<!--.*?-->", "", SRC.read_text(encoding="utf-8"), flags=re.S).strip()
if not body:
    sys.exit(f"{SRC.name} 에 설명 본문이 없다")

# Java properties 는 ISO-8859-1 로 읽히므로 non-ASCII 는 \\uXXXX 로 이스케이프한다.
# 이어붙임(\\) 시 다음 줄의 선행 공백은 제거되므로, 줄 끝에 공백을 남겨 문장을 띄운다.
lines = [l.encode("unicode_escape").decode("ascii") for l in body.splitlines() if l.strip()]
value = "\\\n".join(["", *["               " + l + " " for l in lines[:-1]], "               " + lines[-1]])

DST.write_text(
    # properties 는 ISO-8859-1 로 읽히므로 주석까지 ASCII 로 쓴다(한글은 깨진다).
    "# GENERATED - do not edit. Source: DESCRIPTION.md\n"
    "# Regenerate: python3 scripts/sync-description.py\n"
    f"description={value}\n",
    encoding="ascii",
)
print(f"wrote {DST.relative_to(ROOT)}")
