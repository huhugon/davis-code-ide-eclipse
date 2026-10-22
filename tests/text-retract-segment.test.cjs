// DC-3038: 런타임이 같은 턴 안에서 모델을 다시 불러(스트리밍 도중 실패 재시도·도구 호출 형식 오류 재요청)
// 앞 segment 를 대체하면 text_retract 를 보낸다. Java 는 미확정 꼬리를 확정 렌더한 뒤 retractSegment 를
// 부르고, 이 함수는 같은 segmentId 래퍼 중 가장 최근 것(reviseSegmentType 과 같은 타겟 규칙)을 지운다.
// 대체 텍스트는 뒤이어 새 segmentId 로 와서 updateLastParagraph 가 새 래퍼를 만든다.
//
// chatview.render.js 는 chatview.js 와 같은 전역에서 동작하므로 필요한 함수만 꺼내 vm 샌드박스에 싣고,
// 이 함수들이 실제로 쓰는 셀렉터(":scope > .cls", ".cls[data-seg=…]", 쉼표 목록, 하위 ".text-block")만
// 매칭하는 최소 DOM 모형으로 돌린다. 범용 셀렉터 엔진이 아니다.

const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname, '../davis-code-ide-plugin/web/js/chatview.render.js'), 'utf8');

function extract(name) {
  const start = source.indexOf('function ' + name + '(');
  assert.ok(start >= 0, name + ' not found in chatview.render.js');
  const rest = source.slice(start);
  // CRLF 체크아웃(Windows, core.autocrlf)에서도 닫는 괄호를 찾도록 개행을 느슨하게 맞춘다.
  const match = rest.match(/\r?\n\}\r?\n/);
  assert.ok(match, name + ' 의 닫는 괄호를 못 찾음');
  return rest.slice(0, match.index + match[0].length - 1);
}

/** 단순 셀렉터 ".a.b[data-seg="1"]" 를 {classes, attrs} 로 푼다. */
function parseSimpleSelector(sel) {
  const attrs = {};
  const withoutAttrs = sel.replace(/\[([\w-]+)="([^"]*)"\]/g, (_m, k, v) => {
    attrs[k] = v;
    return '';
  });
  const classes = withoutAttrs.split('.').filter(Boolean);
  return { classes, attrs };
}

class Element {
  constructor(tagName) {
    this.tagName = tagName.toUpperCase();
    this.children = [];
    this.parentNode = null;
    this.attrs = {};
    this.className = '';
    this.innerHTML = '';
    const el = this;
    this.classList = {
      contains: (c) => el.className.split(/\s+/).filter(Boolean).includes(c),
      add: (c) => {
        if (!el.classList.contains(c)) el.className = (el.className + ' ' + c).trim();
      },
      remove: (c) => {
        el.className = el.className.split(/\s+/).filter((x) => x && x !== c).join(' ');
      },
    };
  }
  setAttribute(k, v) { this.attrs[k] = String(v); }
  getAttribute(k) { return k in this.attrs ? this.attrs[k] : null; }
  get lastElementChild() { return this.children[this.children.length - 1] || null; }
  get previousElementSibling() {
    if (!this.parentNode) return null;
    const idx = this.parentNode.children.indexOf(this);
    return idx > 0 ? this.parentNode.children[idx - 1] : null;
  }
  appendChild(node) {
    if (node.parentNode) node.parentNode.children.splice(node.parentNode.children.indexOf(node), 1);
    node.parentNode = this;
    this.children.push(node);
    return node;
  }
  insertBefore(node, ref) {
    if (node.parentNode) node.parentNode.children.splice(node.parentNode.children.indexOf(node), 1);
    node.parentNode = this;
    const idx = this.children.indexOf(ref);
    this.children.splice(idx < 0 ? this.children.length : idx, 0, node);
    return node;
  }
  removeChild(node) {
    this.children.splice(this.children.indexOf(node), 1);
    node.parentNode = null;
    return node;
  }
  matches(sel) {
    const { classes, attrs } = parseSimpleSelector(sel);
    return classes.every((c) => this.classList.contains(c)) &&
      Object.keys(attrs).every((k) => this.getAttribute(k) === attrs[k]);
  }
  descendants() {
    return this.children.flatMap((c) => [c, ...c.descendants()]);
  }
  querySelectorAll(sel) {
    const parts = sel.split(',').map((s) => s.trim()).filter(Boolean);
    if (parts.length > 1) {
      return this.descendants().filter((c) => parts.some((p) => c.matches(p)));
    }
    if (sel.startsWith(':scope > ')) {
      return this.children.filter((c) => c.matches(sel.slice(':scope > '.length)));
    }
    return this.descendants().filter((c) => c.matches(sel));
  }
  querySelector(sel) { return this.querySelectorAll(sel)[0] || null; }
}

function makeSandbox(container) {
  const calls = [];
  const sb = {
    calls,
    document: {
      createElement: (tag) => new Element(tag),
      getElementById: (id) => (id === 'message-r1_ai' ? container : null),
    },
    resolveBubbleMessageId: (id) => id,
    window: {},
    findTazAreaForMessage: () => null,
    collapseOpenTazGroups: () => calls.push('collapseOpenTazGroups'),
    closeOpenThinkingBlock: () => calls.push('closeOpenThinkingBlock'),
    updateTurnHeaderMeta: () => calls.push('updateTurnHeaderMeta'),
    renderCodeForElement: () => calls.push('renderCodeForElement'),
    scheduleAssistantRailRefresh: () => calls.push('scheduleAssistantRailRefresh'),
    debouncedScroll: () => calls.push('debouncedScroll'),
  };
  vm.createContext(sb);
  for (const name of ['getTurnContainer', 'appendTurnNode', 'setSegmentSemanticType', 'getOrCreateSegmentWrapper',
    'updateLastParagraph', 'retractSegment']) {
    vm.runInContext(extract(name), sb);
  }
  return sb;
}

