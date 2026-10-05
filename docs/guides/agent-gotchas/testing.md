# 테스트 환경 — 함정

이 레포 AGENTS.md 의 함정 항목 중 headless 테스트 한계와 웹뷰 JS 테스트 함수 목록에 관한 것이다. 이 영역을 고치거나 리뷰하기 전에 읽는다.

#### 3. 테스트 격리 문제 (headless macOS)
- **증상**: UI 테스트가 로컬(darwin)에서만 실패. SWT/AWT는 headless X11 불가.
- **대응**: UI 로직은 단위테스트 대상 아님. 모델/유틸/프로토콜 순수 로직만 테스트.

#### 16. 웹뷰 JS 헬퍼 추가 시 tool-kind 테스트의 함수 목록 누락
- **증상**: `chatview.render.js`에 헬퍼를 추가하고 `buildToolDesc`·`buildToolInBlock` 등에서 호출하면, 로컬 개별 테스트는 통과하는데 CI `Build Eclipse Plugin`이 `tests/tool-kind.test.cjs`에서 `ReferenceError: <헬퍼> is not defined`로 실패한다.
- **원인**: `tests/tool-kind.test.cjs`는 `chatview.render.js` 전체를 싣지 않고 함수를 이름으로 골라 `vm` 샌드박스에 싣는다(파일 전체는 DOM 전역에 기대 샌드박스에서 실행되지 않는다). 목록에 없는 함수는 샌드박스에 없다. CI는 `node --test tests/*.test.cjs`로 전체 JS 테스트를 실행한다.
- **대응**: 목록에 있는 함수가 새 헬퍼를 호출하게 되면 같은 PR에서 `tool-kind.test.cjs`의 함수 목록에도 추가한다. 커밋 전에 `node --test tests/*.test.cjs`로 전체를 돌린다.
