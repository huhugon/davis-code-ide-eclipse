// 스트림 종단에서 Java 가 finalizeLastSegment 로 넘기는 "확정 꼬리" 는 스로틀에 걸려 한 번도 렌더되지
// 않은 세그먼트일 수 있다 — 그 세그먼트의 래퍼(.cc-assistant-message[data-seg])는 updateLastParagraph 가
// 만드는데 렌더가 없었으니 래퍼도 없다. 이때 finalizeLastSegment 가 아무 일도 하지 않으면 답변 본문이
// 화면에 끝까지 나오지 않는다(Java 는 호출 뒤 확정 커서를 전진시켜 다시 보내지 않는다).
//
// chatview.render.js 는 chatview.js 와 같은 전역에서 동작하므로 필요한 함수만 꺼내 vm 샌드박스에 싣고,
// 이 함수들이 실제로 쓰는 셀렉터(":scope > .cls", ".cls[data-seg=…]", 하위 ".text-block")만 매칭하는
// 최소 DOM 모형으로 돌린다. 범용 셀렉터 엔진이 아니다.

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
  matches(sel) {
    const { classes, attrs } = parseSimpleSelector(sel);
    return classes.every((c) => this.classList.contains(c)) &&
      Object.keys(attrs).every((k) => this.getAttribute(k) === attrs[k]);
  }
  descendants() {
    return this.children.flatMap((c) => [c, ...c.descendants()]);
  }
  querySelectorAll(sel) {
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
    collapseOpenTazGroups: () => calls.push('collapseOpenTazGroups'),
    closeOpenThinkingBlock: () => calls.push('closeOpenThinkingBlock'),
    updateTurnHeaderMeta: () => calls.push('updateTurnHeaderMeta'),
    renderCodeForElement: () => calls.push('renderCodeForElement'),
    scheduleAssistantRailRefresh: () => calls.push('scheduleAssistantRailRefresh'),
    debouncedScroll: () => calls.push('debouncedScroll'),
  };
  vm.createContext(sb);
  for (const name of ['getTurnContainer', 'appendTurnNode', 'setSegmentSemanticType', 'getOrCreateSegmentWrapper', 'finalizeLastSegment']) {
    vm.runInContext(extract(name), sb);
  }
  return sb;
}

/** 어시스턴트 턴 컨테이너(.chat-bubble.you) 모형 — 스로틀에 걸려 세그먼트 래퍼가 하나도 없는 상태. */
function makeEmptyTurnContainer() {
  const container = new Element('div');
  container.className = 'chat-bubble you ai-message-empty';
  return container;
}

/** 이미 스트리밍 렌더가 한 번 이상 된 세그먼트(래퍼 + incomplete 블록) 모형. */
function makeContainerWithStreamingSegment(segId, html) {
  const container = makeEmptyTurnContainer();
  const wrapper = new Element('div');
  wrapper.className = 'cc-assistant-message';
  wrapper.setAttribute('data-seg', String(segId));
  const block = new Element('div');
  block.className = 'text-block incomplete';
  block.innerHTML = html;
  wrapper.appendChild(block);
  container.appendChild(wrapper);
  return { container, wrapper, block };
}

test('래퍼가 없는 세그먼트의 확정 꼬리는 래퍼와 블록을 만들어 렌더한다', () => {
  const container = makeEmptyTurnContainer();
  const sb = makeSandbox(container);

  sb.finalizeLastSegment('r1_ai', 1, '<p>딸기를 좋아하신다니 좋습니다.</p>');

  const wrappers = container.querySelectorAll(':scope > .cc-assistant-message[data-seg="1"]');
  assert.equal(wrappers.length, 1, '세그먼트 래퍼 하나가 생겨야 한다');
  const blocks = wrappers[0].querySelectorAll('.text-block');
  assert.equal(blocks.length, 1);
  assert.equal(blocks[0].innerHTML, '<p>딸기를 좋아하신다니 좋습니다.</p>');
  assert.equal(blocks[0].classList.contains('complete'), true);
  assert.equal(blocks[0].classList.contains('incomplete'), false);
  assert.equal(container.classList.contains('ai-message-empty'), false, '첫 콘텐츠가 생기면 빈 상태 표시가 풀려야 한다');
  assert.ok(sb.calls.includes('renderCodeForElement'));
});

test('확정 꼬리가 공백뿐이면 래퍼를 만들지 않는다 (빈 버블 회귀 가드)', () => {
  const container = makeEmptyTurnContainer();
  const sb = makeSandbox(container);

  sb.finalizeLastSegment('r1_ai', 1, '  ');

  assert.equal(container.children.length, 0);
  assert.equal(container.classList.contains('ai-message-empty'), true);
});

test('래퍼가 이미 있으면 새 래퍼를 만들지 않고 그 블록을 제자리에서 확정한다', () => {
  const { container, block } = makeContainerWithStreamingSegment(1, '<p>부분</p>');
  const sb = makeSandbox(container);

  sb.finalizeLastSegment('r1_ai', 1, '<p>부분 전체</p>');

  assert.equal(container.querySelectorAll(':scope > .cc-assistant-message').length, 1);
  assert.equal(block.innerHTML, '<p>부분 전체</p>');
  assert.equal(block.classList.contains('complete'), true);
});

test('segmentId 가 없는 구버전 경로는 블록이 없으면 그대로 아무 일도 하지 않는다', () => {
  const container = makeEmptyTurnContainer();
  const sb = makeSandbox(container);

  sb.finalizeLastSegment('r1_ai', null, '<p>x</p>');

  assert.equal(container.children.length, 0);
});
