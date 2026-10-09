// 시작 시 런타임 버전 안내 확인은 런타임이 준비되기 전에 실패해도 간격을 늘려 다시 시도해야 한다.
//
// Eclipse 시작 직후에는 런타임이 몇 초 안에 준비되지 않는 경우가 많다. 예전에는 페이지 로드 3초 뒤 한 번만
// /updates/check 를 요청하고 실패하면 다시 시도하지 않아, 기본 설정을 켜도 배너가 뜨지 않는 경우가 많았다.
// 아래 시험은 가짜 타이머·가짜 XHR 로 chatview.js 의 해당 함수만 떼어 실행한다.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const main = fs
  .readFileSync(path.join(__dirname, '../davis-code-ide-plugin/web/js/chatview.js'), 'utf8')
  .replace(/\r\n/g, '\n');

function extract(name) {
  const start = main.indexOf('function ' + name + '(');
  assert.ok(start >= 0, 'chatview.js 에 ' + name + ' 가 없다');
  return main.slice(start, main.indexOf('\n}', start) + 2);
}

/** 최상위 var 선언 한 줄(예: var UPDATE_CHECK_RETRY_DELAYS_MS = [...];). */
function extractVar(name) {
  const m = main.match(new RegExp('^var ' + name + ' = [^\\n]*;', 'm'));
  assert.ok(m, 'chatview.js 에 var ' + name + ' 가 없다');
  return m[0];
}

const FUNCTIONS = [
  'isAutoUpdateCheckEnabled',
  'scheduleUpdateCheck',
  'startStartupUpdateCheck',
  'stopStartupUpdateCheck',
  'checkForUpdatesInBackground',
];
const VARS = ['UPDATE_CHECK_INITIAL_DELAY_MS', 'UPDATE_CHECK_RETRY_DELAYS_MS', 'updateCheckTimer', 'updateCheckStopped'];

function setup({autoUpdateCheck = true} = {}) {
  const timers = [];
  const requests = [];
  const banners = [];
  const listeners = {};
  let nextId = 1;

  class FakeXhr {
    constructor() {
      requests.push(this);
    }
    open(method, url) {
      this.method = method;
      this.url = url;
    }
    send() {}
    respond(status, body) {
      this.readyState = 4;
      this.status = status;
      this.responseText = body || '';
      if (this.onreadystatechange) this.onreadystatechange();
    }
    /** 네트워크 오류: 브라우저는 readyState 4·status 0 의 readystatechange 뒤에 error 를 보낸다. */
    fail() {
      this.respond(0);
      if (this.onerror) this.onerror();
    }
  }

  const sandbox = {
    console: {info() {}, warn() {}, error() {}},
    JSON,
    setTimeout: (fn, delay) => {
      const id = nextId++;
      timers.push({id, fn, delay});
      return id;
    },
    clearTimeout: (id) => {
      const i = timers.findIndex((t) => t.id === id);
      if (i >= 0) timers.splice(i, 1);
    },
    XMLHttpRequest: FakeXhr,
    getRuntimeUrl: () => 'http://localhost:8123',
    davisGetRuntimePreferences: () => JSON.stringify({stable_only: true, auto_update_check: autoUpdateCheck}),
    showUpdateBanner: (data) => banners.push(data),
    window: {addEventListener: (type, fn) => (listeners[type] = fn)},
  };
  vm.createContext(sandbox);
  vm.runInContext('var pendingUpdate = null;\nvar updateBannerDismissed = false;', sandbox);
  vm.runInContext(VARS.map(extractVar).join('\n'), sandbox);
  vm.runInContext(FUNCTIONS.map(extract).join('\n'), sandbox);

  /** 대기 중인 타이머 하나를 실행한다. */
  function tick() {
    assert.equal(timers.length, 1, '대기 중인 타이머는 하나여야 한다');
    const t = timers.shift();
    t.fn();
    return t.delay;
  }

  return {sandbox, timers, requests, banners, listeners, tick, run: (code) => vm.runInContext(code, sandbox)};
}

const UPDATE = JSON.stringify({update_available: true, current: {version: '3.5.1'}, latest: {version: '3.5.2'}});
const NO_UPDATE = JSON.stringify({update_available: false});

test('시작 시 확인은 DOMContentLoaded 에서 startStartupUpdateCheck 로 시작한다', () => {
  const start = main.indexOf("document.addEventListener('DOMContentLoaded'");
  const handlers = main.slice(start);
  assert.match(handlers, /startStartupUpdateCheck\(\)/);
});