function makeTurnContainer() {
  const container = new Element('div');
  container.className = 'chat-bubble you';
  return container;
}

/** 확정 렌더된 세그먼트 래퍼(.cc-assistant-message[data-seg] + complete 블록)를 붙인다. */
function addSegment(container, segId, text) {
  const wrapper = new Element('div');
  wrapper.className = 'cc-assistant-message';
  wrapper.setAttribute('data-seg', String(segId));
  const block = new Element('div');
  block.className = 'text-block complete';
  block.innerHTML = text;
  wrapper.appendChild(block);
  container.appendChild(wrapper);
  return wrapper;
}

function addToolGroup(container) {
  const taz = new Element('div');
  taz.className = 'taz-area';
  container.appendChild(taz);
  return taz;
}

function segIds(container) {
  return container.children
    .filter((c) => c.classList.contains('cc-assistant-message'))
    .map((c) => c.getAttribute('data-seg'));
}

test('대상 segment 래퍼를 지우고 다른 말풍선은 남긴다', () => {
  const container = makeTurnContainer();
  addSegment(container, 1, '<p>도구 앞 설명</p>');
  const taz = addToolGroup(container);
  addSegment(container, 2, '<p>첫 답</p>');
  const sb = makeSandbox(container);

  sb.retractSegment('r1_ai', 2);

  assert.deepEqual(segIds(container), ['1']);
  assert.ok(container.children.includes(taz), '도구 그룹은 그대로');
  assert.equal(container.classList.contains('ai-message-empty'), false);
  assert.ok(sb.calls.includes('updateTurnHeaderMeta'), 'step 수를 다시 센다');
});

test('같은 segmentId 래퍼가 여럿이면 가장 최근 것만 지운다 (reviseSegmentType 과 같은 규칙)', () => {
  const container = makeTurnContainer();
  const first = addSegment(container, 1, '<p>A</p>');
  addToolGroup(container);
  addSegment(container, 1, '<p>B</p>');
  const sb = makeSandbox(container);

  sb.retractSegment('r1_ai', 1);

  const left = container.querySelectorAll(':scope > .cc-assistant-message[data-seg="1"]');
  assert.equal(left.length, 1);
  assert.equal(left[0], first);
});

test('맞는 segment 가 없으면 no-op', () => {
  const container = makeTurnContainer();
  addSegment(container, 1, '<p>A</p>');
  const sb = makeSandbox(container);

  sb.retractSegment('r1_ai', 9);
  sb.retractSegment('other_ai', 1);

  assert.deepEqual(segIds(container), ['1']);
  assert.equal(sb.calls.length, 0);
});

test('text(seg1) → retract(1) → text(seg2) 뒤 화면에는 seg2 말풍선 하나만 남는다', () => {
  const container = makeTurnContainer();
  container.classList.add('ai-message-empty');
  const sb = makeSandbox(container);

  sb.updateLastParagraph('r1_ai', '<p>파일 내용은 다음과 같습니다</p>', 1, null);
  sb.retractSegment('r1_ai', 1);
  assert.equal(container.children.length, 0);
  assert.equal(container.classList.contains('ai-message-empty'), true, '유일한 본문을 지우면 빈 상태로 돌아간다');

  sb.updateLastParagraph('r1_ai', '<p>해당 파일이 존재하지 않습니다.</p>', 2, null);

  assert.deepEqual(segIds(container), ['2']);
  const blocks = container.querySelectorAll('.text-block');
  assert.equal(blocks.length, 1);
  assert.equal(blocks[0].innerHTML, '<p>해당 파일이 존재하지 않습니다.</p>');
  assert.equal(container.classList.contains('ai-message-empty'), false);
});

test('HIL 재개 스트림의 철회는 재개 전 스트림의 같은 번호 래퍼를 지우지 않는다', () => {
  const container = makeTurnContainer();
  container.setAttribute('data-stream-id', 's1');
  const sb = makeSandbox(container);
  sb.updateLastParagraph('r1_ai', '<p>빌드 돌려볼게요</p>', 1, null);
  addToolGroup(container);
  // 재개: 같은 턴 컨테이너를 새 스트림이 이어 쓴다 (resumeAssistantMessage 가 data-stream-id 갱신)
  container.setAttribute('data-stream-id', 's2');

  // 재개 스트림의 seg1 이 공백만 보내 래퍼가 없는 상태에서 철회가 와도 재개 전 래퍼는 남는다.
  sb.retractSegment('r1_ai', 1);
  assert.deepEqual(segIds(container), ['1']);
  assert.equal(container.children[0].getAttribute('data-seg-stream'), 's1');

  // 재개 스트림이 만든 seg1 래퍼만 지운다.
  sb.updateLastParagraph('r1_ai', '<p>부분</p>', 1, null);
  assert.deepEqual(segIds(container), ['1', '1']);
  sb.retractSegment('r1_ai', 1);
  const left = container.querySelectorAll(':scope > .cc-assistant-message');
  assert.equal(left.length, 1);
  assert.equal(left[0].getAttribute('data-seg-stream'), 's1');
  assert.equal(left[0].querySelector('.text-block').innerHTML, '<p>빌드 돌려볼게요</p>');
});
