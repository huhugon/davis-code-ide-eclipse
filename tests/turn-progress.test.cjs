const BUNDLE = '../davis-code-ide-plugin/web/js/davis-progress.iife.js';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

function mount() {
  const timers = new Map();
  let nextTimer = 0;
  const element = () => ({
    style: {}, classList: { add() {} }, textContent: '',
    querySelector() { return this.verb ??= { textContent: '' }; },
    appendChild(child) { this.child = child; }, remove() {},
  });
  const container = element();
  const sandbox = {
    document: { hidden: false, createElement: element },
    setInterval(fn) { timers.set(++nextTimer, fn); return nextTimer; },
    clearInterval(id) { timers.delete(id); },
  };
  sandbox.window = sandbox;
  vm.createContext(sandbox);
  vm.runInContext(fs.readFileSync(path.join(__dirname, BUNDLE), 'utf8'), sandbox);
  let stalled = 0;
  const progress = sandbox.DavisProgress.createDavisProgress(container, {
    verbs: { thinking: ['Working'], suffix: '...' }, onStall() { stalled++; },
  });
  return {
    progress, container, timers,
    advance(ms) { for (let t = 0; t < ms; t += 50) for (const fn of timers.values()) fn(); },
    stalled: () => stalled,
  };
}

for (const mode of ['requesting', 'responding', 'tool-use']) {
  test(mode + ': silence beyond 45s, 60s and 5min retains progress until explicit completion', () => {
    const h = mount();
    h.progress.setMode(mode); h.progress.start();
    h.advance(610_000);
    assert.equal(h.container.child.style.display, 'flex');
    assert.equal(h.stalled(), 1);
    h.progress.noteActivity();
    h.advance(50);
    assert.equal(h.container.child.style.display, 'flex');
    h.progress.setMode('idle'); h.progress.stop();
    assert.equal(h.container.child.style.display, 'none');
    h.advance(610_000);
    assert.equal(h.container.child.style.display, 'none');
    h.progress.destroy();
    assert.equal(h.timers.size, 0);
  });
}

test('finishing one message does not stop another progress instance', () => {
  const first = mount(), second = mount();
  for (const h of [first, second]) {
    h.progress.setMode('tool-use'); h.progress.start(); h.advance(50_000);
  }
  first.progress.stop();
  assert.equal(first.container.child.style.display, 'none');
  assert.equal(second.container.child.style.display, 'flex');
  first.progress.destroy(); second.progress.destroy();
});