test('첫 시도가 실패하면 다시 시도해 배너를 띄운다', () => {
  const env = setup();
  env.run('startStartupUpdateCheck()');

  assert.equal(env.tick(), env.run('UPDATE_CHECK_INITIAL_DELAY_MS'));
  assert.equal(env.requests.length, 1);
  assert.match(env.requests[0].url, /^http:\/\/localhost:8123\/updates\/check\?stable_only=true$/);
  env.requests[0].fail();

  assert.equal(env.tick(), env.run('UPDATE_CHECK_RETRY_DELAYS_MS[0]'));
  env.requests[1].respond(503);

  assert.equal(env.tick(), env.run('UPDATE_CHECK_RETRY_DELAYS_MS[1]'));
  env.requests[2].respond(200, UPDATE);

  assert.equal(env.banners.length, 1);
  assert.equal(env.banners[0].latest.version, '3.5.2');
  assert.equal(env.timers.length, 0, '성공 뒤에는 타이머를 남기지 않는다');
});

test('네트워크 오류 한 번에 재시도를 한 번만 잡는다(readystatechange 와 error 가 둘 다 와도)', () => {
  const env = setup();
  env.run('startStartupUpdateCheck()');
  env.tick();
  env.requests[0].fail();
  assert.equal(env.timers.length, 1);
  env.requests[0].ontimeout && env.requests[0].ontimeout();
  assert.equal(env.timers.length, 1);
});

test('재시도 간격은 늘어나고 상한에 이르면 멈춘다', () => {
  const env = setup();
  const retries = env.run('UPDATE_CHECK_RETRY_DELAYS_MS.slice()');
  assert.ok(retries.length > 0);
  for (let i = 1; i < retries.length; i++) assert.ok(retries[i] > retries[i - 1], '간격이 늘어나야 한다');

  env.run('startStartupUpdateCheck()');
  const delays = [];
  for (let i = 0; i <= retries.length; i++) {
    delays.push(env.tick());
    env.requests[i].fail();
  }

  assert.deepEqual(delays.slice(1), [...retries]);
  assert.equal(env.requests.length, retries.length + 1, '첫 시도 + 재시도 상한');
  assert.equal(env.timers.length, 0, '상한 뒤에는 더 시도하지 않는다');
  assert.equal(env.banners.length, 0);
});

test('4xx 응답은 런타임 준비 문제가 아니므로 다시 시도하지 않는다', () => {
  const env = setup();
  env.run('startStartupUpdateCheck()');
  env.tick();
  env.requests[0].respond(404);
  assert.equal(env.timers.length, 0);
});

test('사용자가 배너를 닫은 뒤에는 시도하지 않는다', () => {
  const env = setup();
  env.run('startStartupUpdateCheck()');
  env.tick();
  env.requests[0].fail();

  env.run('updateBannerDismissed = true');
  env.tick();

  assert.equal(env.requests.length, 1);
  assert.equal(env.timers.length, 0);
});

test('다른 경로로 이미 배너를 띄웠으면 시도하지 않는다', () => {
  const env = setup();
  env.run('startStartupUpdateCheck()');
  env.tick();
  env.requests[0].fail();

  env.run('pendingUpdate = {update_available: true}');
  env.tick();

  assert.equal(env.requests.length, 1);
});

test('auto_update_check=false 면 시도하지 않는다', () => {
  const env = setup({autoUpdateCheck: false});
  env.run('startStartupUpdateCheck()');
  if (env.timers.length) env.tick();

  assert.equal(env.requests.length, 0);
  assert.equal(env.timers.length, 0);
});

test('성공하면 배너를 한 번만 띄우고 더 시도하지 않는다', () => {
  const env = setup();
  env.run('startStartupUpdateCheck()');
  env.tick();
  env.requests[0].respond(200, UPDATE);

  assert.equal(env.banners.length, 1);
  assert.equal(env.requests.length, 1);
  assert.equal(env.timers.length, 0);
});

test('새 버전이 없다는 응답도 성공이므로 더 시도하지 않는다', () => {
  const env = setup();
  env.run('startStartupUpdateCheck()');
  env.tick();
  env.requests[0].respond(200, NO_UPDATE);

  assert.equal(env.banners.length, 0);
  assert.equal(env.timers.length, 0);
});

test('웹뷰를 떠나면(pagehide) 대기 중인 재시도 타이머를 지운다', () => {
  const env = setup();
  env.run('startStartupUpdateCheck()');
  env.tick();
  env.requests[0].fail();
  assert.equal(env.timers.length, 1);

  env.listeners.pagehide();

  assert.equal(env.timers.length, 0);
});

test('웹뷰를 떠난 뒤 진행 중이던 요청이 실패해도 타이머를 새로 만들지 않는다', () => {
  const env = setup();
  env.run('startStartupUpdateCheck()');
  env.tick();

  env.listeners.pagehide();
  env.requests[0].fail();

  assert.equal(env.timers.length, 0);
});
