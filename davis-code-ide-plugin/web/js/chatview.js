/* ChatView JavaScript Functions */

// Console 로그를 Eclipse로 리다이렉트
(function() {
    // 원본 console 메서드들 백업
    var originalConsole = {
        log: console.log,
        info: console.info,
        warn: console.warn,
        error: console.error,
        debug: console.debug
    };

    // console.log를 Eclipse로 전달하는 함수
    function sendToEclipse(level, args) {
        var argsArray = Array.prototype.slice.call(args);
        var message = argsArray.map(function(arg) {
            if (typeof arg === 'object') {
                try {
                    return JSON.stringify(arg);
                } catch (e) {
                    return String(arg);
                }
            }
            return String(arg);
        }).join(' ');

        // Eclipse로 전송
        if (typeof eclipseConsoleLog === 'function') {
            try {
                eclipseConsoleLog(level, message);
            } catch (e) {
                // Eclipse 함수 호출 실패시 원본 콘솔로 폴백
                originalConsole.error('Failed to send log to Eclipse:', e);
            }
        }

        // 브라우저 콘솔에도 출력 (개발시 편의를 위해)
        originalConsole[level === 'INFO' ? 'log' : level.toLowerCase()].apply(console, args);
    }

    // console 메서드들 오버라이드
    console.log = function() { sendToEclipse('INFO', arguments); };
    console.info = function() { sendToEclipse('INFO', arguments); };
    console.warn = function() { sendToEclipse('WARN', arguments); };
    console.error = function() { sendToEclipse('ERROR', arguments); };
    console.debug = function() { sendToEclipse('DEBUG', arguments); };

    console.info('Console redirection to Eclipse initialized');
})();

// Global error and unhandled promise rejection handler
(function() {
    // Global error event handler
    window.addEventListener('error', function(event) {
        var errorMsg = 'Uncaught Error: ' + event.message;
        var errorDetails = 'File: ' + event.filename +
                          ', Line: ' + event.lineno +
                          ', Column: ' + event.colno;

        if (event.error && event.error.stack) {
            errorDetails += '\nStack: ' + event.error.stack;
        }

        console.error(errorMsg, errorDetails);

        // Prevent default browser error handling
        // event.preventDefault(); // 주석: 필요시 활성화

        return false;
    });

    // Unhandled promise rejection handler
    window.addEventListener('unhandledrejection', function(event) {
        var reason = event.reason;
        var errorMsg = 'Unhandled Promise Rejection: ';

        if (reason && reason.message) {
            errorMsg += reason.message;
        } else {
            errorMsg += String(reason);
        }

        if (reason && reason.stack) {
            errorMsg += '\nStack: ' + reason.stack;
        }

        console.error(errorMsg);

        // Prevent default unhandled rejection handling
        // event.preventDefault(); // 주석: 필요시 활성화
    });

    console.info('Global error handlers initialized');
})();

// Prevent Ctrl + Mouse Wheel zoom
(function() {
    document.addEventListener('wheel', function(e) {
        if (e.ctrlKey) {
            e.preventDefault();
        }
    }, { passive: false });

    console.info('Browser zoom prevention initialized');
})();

// Feature Flags
// ========== SVG Icon Constants (Claude Code style, 14x14, stroke 1.5) ==========
var SVG = {
    chat:    '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M2 3h12v8H4l-2 2V3z"/></svg>',
    edit:    '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M11.5 1.5l3 3L5 14H2v-3L11.5 1.5z"/></svg>',
    agent:   '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4" width="10" height="8" rx="1"/><path d="M6 4V2M10 4V2M6 9h.01M10 9h.01M5 12v2M11 12v2"/></svg>',
    tool:    '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M10 2a3 3 0 0 0-2.8 4.1L2 11.3V14h2.7l5.2-5.2A3 3 0 1 0 10 2z"/></svg>',
    search:  '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><circle cx="7" cy="7" r="4.5"/><path d="M10.5 10.5L14 14"/></svg>',
    bolt:    '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M9 1L3 9h4l-1 6 6-8H8l1-6z"/></svg>',
    gear:    '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><circle cx="8" cy="8" r="2.5"/><path d="M8 1v2M8 13v2M1 8h2M13 8h2M3 3l1.4 1.4M11.6 11.6L13 13M13 3l-1.4 1.4M4.4 11.6L3 13"/></svg>',
    trash:   '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M2 4h12M5 4V2h6v2M6 7v5M10 7v5"/><path d="M3 4l1 10h8l1-10"/></svg>',
    info:    '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><circle cx="8" cy="8" r="6.5"/><path d="M8 7v4M8 5h.01"/></svg>',
    warn:    '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M8 1L1 14h14L8 1zM8 6v4M8 12h.01"/></svg>',
    alert:   '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><circle cx="8" cy="8" r="6.5"/><path d="M8 4v5M8 11h.01"/></svg>',
    save:    '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M2 2h9l3 3v9H2V2z"/><path d="M5 2v4h5V2M5 14v-4h6v4"/></svg>',
    sparkle: '<svg width="14" height="14" viewBox="0 0 16 16" fill="currentColor"><path d="M8 0l1.5 5.5L15 8l-5.5 1.5L8 15l-1.5-5.5L1 8l5.5-1.5z"/></svg>',
    code:    '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M5 4L1 8l4 4M11 4l4 4-4 4M9 2l-2 12"/></svg>',
    file:    '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M3 1h7l3 3v11H3V1z"/><path d="M10 1v3h3"/></svg>',
    plug:    '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M5 1v5M11 1v5M3 6h10v3a5 5 0 01-10 0V6zM8 14v1"/></svg>',
    person:  '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><circle cx="8" cy="5" r="3"/><path d="M2 15c0-3.3 2.7-6 6-6s6 2.7 6 6"/></svg>'
};

var FEATURE_FLAGS = {
    // Incremental message update: only update last incomplete text block
    // true: New incremental update (optimized, less DOM redraw)
    // false: Legacy full update (existing behavior)
    INCREMENTAL_MESSAGE_UPDATE: false  // Default: false (legacy mode)
};

// ========== Davis Progress (인라인 인스턴스 + bridge 호환 API) ==========
// 메시지마다 새 인스턴스를 생성한다. verbs는 한 번 fetch해서 캐시.
var __davisVerbs = null;        // 캐시된 verbs.ko.json
var __davisVerbsPromise = null; // 비동기 로드 중 promise
var __davisStreamingInstance = null;     // 현재 streaming 메시지의 인스턴스
var __davisStreamingContainer = null;    // 현재 streaming 메시지의 컨테이너 element
var __davisStreamingMode = 'idle';
var __davisStreamingHint = null;

function isValidVerbsData(data) {
    if (!data || typeof data !== 'object' || Array.isArray(data)) return false;
    if (!('suffix' in data) || typeof data.suffix !== 'string') return false;
    var requiredCategories = ['thinking', 'crafting', 'searching', 'cooking', 'nature', 'playful'];
    for (var i = 0; i < requiredCategories.length; i++) {
        var key = requiredCategories[i];
        if (key in data && Array.isArray(data[key]) && data[key].length > 0) {
            return true;
        }
    }
    return false;
}

function loadDavisVerbs() {
    if (__davisVerbs) return Promise.resolve(__davisVerbs);
    if (__davisVerbsPromise) return __davisVerbsPromise;
    __davisVerbsPromise = fetch('data/verbs.ko.json', { cache: 'force-cache' })
        .then(function(r) { return r.ok ? r.json() : null; })
        .then(function(data) {
            if (isValidVerbsData(data)) {
                __davisVerbs = data;
                return data;
            }
            console.warn('[DavisProgress] verbs.ko.json invalid; using minimal fallback');
            __davisVerbs = {
                suffix: ' 중…',
                thinking: ['고민하는', '생각하는'],
                crafting: ['엮는', '빚는', '다듬는'],
                searching: ['뒤지는', '찾는'],
                cooking: ['버무리는', '끓이는'],
                nature: ['피워내는', '자라는'],
                playful: ['기지개 켜는', '리듬 타는']
            };
            return __davisVerbs;
        })
        .catch(function(e) {
            console.warn('[DavisProgress] verbs fetch failed:', e);
            __davisVerbs = {
                suffix: ' 중…',
                thinking: ['고민하는'],
                crafting: ['다듬는'],
                searching: ['뒤지는'],
                cooking: ['버무리는'],
                nature: ['자아내는'],
                playful: ['기지개 켜는']
            };
            return __davisVerbs;
        });
    return __davisVerbsPromise;
}

// 페이지 로드 시 미리 verbs 캐시
if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', function() { loadDavisVerbs(); });
} else {
    loadDavisVerbs();
}

// 인스턴스 생성/마운트. container element 안에 davis-progress mount.
function mountDavisProgress(container, opts) {
    if (typeof window.DavisProgress !== 'object' ||
        typeof window.DavisProgress.createDavisProgress !== 'function') {
        console.warn('[DavisProgress] iife bundle not loaded');
        return null;
    }
    var instance = window.DavisProgress.createDavisProgress(container, {
        verbs: __davisVerbs || (opts && opts.verbsFallback) || {
            suffix: ' 중…',
            thinking: ['고민하는'], crafting: ['다듬는'], searching: ['뒤지는'],
            cooking: ['버무리는'], nature: ['자아내는'], playful: ['기지개 켜는']
        }
    });
    instance.start();
    instance.setMode((opts && opts.initialMode) || 'requesting');
    if (opts && opts.initialHint) instance.setHint(opts.initialHint);
    return instance;
}

// HIL(approval/user_question) 응답 대기 동안 davis-progress 유지를 위한 플래그.
// showUserQuestion / showApprovalModal 진입 시 true, dismiss 시 false.
window.__davisHilActive = false;
// 스트림 활성 여부 — STREAM_END 이후 늦은 tool_result가 indicator를 다시 띄우지 않도록.
window.__davisStreamActive = false;
// 히스토리 재생 중 — 서브 에이전트 자동 펼침 억제 (VSCode isLoadingHistoryRef 패리티)
window.__davisHistoryLoading = false;

function isAgentTaskInProgress(container) {
    if (!container || !container.classList.contains('agent-task-running')) {
        return false;
    }
    if (container.classList.contains('agent-task-cancelled')) {
        return false;
    }
    var statusEl = container.querySelector('.task-status');
    return !(statusEl && statusEl.classList.contains('cancelled'));
}

function collapseAgentTaskIfInactive(container) {
    if (!container || isAgentTaskInProgress(container)) {
        return;
    }
    setAgentTaskExpanded(container, false);
}

function finalizeHistoryReplayAgentTasks() {
    document.querySelectorAll('.agent-task-container').forEach(collapseAgentTaskIfInactive);
}

function setHistoryLoading(flag) {
    window.__davisHistoryLoading = !!flag;
    if (flag) {
        document.body.classList.add('history-replay');
        return;
    }
    document.body.classList.remove('history-replay');
    finalizeHistoryReplayAgentTasks();
}

function setAgentTaskExpanded(container, expanded) {
    if (!container) {
        return;
    }
    var taskContent = container.querySelector('.agent-task-content');
    var accordionIcon = container.querySelector('.task-accordion-icon');
    if (!taskContent) {
        return;
    }
    if (expanded) {
        taskContent.classList.remove('collapsed');
        if (accordionIcon) {
            accordionIcon.classList.add('is-expanded');
        }
    } else {
        taskContent.classList.add('collapsed');
        if (accordionIcon) {
            accordionIcon.classList.remove('is-expanded');
        }
    }
}

function shouldAgentTaskAutoExpand(container) {
    return isAgentTaskInProgress(container) && !window.__davisHistoryLoading;
}

function isHilUiOpen() {
    return !!(document.getElementById('hil-question-widget')
        || document.getElementById('tool-approval-widget')
        || document.getElementById('plan-approval-widget'));
}
// HIL 진입 직전 mode 보존 — leave 후 시각 일관성 유지를 위해. idle/null이면 'tool-use' 폴백.
var __davisModeBeforeHil = null;

// Bridge 호환 API — 현재 streaming 인스턴스에 위임.
window.davisSetMode = function(mode) {
    // HIL 대기 중에는 'idle' 무시 — STREAM_END가 도착해도 indicator 유지.
    // 직전 mode가 있으면 그것을 보존 (예: 'responding'/'tool-use'), 없으면 'tool-use' 폴백.
    // HIL 위젯이 실제로 열려 있을 때만 보류 (플래그만 남은 경우 STREAM_END에서 정리 가능).
    if (mode === 'idle' && window.__davisHilActive && isHilUiOpen()) {
        var keep = (__davisModeBeforeHil && __davisModeBeforeHil !== 'idle')
            ? __davisModeBeforeHil
            : 'tool-use';
        console.debug('[davis-progress] HIL 대기 중 → setMode(idle) 보류, ' + keep + ' 유지');
        if (__davisStreamingInstance && typeof __davisStreamingInstance.setMode === 'function') {
            __davisStreamingInstance.setMode(keep);
        }
        __davisStreamingMode = keep;
        return;
    }
    __davisStreamingMode = mode;
    if (__davisStreamingInstance && typeof __davisStreamingInstance.setMode === 'function') {
        __davisStreamingInstance.setMode(mode);
    }
};

window.davisSetHint = function(text) {
    var safeText = text == null ? null : JSON.parse(JSON.stringify(text));
    __davisStreamingHint = safeText;
    if (__davisStreamingInstance && typeof __davisStreamingInstance.setHint === 'function') {
        __davisStreamingInstance.setHint(safeText);
    }
};

window.davisNoteActivity = function() {
    if (__davisStreamingInstance && typeof __davisStreamingInstance.noteActivity === 'function') {
        __davisStreamingInstance.noteActivity();
    }
};

// HIL 위젯/모달 진입·이탈 시점 신호 — JS 측 다른 흐름이 호출.
window.davisHilEnter = function() {
    window.__davisHilActive = true;
    // 직전 mode 저장 (idle이면 'tool-use' 폴백). leave 후 streamMode가 그대로 보존된다.
    __davisModeBeforeHil = (__davisStreamingMode && __davisStreamingMode !== 'idle')
        ? __davisStreamingMode
        : 'tool-use';
    if (__davisStreamingInstance && typeof __davisStreamingInstance.setMode === 'function') {
        __davisStreamingInstance.setMode(__davisModeBeforeHil);
    }
    __davisStreamingMode = __davisModeBeforeHil;
};

window.davisHilLeave = function() {
    window.__davisHilActive = false;
    __davisModeBeforeHil = null;
    // 카드 대기 중 터미널 종료로 보류된 idle 적용 — 활성 스트림이 없을 때만
    // (카드 응답이 재개 스트림을 만들면 그 스트림의 종료가 idle 을 담당한다).
    if (window.__davisPendingIdleAfterHil && !window.__davisStreamActive) {
        window.__davisPendingIdleAfterHil = false;
        window.davisSetMode('idle');
        if (typeof window.davisSetHint === 'function') {
            window.davisSetHint(null);
        }
    }
};

window.davisOnStreamStart = function(messageId) {
    window.__davisStreamActive = true;
    // 새 스트림이 시작되면 보류 idle 은 무효 — 이 스트림의 종료가 idle 을 담당한다.
    window.__davisPendingIdleAfterHil = false;
    if (messageId) {
        // DC-1112: Java 는 이 함수를 새로 발급된(별칭이 걸렸을 수 있는) messageId로 직접 호출하므로
        // 여기서도 원본(=최초) 버블 id로 치환해야 스트리밍 대상이 재사용된 버블에서 벗어나지 않는다.
        _currentStreamingMessageId = (typeof resolveBubbleMessageId === 'function')
            ? resolveBubbleMessageId(messageId) : messageId;
    }
};

window.davisOnStreamEnd = function(messageId) {
    window.__davisStreamActive = false;
    finalizeMessageStreamingUi(messageId);
};

/**
 * 외부 lane 스트림(인터리브된 세션 루프 턴)의 종료 — current 스트림이 진행 중이면
 * 전역 상태(__davisStreamActive·idle 모드)는 건드리지 않고 해당 버블만 마감한다.
 * current 가 없을 때만 일반 종료와 동일하게 idle 까지 적용한다.
 */
window.davisOnForeignStreamEnd = function(messageId) {
    if (window.__davisStreamActive) {
        onResponseComplete(messageId);
    } else {
        window.davisOnStreamEnd(messageId);
    }
};

// Performance optimization variables
var renderCodeTimeout = null;
var scrollTimeout = null;
var lastProcessedMessageElement = null; // [DEPRECATED] No longer used - kept for backward compatibility
var updateParagraphCodeTimeout = null; // Debounce for code rendering in updateLastParagraph
var lastScrollTime = 0; // For throttle + debounce hybrid scroll

// Message update debounce variables
var messageUpdateTimers = {};
var pendingMessageUpdates = {};

// Auto-scroll control variables
var autoScrollEnabled = true;  // 자동 스크롤 활성화 상태
var userScrolling = false;     // 사용자가 스크롤 중인지 여부
var programmaticScroll = false; // 프로그램에 의한 스크롤인지 여부

// RAF 추종 스크롤 — 목표만 갱신하고 프레임마다 접근 (즉시 점프로 인한 jitter 방지)
var _smoothScrollTarget = 0;
var _smoothScrollRaf = null;

function showStatus(message) {
    var content = document.getElementById('content');
    content.innerHTML = '<div class="status-message"><p>' + message + '</p></div>';
}

function showTemporaryStatus(message) {
    var content = document.getElementById('content');

    // Remove any existing temporary status
    var existingStatus = content.querySelector('.temporary-status');
    if (existingStatus) {
        existingStatus.parentNode.removeChild(existingStatus);
    }

    // Create temporary status message with loading spinner
    var statusDiv = document.createElement('div');
    statusDiv.className = 'temporary-status';
    statusDiv.innerHTML = '<div class="status-message"><span class="loading-spinner"></span><p style="margin: 0;">' + message + '</p></div>';

    // Insert at the top of content
    content.insertBefore(statusDiv, content.firstChild);

    // Auto-scroll to bottom to see the latest messages
    content.scrollTop = content.scrollHeight;
}

function hideTemporaryStatus() {
    var content = document.getElementById('content');
    var existingStatus = content.querySelector('.temporary-status');
    if (existingStatus) {
        existingStatus.parentNode.removeChild(existingStatus);
    }
}

function showConnectionCheckingMessage(message) {
    console.debug('Showing connection checking message:', message);
    showTemporaryStatus(message || '연결 확인 중...');
}

function hideConnectionCheckingMessage() {
    console.debug('Hiding connection checking message');
    hideTemporaryStatus();
}

// Global runtime status cache for version popup
var currentRuntimeInfo = {
    status: 'UNKNOWN',
    provider: null,
    model: null,
    error: null
};

// ========== External Runtime Mode ==========
// _externalMode 변수 선언 및 setExternalMode/getExternalSuffix/updateExternalModeTexts
// 함수의 실제 정의는 파일 하단(약 8698줄~)에 있음. 동일 정의가 중복되어 있던 것을 제거함.
var _externalMode = false;

/**
 * Update runtime status display
 * Called from Java: ChatContentView.updateRuntimeStatusUI()
 *
 * @param {string} status - RUNNING, STOPPED, STARTING, STOPPING, RESTARTING, DEGRADED, INCOMPATIBLE, ERROR, UNKNOWN, NOT_INSTALLED
 * @param {string} action - install, start, restart, update, settings, none, loading
 * @param {string|null} provider - LLM provider name (e.g., "openrouter")
 * @param {string|null} model - LLM model name (e.g., "gpt-4o-mini")
 * @param {string|null} error - Error message if status is ERROR or DEGRADED
 */
function updateRuntimeStatus(status, action, provider, model, error) {
    // Cache runtime info for version popup
    currentRuntimeInfo.status = status;
    currentRuntimeInfo.provider = provider;
    currentRuntimeInfo.model = model;
    currentRuntimeInfo.error = error;

    var statusEl = document.getElementById('runtime-status');
    var infoEl = document.getElementById('runtime-status-info');
    var btn = document.getElementById('runtime-action-btn');

    if (!statusEl) {
        console.warn('runtime-status element not found');
        return;
    }

    // Status text mapping
    var statusTexts = {
        'RUNNING': '연결됨',
        'STOPPED': '중지됨',
        'STARTING': '시작 중...',
        'STOPPING': '종료 중...',
        'RESTARTING': '리로드 중...',
        'DEGRADED': 'LLM 설정 필요',
        'CONFIGURING': '설정 중...',
        'INCOMPATIBLE': '업데이트 필요',
        'AUTH_FAILED': '인증 실패',
        'AUTH_WAITING': '인증 대기(서버 연결 중)',
        'ERROR': '오류',
        'UNKNOWN': '확인 중...',
        'NOT_INSTALLED': '미설치'
    };

    // Detailed tooltip descriptions for each status
    var statusTooltips = {
        'RUNNING': '🟢 연결됨 — AI 어시스턴트가 정상 작동 중입니다. 질문을 입력하세요.',
        'STOPPED': '⚪ 중지됨 — 런타임이 중지되었습니다. 시작 버튼을 눌러주세요.',
        'STARTING': '🟡 시작 중 — 런타임을 시작하고 있습니다. 잠시만 기다려주세요.',
        'STOPPING': '🟡 종료 중 — 런타임을 종료하고 있습니다.',
        'RESTARTING': '🟡 리로드 중 — 런타임을 재시작하고 있습니다.',
        'DEGRADED': '🟠 LLM 설정 필요 — 런타임은 동작하지만 LLM 연결 설정이 필요합니다.',
        'CONFIGURING': '🟡 설정 중 — 시스템을 구성하고 있습니다.',
        'INCOMPATIBLE': '🟣 업데이트 필요 — AXGentic Code 버전이 호환되지 않습니다. 업데이트해주세요.',
        'AUTH_FAILED': '🔴 인증 실패 — 라이선스 키를 확인해주세요. (설정 > AXGentic Code)',
        'AUTH_WAITING': '🟡 인증 대기 — 관리 서버에 연결할 수 없어 최대 30초 간격으로 인증을 다시 시도하고 있습니다. 연결되면 자동으로 인증합니다.',
        'ERROR': '🔴 오류 — 연결에 문제가 발생했습니다. 설정에서 포트와 런타임 상태를 확인하세요.',
        'UNKNOWN': '🟡 확인 중 — 런타임 상태를 확인하고 있습니다.',
        'NOT_INSTALLED': '⚪ 미설치 — 런타임이 설치되지 않았습니다. 설치를 진행해주세요.'
    };

    // In-progress states that need spinner
    var inProgressStates = ['STARTING', 'STOPPING', 'RESTARTING', 'CONFIGURING', 'UNKNOWN', 'AUTH_WAITING'];
    var isInProgress = inProgressStates.indexOf(status) !== -1;

    // Update status dot only (no text) with color category
    var statusText = statusTexts[status] || status;
    // Color categories: green(connected), yellow(connecting), red(disconnected)
    var connectedStates = ['RUNNING'];
    var connectingStates = ['STARTING', 'STOPPING', 'RESTARTING', 'CONFIGURING', 'UNKNOWN', 'AUTH_WAITING'];
    var colorCategory;
    if (connectedStates.indexOf(status) !== -1) {
        colorCategory = 'status-green';
    } else if (connectingStates.indexOf(status) !== -1) {
        colorCategory = 'status-yellow';
    } else {
        colorCategory = 'status-red';
    }

    // VS Code parity: render proper CSS dot with animations
    var dotClass = 'status-dot';
    if (status === 'RUNNING') {
        dotClass += ' status-connected';
        // Add pulse on transition to connected
        if (statusEl.getAttribute('data-prev-status') && statusEl.getAttribute('data-prev-status') !== 'RUNNING') {
            dotClass += ' status-connected-pulse';
        }
    } else if (isInProgress) {
        dotClass += ' status-connecting-blink';
    } else if (status === 'STOPPED' || status === 'NOT_INSTALLED') {
        dotClass += ' status-stopped';
    } else {
        dotClass += ' status-error';
    }
    statusEl.innerHTML = '<span class="' + dotClass + '"></span>';
    statusEl.setAttribute('data-prev-status', status);
    statusEl.className = colorCategory;
    var tooltip = statusTooltips[status] || statusText;
    if (error) {
        tooltip = tooltip + '\n\n상세: ' + error;
    }
    statusEl.title = tooltip;

    // Update info (error message only)
    if (infoEl) {
        if (error && (status === 'ERROR' || status === 'DEGRADED')) {
            var truncatedError = error.length > 25 ? error.substring(0, 25) + '...' : error;
            infoEl.textContent = truncatedError;
            infoEl.style.display = 'inline';
        } else {
            infoEl.style.display = 'none';
        }
    }

    // Update action button (skip if action is null — e.g. from updateExternalModeTexts)
    if (btn && action) {
        updateRuntimeActionButton(btn, action);
    }

    // Hide any existing connection failed overlay (replaced by status-based UI)
    hideConnectionFailedOverlay();

    // Enable/disable send button based on runtime status
    // Only enable when runtime is RUNNING (DEGRADED means LLM not configured, so disable)
    var canSend = (status === 'RUNNING');
    setSendButtonEnabled(canSend);

    // Update model badge
    updateModelBadge(model);

    console.debug('Runtime status updated: ' + status + ', action: ' + action + ', canSend: ' + canSend);
}

/**
 * Update action button based on action type
 */
function updateRuntimeActionButton(btn, action) {
    // Reset class
    btn.className = '';

    switch (action) {
        case 'install':
            btn.textContent = '설치';
            btn.className = 'install';
            btn.style.display = 'inline-block';
            btn.disabled = false;
            btn.onclick = function() { runtimeActionClicked('install'); };
            break;
        case 'start':
            btn.textContent = _externalMode ? '연결' : '시작';
            btn.className = 'start';
            btn.style.display = 'inline-block';
            btn.disabled = false;
            btn.onclick = function() { runtimeActionClicked('start'); };
            break;
        case 'restart':
            btn.textContent = '리로드';
            btn.className = 'restart';
            btn.style.display = 'inline-block';
            btn.disabled = false;
            btn.onclick = function() { runtimeActionClicked('restart'); };
            break;
        case 'update':
            btn.textContent = '업데이트';
            btn.className = 'update';
            btn.style.display = 'inline-block';
            btn.disabled = false;
            btn.onclick = function() { runtimeActionClicked('update'); };
            break;
        case 'settings':
            btn.textContent = '설정';
            btn.className = 'settings';
            btn.style.display = 'inline-block';
            btn.disabled = false;
            btn.onclick = function() { runtimeActionClicked('settings'); };
            break;
        case 'loading':
        case 'none':
        default:
            btn.style.display = 'none';
            break;
    }
}

/**
 * Called when user clicks action button
 * Calls Java function via BrowserFunction or handles locally
 */
function runtimeActionClicked(action) {
    console.info('Runtime action clicked: ' + action);

    // Settings action opens Eclipse Preferences page
    if (action === 'settings') {
        if (typeof davisOpenRuntimePreferences === 'function') {
            davisOpenRuntimePreferences();
        } else {
            console.warn('davisOpenRuntimePreferences not available, falling back to settings popup');
            showSettingsPopup();
        }
        return;
    }

    // Other actions go to Java
    if (typeof davisRuntimeAction === 'function') {
        davisRuntimeAction(action);
    } else {
        console.warn('davisRuntimeAction function not available');
    }
}

function showConnectionFailedOverlay(message) {
    var content = document.getElementById('content');

    // Remove any existing overlay
    var existingOverlay = content.querySelector('.connection-failed-overlay');
    if (existingOverlay) {
        existingOverlay.parentNode.removeChild(existingOverlay);
    }

    // Create full-screen overlay
    var overlayDiv = document.createElement('div');
    overlayDiv.className = 'connection-failed-overlay';
    overlayDiv.innerHTML = '<div class="overlay-content">' +
        '<div class="overlay-header">' +
            '<div class="error-icon">' + SVG.warn + '</div>' +
            '<button onclick="hideConnectionFailedOverlay();" class="close-btn">✕</button>' +
        '</div>' +
        '<div class="error-message">' + message + '</div>' +
        '<div class="overlay-actions">' +
            '<button onclick="handleRetryConnection();" class="retry-btn">재연결' + getExternalSuffix() + '</button>' +
            '<button onclick="hideConnectionFailedOverlay(); davisClearChat();" class="new-chat-btn">새 채팅 시작</button>' +
        '</div>' +
    '</div>';

    // Add overlay to content
    content.appendChild(overlayDiv);
}

function handleRetryConnection() {
    // Hide overlay immediately when retry is initiated
    hideConnectionFailedOverlay();

    // Call Java method to retry connection
    davisRetryConnection();
}

function updateOverlayMessage(message) {
    var overlay = document.querySelector('.connection-failed-overlay');
    if (overlay) {
        var messageElement = overlay.querySelector('.error-message');
        if (messageElement) {
            messageElement.innerHTML = message;
        }
    }
}

function hideConnectionFailedOverlay() {
    var content = document.getElementById('content');
    var existingOverlay = content.querySelector('.connection-failed-overlay');
    if (existingOverlay) {
        existingOverlay.parentNode.removeChild(existingOverlay);
		setNewChatEnabled(true);
    }
}

function showWelcomeMessage() {
    var welcomeDiv = document.getElementById('welcome');
    if (welcomeDiv) {
        welcomeDiv.classList.remove('hidden');
    }
}

function hideWelcomeMessage() {
    var welcomeDiv = document.getElementById('welcome');
    if (welcomeDiv) {
        welcomeDiv.classList.add('hidden');
    }
}



function showChatInterface() {
    var welcomeDiv = document.getElementById('welcome');
    if (welcomeDiv) {
        welcomeDiv.classList.add('hidden');
    }
}

// DC-1112: 같은 턴 안에서 run_command/서브에이전트 실행 등으로 런타임이 새 streamId(=새 messageId)를
// 발급해도, 그 사이 새 user 메시지가 없었다면 같은 턴의 버블을 재사용하기 위한 매핑.
// key = 새로 발급된 messageId, value = 실제로 재사용되는 원본(=최초) 버블의 messageId.
// 리셋: 새 user 메시지가 시작될 때(appendMessage role==='user').
var _turnBubbleAlias = {};
var _activeTurnAssistantBubbleId = null;

/** messageId를 (있다면) 실제로 재사용된 원본 버블의 messageId로 치환한다. 별칭 없으면 그대로 반환. */
function resolveBubbleMessageId(messageId) {
    return _turnBubbleAlias[messageId] || messageId;
}

/**
 * 세션 루프 합성 턴 경계 — 사용자 버블 없이 시작하는 턴(루프 재주입·종료 알림 턴) 앞에서
 * 같은 턴 버블 재사용(DC-1112) 매핑을 리셋한다. 리셋하지 않으면 "새 user 메시지 없음 =
 * 같은 턴 진행 중"으로 오판해 루프 턴들이 직전 턴 버블에 병합된다.
 * (라이브: ChatContentView 의 루프 턴 stream_start, 재생: isMeta chat_request 가 호출)
 */
function davisMarkLoopTurnBoundary() {
    _activeTurnAssistantBubbleId = null;
}

/**
 * 턴 도중 입력(ADR-071)이 반영된 시점에 대화 순서를 [답변1][사용자][답변2] 로 만든다.
 * 진행 중 답변 버블은 그 자리에서 마감(인디케이터·턴 타이머 정지)하고 사용자 버블을 아래에 붙인 뒤,
 * 이후 오는 청크·도구 호출이 새 답변 버블로 이어지도록 turn 별칭(_turnBubbleAlias)을 새 버블로 옮긴다.
 * Java 는 같은 aiMessageId 로 계속 호출하고 resolveBubbleMessageId 가 새 버블로 해석하므로 턴 단위
 * 처리(turn_end·토큰 사용량·취소)는 같은 턴으로 유지되고 버블만 나뉜다.
 * 진행 중 답변 버블이 없으면 사용자 버블만 붙이고 턴 매핑·스트리밍 추적을 보존한다.
 */
function davisInsertInjectedUserMessage(userMessageId, aiMessageId) {
    var baseId = aiMessageId ? resolveBubbleMessageId(aiMessageId) : null;
    var oldEl = baseId ? document.getElementById('message-' + baseId) : null;
    if (!oldEl) {
        var savedTurnBubble = _activeTurnAssistantBubbleId;
        var savedStreaming = _currentStreamingMessageId;
        appendMessage(userMessageId, 'user');
        _activeTurnAssistantBubbleId = savedTurnBubble;
        if (savedStreaming) {
            _currentStreamingMessageId = savedStreaming;
        }
        return;
    }
    var streamId = oldEl.getAttribute('data-stream-id');
    var turnId = oldEl.getAttribute('data-turn-id');
    var startedAt = oldEl.getAttribute('data-turn-started-at');
    removeDavisingIndicator(oldEl);
    stopTurnTicker(oldEl);

    appendMessage(userMessageId, 'user');

    var newId = aiMessageId + '_after_' + userMessageId;
    Object.keys(_turnBubbleAlias).forEach(function (k) {
        if (_turnBubbleAlias[k] === baseId) _turnBubbleAlias[k] = newId;
    });
    _turnBubbleAlias[aiMessageId] = newId;
    _turnBubbleAlias[baseId] = newId;
    appendMessage(newId, 'assistant', streamId || undefined);
    if (turnId) {
        onTurnStart(newId, turnId, startedAt ? Number(startedAt) : null);
    }
}

/**
 * 인터리브 스트림(외부 lane)의 버블 생성 — current 턴의 재사용 매핑을 보존한 채
 * 별도 버블을 만든다. appendMessage 를 그대로 쓰면 DC-1112 재사용이 current 버블에
 * 병합하거나, 매핑이 외부 lane 버블로 넘어가 current 턴의 후속 라운드가 흩어진다.
 */
function davisAppendForeignTurnBubble(messageId, streamId) {
    var savedTurnBubble = _activeTurnAssistantBubbleId;
    var savedStreaming = _currentStreamingMessageId;
    _activeTurnAssistantBubbleId = null;
    appendMessage(messageId, 'assistant', streamId);
    // current 턴의 재사용 매핑·자동 스크롤 타깃을 복원 — 외부 lane 은 current 의
    // 스트리밍 추적을 가로채지 않는다.
    _activeTurnAssistantBubbleId = savedTurnBubble;
    if (savedStreaming) {
        _currentStreamingMessageId = savedStreaming;
    }
}

function appendMessage(messageId, role, streamId) {
    var content = document.getElementById('content');
    if (!content) return;

    if (role === 'user') {
        // 새 user 메시지 = 새 턴 시작. 이전 턴의 버블 재사용 매핑을 리셋.
        _activeTurnAssistantBubbleId = null;
        // 내보낼 대화가 생겼으므로 내보내기 버튼 활성화 (라이브 전송·히스토리 재생 공통)
        setExportButtonEnabled(true);
    }

    // HIL resume: 동일 턴 reqId로 STREAM_START가 다시 오면 기존 AI 버블 재사용 (빈 블록 방지)
    if (role === 'assistant') {
        var existing = document.getElementById('message-' + resolveBubbleMessageId(messageId));
        if (existing) {
            resumeAssistantMessage(existing, messageId, streamId);
            _activeTurnAssistantBubbleId = messageId;
            return;
        }

        // DC-1112: 새 messageId 지만, 그 사이 새 user 메시지가 없었다면(=같은 턴 진행 중)
        // 기존 턴의 버블을 재사용한다. 재사용하지 않으면 서브에이전트/run_command 라운드마다
        // 새 버블이 생겨 변경사항 박스·서브에이전트·토큰 사용량이 서로 다른 버블에 흩어지고
        // 순서가 꼬인다(버블 내부 순서 보장 로직은 버블 경계를 넘지 못함).
        if (_activeTurnAssistantBubbleId && _activeTurnAssistantBubbleId !== messageId) {
            var primary = document.getElementById('message-' + _activeTurnAssistantBubbleId);
            if (primary) {
                _turnBubbleAlias[messageId] = _activeTurnAssistantBubbleId;
                resumeAssistantMessage(primary, messageId, streamId);
                return;
            }
        }
    }

    var cssClass = role === 'user' ? 'chat-bubble me' : 'chat-bubble you';

    var messageDiv = document.createElement('div');
    messageDiv.id = 'message-' + messageId;
    messageDiv.className = cssClass;
    messageDiv.setAttribute('data-role', role);
    messageDiv.setAttribute('data-message-id', messageId);
    if (streamId) {
        messageDiv.setAttribute('data-stream-id', streamId);
    } else if (role === 'assistant' && /_ai$/.test(messageId || '')) {
        // Fallback for restored/legacy messages where Java did not pass streamId.
        messageDiv.setAttribute('data-stream-id', messageId.replace(/_ai$/, ''));
    }
    if (role === 'assistant') {
        messageDiv.classList.add('ai-message-empty');
        showDavisingIndicator(messageDiv);
        _currentStreamingMessageId = messageId;
        _activeTurnAssistantBubbleId = messageId;
    }

    // Add action buttons for user messages (edit + regenerate)
    if (role === 'user') {
        var actions = document.createElement('div');
        actions.className = 'message-actions';
        actions.innerHTML = '<button class="msg-action-btn edit-btn" onclick="editMessage(\'' + messageId + '\')" title="편집">&#9998; 편집</button>'
            + '<button class="msg-action-btn regenerate-btn" onclick="regenerateMessage(\'' + messageId + '\')" title="재전송">&#8635; 재전송</button>';
        messageDiv.appendChild(actions);
    }

    content.appendChild(messageDiv);
    smoothScrollToBottom();
}

// DC-1322: 직전 사용자 턴과 실제 적용 모델이 달라졌을 때, 새 user 버블 앞에 삽입하는 구분선.
// Java(ChatContentView) 가 매 사용자 메시지 전송/히스토리 복원 시 이전 모델과 비교해 호출한다.
function appendModelChangeDivider(fromModel, toModel) {
    var content = document.getElementById('content');
    if (!content) return;
    var div = document.createElement('div');
    div.className = 'cc-model-change-divider';
    div.setAttribute('role', 'status');
    div.title = 'Model changed from ' + fromModel + ' to ' + toModel;
    var label = document.createElement('span');
    label.className = 'cc-model-change-label';
    label.textContent = 'Model changed from ' + fromModel + ' to ' + toModel;
    div.appendChild(label);
    content.appendChild(div);
}

/**
 * HIL interrupt 후 동일 턴 STREAM_START(resume) 시 기존 AI 메시지 버블에 스트리밍 재개.
 */
function resumeAssistantMessage(messageDiv, messageId, streamId) {
    if (streamId) {
        messageDiv.setAttribute('data-stream-id', streamId);
    }
    var hasBody = messageDiv.querySelector(
        '.text-block, .diff-engine-panel, .tool-container, .agent-task-container, .message-content, .taz-area'
    ) || findTazAreaForMessage(messageDiv);
    if (hasBody) {
        messageDiv.classList.remove('ai-message-empty');
    } else {
        messageDiv.classList.add('ai-message-empty');
    }
    showDavisingIndicator(messageDiv);
    // 인터럽트 마킹으로 자동 접힘된 턴이 재개되면 다시 펼쳐 진행을 노출한다.
    messageDiv.classList.remove('cc-turn-collapsed');
    // DC-1112: 재사용된(별칭) messageId 여도 스트리밍 대상은 항상 원본(=최초) 버블의 id로 고정.
    _currentStreamingMessageId = resolveBubbleMessageId(messageId);
    if (typeof window.davisOnStreamStart === 'function') {
        window.davisOnStreamStart(_currentStreamingMessageId);
    }
    smoothScrollToBottom();
}

/**
 * Extract pure user text from a message element (strips action button text)
 */
function getMessageText(msgEl) {
    // Clone element to avoid modifying the original
    var clone = msgEl.cloneNode(true);
    // Remove action buttons container before extracting text
    var actionsEl = clone.querySelector('.message-actions');
    if (actionsEl) {
        actionsEl.parentNode.removeChild(actionsEl);
    }
    var text = clone.textContent || clone.innerText || '';
    return text.trim();
}

/**
 * Remove a message and all subsequent messages from the chat
 */
function removeMessageAndSubsequent(messageId) {
    var content = document.getElementById('content');
    var messages = content.querySelectorAll('.chat-bubble');
    var found = false;
    var toRemove = [];
    for (var i = 0; i < messages.length; i++) {
        if (messages[i].id === 'message-' + messageId) {
            found = true;
        }
        if (found) {
            toRemove.push(messages[i]);
        }
    }
    for (var j = 0; j < toRemove.length; j++) {
        removeTazAreaForMessage(toRemove[j]);
        toRemove[j].remove();
    }

    // Show welcome if no messages left
    var remaining = content.querySelectorAll('.chat-bubble');
    if (remaining.length === 0) {
        showWelcomeMessage();
    }
}

function editMessage(messageId) {
    var msgEl = document.getElementById('message-' + resolveBubbleMessageId(messageId));
    if (!msgEl) return;

    var textContent = getMessageText(msgEl);

    // Remove this message and all subsequent messages
    removeMessageAndSubsequent(messageId);

    // Insert text into input area
    if (typeof davisInsertPrompt === 'function') {
        try {
            davisInsertPrompt(textContent);
        } catch (e) {
            console.warn('davisInsertPrompt not available:', e);
        }
    }
}

/**
 * Regenerate: re-send the same user message (removes it + subsequent, then sends)
 */
function regenerateMessage(messageId) {
    var msgEl = document.getElementById('message-' + resolveBubbleMessageId(messageId));
    if (!msgEl) return;

    var textContent = getMessageText(msgEl);
    if (!textContent) return;

    // Remove this message and all subsequent messages
    removeMessageAndSubsequent(messageId);

    // Re-send the message
    if (typeof davisHtmlSendMessage === 'function') {
        var mode = (typeof getCurrentMode === 'function') ? getCurrentMode() : { id: 'chat' };
        // DC-1322: 재생성도 현재 선택된 모델 오버라이드를 그대로 유지해 재전송한다.
        davisHtmlSendMessage(textContent, mode.id, currentSelectedModel);
    } else {
        // Fallback: populate input so user can send manually
        if (typeof davisInsertPrompt === 'function') {
            try {
                davisInsertPrompt(textContent);
            } catch (e) {
                console.warn('davisInsertPrompt not available:', e);
            }
        }
    }
}



/**
 * Set feature flag (called from Java side)
 */
function setFeatureFlag(flagName, enabled) {
    if (FEATURE_FLAGS.hasOwnProperty(flagName)) {
        FEATURE_FLAGS[flagName] = enabled;
        console.debug('Feature flag set: ' + flagName + ' = ' + enabled);
    }
}

/**
 * Update message content - legacy entry point (for backward compatibility)
 * In incremental mode, Java will call completeParagraph/updateLastParagraph directly
 */
function updateMessageContent(messageId, htmlContent) {
    updateMessageContentLegacy(messageId, htmlContent);
}

/**
 * Legacy full update implementation (original behavior)
 * Updates entire message innerHTML - causes full DOM redraw
 */
function updateMessageContentLegacy(messageId, htmlContent) {
    var messageElement = document.getElementById('message-' + resolveBubbleMessageId(messageId));
    if (messageElement) {
        // HIL resume: STREAM_START 직후 빈 htmlContent로 기존 턴 본문을 지우지 않음
        var isEmptyHtml = !htmlContent || htmlContent.replace(/<[^>]+>/g, '').trim().length === 0;
        if (isEmptyHtml && (messageElement.querySelector(
            '.text-block, .diff-engine-panel, .tool-container, .agent-task-container, .taz-area'
        ) || findTazAreaForMessage(messageElement))) {
            return;
        }

        // Extract activity zone (new style) if present
        var activityZone = messageElement.querySelector('.tool-activity-zone');
        if (activityZone) {
            activityZone.parentNode.removeChild(activityZone);
        }

        // Extract turn footer (VS Code: token·taz는 버블 밖 형제)
        var tokenRow = findTokenUsageForMessage(messageElement);
        if (tokenRow && tokenRow.parentNode) {
            tokenRow.parentNode.removeChild(tokenRow);
        }
        var tazArea = findTazAreaForMessage(messageElement);
        if (tazArea && tazArea.parentNode) {
            tazArea.parentNode.removeChild(tazArea);
        }

        // Extract Davising indicator to re-attach at very bottom
        var davisingEl = messageElement.querySelector('.taz-thinking');
        if (davisingEl) {
            davisingEl.parentNode.removeChild(davisingEl);
        }

        // Extract diff engine panel to re-attach at bottom
        var diffPanel = messageElement.querySelector('.diff-engine-panel');
        if (diffPanel) {
            diffPanel.parentNode.removeChild(diffPanel);
        }

        // Extract tool containers with their marker positions (legacy)
        var toolContainers = {};
        var existingToolContainers = Array.prototype.slice.call(messageElement.querySelectorAll('.tool-container'));

        existingToolContainers.forEach(function(container) {
            var toolCallId = container.getAttribute('data-tool-call-id');
            if (toolCallId) {
                mapSet(toolContainers, toolCallId, container);
                container.parentNode.removeChild(container);
            }
        });

        // Extract agent task containers with their marker positions
        var agentTaskContainers = {};
        var existingAgentTasks = Array.prototype.slice.call(messageElement.querySelectorAll('.agent-task-container'));

        existingAgentTasks.forEach(function(container) {
            var taskId = container.getAttribute('data-task-id');
            if (taskId) {
                mapSet(agentTaskContainers, taskId, container);
                container.parentNode.removeChild(container);
            }
        });

        // Update the message content
        messageElement.innerHTML = htmlContent;

        if (htmlContent && htmlContent.replace(/<[^>]+>/g, '').trim().length > 0) {
            messageElement.classList.remove('ai-message-empty');
        }

        // Replace tool markers with actual tool containers
        replaceToolMarkers(messageElement, toolContainers);

        // Replace agent task markers with actual agent task containers
        replaceAgentTaskMarkers(messageElement, agentTaskContainers);

        // Re-attach activity zone if it existed
        if (activityZone) {
            messageElement.appendChild(activityZone);
        }

        // Re-attach: diff/Davising는 버블 안, token → taz 순서로 버블 밖(VS Code parity)
        if (tokenRow) {
            placeTokenUsageAfterBubble(messageElement, tokenRow);
        }
        if (tazArea) {
            placeTazAreaAfterBubble(messageElement, tazArea);
        }
        if (diffPanel) {
            messageElement.appendChild(diffPanel);
        }
        if (davisingEl) {
            messageElement.appendChild(davisingEl);
        }

        console.debug('✅ [Legacy] Message content updated with', mapSize(toolContainers), 'tool containers and', mapSize(agentTaskContainers), 'agent task containers positioned by markers');

        // Process code blocks immediately (no debounce)
        renderCodeForElement(messageElement);
        scheduleAssistantRailRefresh(messageElement);
        debouncedScroll();
    }
}

// DC-822 semantic segment 렌더링 함수들은 web/js/chatview.render.js 로 분리됨
// (getTurnContainer, appendTurnNode, setSegmentSemanticType, getOrCreateSegmentWrapper,
//  reviseSegmentType, finalizeLastSegment, completeParagraph, updateLastParagraph)

// ===================================================================
// Incremental Mode: Direct Container Append (No Markers)
// ===================================================================

/**
 * Append Agent Task container directly (Incremental mode)
 */
function appendAgentTaskIncremental(messageId, taskId, agentName, message, taskDescription, taskParamsJson) {
    console.debug('🔧 [Incremental] Append AgentTask:', taskId);

    // Complete current paragraph before adding container
    completeParagraphSilent(messageId);

    // Use existing addInlineAgentTask logic
    addInlineAgentTask(messageId, taskId, agentName, message, taskDescription, taskParamsJson);
}

/**
 * Update Agent Task result (Incremental mode)
 */
function updateAgentTaskIncremental(messageId, taskId, agentName, message, resultJson, success, error, duration) {
    console.debug('🔧 [Incremental] Update AgentTask:', taskId);

    // Use existing updateInlineAgentTask logic
    updateInlineAgentTask(messageId, taskId, agentName, message, resultJson, success, error, duration);
}

/**
 * Append Tool Start container directly (Incremental mode)
 */
function appendToolStartIncremental(messageId, toolCallId, toolName, query, skipParagraphBreak) {
    console.debug('🔧 [Incremental] Append Tool Start:', toolCallId);

    // 서브 lane tool은 메인 본문 스트림 중간에 끼어들 수 있음 — 단락 분리 금지
    if (!skipParagraphBreak) {
        completeParagraphSilent(messageId);
    }

    addInlineToolStart(messageId, toolCallId, toolName, query);
}

/**
 * Update Tool Result (Incremental mode)
 */
function updateToolResultIncremental(messageId, toolCallId, result, success) {
    console.debug('🔧 [Incremental] Update Tool Result:', toolCallId);

    // Use existing updateInlineToolResult logic
    updateInlineToolResult(messageId, toolCallId, result, success);
}


/**
 * Complete current paragraph silently (without logging, for internal use)
 */
function completeParagraphSilent(messageId) {
    var messageElement = document.getElementById('message-' + resolveBubbleMessageId(messageId));
    if (!messageElement) return;

    var incompleteBlock = messageElement.querySelector('.text-block.incomplete');
    if (incompleteBlock) {
        incompleteBlock.classList.remove('incomplete');
        incompleteBlock.classList.add('complete');
        renderCodeForElement(incompleteBlock);
    }
}


// Replace tool markers (<!--TOOL:toolCallId-->) with actual tool containers
function replaceToolMarkers(messageElement, toolContainers) {
    var walker = document.createTreeWalker(
        messageElement,
        NodeFilter.SHOW_COMMENT,
        null,
        false
    );

    var markersToReplace = [];
    var node;

    while (node = walker.nextNode()) {
        var content = node.textContent.trim();
        // IE11 compatible: use indexOf instead of startsWith
        if (content.indexOf('TOOL:') === 0) {
            var toolCallId = content.substring(5); // Remove 'TOOL:' prefix
            var toolContainer = mapGet(toolContainers, toolCallId);

            if (toolContainer) {
                markersToReplace.push({ marker: node, container: toolContainer });
            }
        }
    }

    // Replace markers with containers
    markersToReplace.forEach(function(item) {
        item.marker.parentNode.replaceChild(item.container, item.marker);
    });
	
	debouncedScroll();
}


/**
 * Render code blocks for a specific element (incremental, immediate processing)
 * @param {HTMLElement} element - The element to process (message or block)
 */
function renderCodeForElement(element) {
    if (!element) return;

    // 스트리밍 중 대상 버블 내부면 구문강조 skip — chunk마다 토큰 트리 재생성이 jitter 지배적 원인
    var skipHighlight = false;
    if (window.__davisStreamActive && _currentStreamingMessageId) {
        var streamingMsg = document.getElementById('message-' + _currentStreamingMessageId) ||
                           document.getElementById(_currentStreamingMessageId);
        if (streamingMsg && streamingMsg.contains(element)) {
            skipHighlight = true;
        }
    }

    // 1. Apply syntax highlighting to code elements (스트리밍 중이 아닐 때만)
    if (!skipHighlight) {
        var codeElements = element.querySelectorAll('pre code');
        if (codeElements.length > 0 && typeof hljs !== 'undefined') {
            Array.prototype.forEach.call(codeElements, function(codeEl) {
                if (!codeEl.classList.contains('highlighted')) {
                    try {
                        hljs.highlightBlock(codeEl);
                        codeEl.classList.add('highlighted');
                    } catch (e) {
                        console.warn('Highlight.js highlighting failed:', e.message);
                        codeEl.classList.add('highlighted');
                    }
                }
            });
        }
    }

    // 2. Add action buttons to pre elements
    var preElements = element.querySelectorAll('pre');
    Array.prototype.forEach.call(preElements, function(pre) {
        // Skip if pre already has buttons
        if (pre.querySelector('.codeBlockButtons')) {
            return;
        }
        addCodeActionButtons(pre);
    });
}


// 스트리밍 content 변경 시 즉시 스크롤 — RAF 추종 루프가 실제 scrollTop 반영을 담당하므로 디바운스 불필요
function debouncedScroll() {
    smoothScrollToBottom();
}

// [DEPRECATED] Incremental code rendering - use renderCodeForElement() instead
// Kept for backward compatibility only
function renderCodeIncremental() {
    if (lastProcessedMessageElement) {
        // Only highlight code within the last processed message
        var codeElements = lastProcessedMessageElement.querySelectorAll('pre code');
        if (codeElements.length > 0) {
            // Highlight.js v9.18.5 (IE11 compatible - ES5 only)
            if (typeof hljs !== 'undefined') {
                Array.prototype.forEach.call(codeElements, function(element) {
                    if (!element.classList.contains('highlighted')) {
                        try {
                            hljs.highlightBlock(element);
                            element.classList.add('highlighted');
                        } catch (e) {
                            console.warn('Highlight.js highlighting failed:', e.message);
                            element.classList.add('highlighted');
                        }
                    }
                });
            }

            /* [DEPRECATED - IE11 비호환으로 Highlight.js v9.18.5로 교체]
             * Prism.js: IE11 비호환 (최신 정규식 문법 사용)
             * Highlight.js v10+: IE11 비호환 (ES6 문법: const, let, =>, class)
             *
            if (typeof Prism !== 'undefined') {
                Array.prototype.forEach.call(codeElements, function(element) {
                    if (!element.classList.contains('highlighted')) {
                        try {
                            Prism.highlightElement(element);
                            element.classList.add('highlighted');
                        } catch (e) {
                            console.warn('Prism highlighting failed (possibly IE11 regex issue):', e.message);
                            element.classList.add('highlighted');
                        }
                    }
                });
            }
            */
        }

        // Add code action buttons only to new pre elements in this message
        var preElements = lastProcessedMessageElement.querySelectorAll('pre');
        Array.prototype.forEach.call(preElements, function(pre) {
            // Skip if pre already has buttons
            if (pre.querySelector('.codeBlockButtons')) {
                return;
            }
            addCodeActionButtons(pre);
        });

        lastProcessedMessageElement = null;

        // Scroll after rendering is complete (Double RAF for guarantee)
        smoothScrollAfterRender();
    }
}

// Full code rendering for initial page load or full refresh (history replay)
function renderCode() {
    console.debug('🔄 Full code rendering started');

    // 1. Apply syntax highlighting to all code elements
    var allCodeElements = document.querySelectorAll('pre code');
    if (typeof hljs !== 'undefined' && allCodeElements.length > 0) {
        Array.prototype.forEach.call(allCodeElements, function(codeEl) {
            // Force re-highlight by removing highlighted class
            codeEl.classList.remove('highlighted');
            try {
                hljs.highlightBlock(codeEl);
                codeEl.classList.add('highlighted');
            } catch (e) {
                console.warn('Highlight.js highlighting failed:', e.message);
                codeEl.classList.add('highlighted');
            }
        });
    }

    // 2. Add code action buttons to all code blocks (force recreation)
    var allPres = document.querySelectorAll('pre');
    Array.prototype.forEach.call(allPres, function(pre) {
        // Skip code-diff internal pre
        if (pre.classList.contains('code-diff-code')) {
            return;
        }

        // Remove existing buttons if any
        var existingButtons = pre.querySelector('.codeBlockButtons');
        if (existingButtons) {
            var codeBlock = pre.closest('.codeBlock');
            if (codeBlock && codeBlock.parentNode) {
                // Extract pre from codeBlock wrapper
                codeBlock.parentNode.insertBefore(pre, codeBlock);
                codeBlock.parentNode.removeChild(codeBlock);
            }
        }

        // Add buttons
        addCodeActionButtons(pre);
    });

    syncHasTazAreaClasses();

    console.debug('✅ Full code rendering completed:', allPres.length, 'code blocks processed');
}

/** 턴 푸터 DOM(VS Code: bubble → token → taz) — 기존·히스토리 마이그레이션 */
function syncHasTazAreaClasses() {
    var bubbles = document.querySelectorAll('.chat-bubble.you');
    Array.prototype.forEach.call(bubbles, function(bubble) {
        var token = bubble.querySelector(':scope > .msg-token-usage');
        if (token) {
            placeTokenUsageAfterBubble(bubble, token);
        }
        // DC-822: taz는 컨테이너 안 인터리빙 — 밖으로 옮기지 않는다(완료 시 맨 아래로 빠지던 버그).
        // 클래스만 토글.
        if (getAllTazGroups(bubble).length > 0) {
            bubble.classList.add('has-taz-area');
        } else {
            bubble.classList.remove('has-taz-area');
        }
    });
}

// DC-1069: VSCode/IntelliJ parity override for shell code block actions.
function extractLanguageFromCodeBlockForActions(pre) {
    var code = pre ? pre.querySelector('code') : null;
    if (!code) return '';
    var classes = code.className ? code.className.split(/\s+/) : [];
    for (var i = 0; i < classes.length; i++) {
        var cls = classes[i];
        if (cls.indexOf('language-') === 0) return cls.substring('language-'.length).toLowerCase();
        if (cls.indexOf('lang-') === 0) return cls.substring('lang-'.length).toLowerCase();
    }
    return '';
}

function isShellCodeBlockLanguage(language) {
    if (!language) return false;
    return ['bash', 'sh', 'shell', 'zsh', 'fish', 'powershell', 'ps1', 'cmd', 'bat'].indexOf(language.toLowerCase()) !== -1;
}

function getCodeBlockCommand(pre) {
    var code = pre ? pre.querySelector('code') : null;
    return code ? code.textContent : (pre ? pre.innerText : '');
}

var CODE_ACTION_ICONS = {
    copy: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="9" y="9" width="13" height="13" rx="2" ry="2"></rect><path d="M5 15H4a2 2 0 01-2-2V4a2 2 0 012-2h9a2 2 0 012 2v1"></path></svg>',
    check: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polyline points="20 6 9 17 4 12"></polyline></svg>',
    terminal: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polyline points="4 17 10 11 4 5"></polyline><line x1="12" y1="19" x2="20" y2="19"></line></svg>',
    ai: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3l1.6 4.4L18 9l-4.4 1.6L12 15l-1.6-4.4L6 9l4.4-1.6L12 3z"></path><path d="M19 14l.9 2.1L22 17l-2.1.9L19 20l-.9-2.1L16 17l2.1-.9L19 14z"></path></svg>'
};

function createCodeActionButton(label, tooltip, disabled, onclick, action, iconHtml, text) {
    var wrapper = document.createElement('span');
    wrapper.className = 'code-block-action-tooltip' + (disabled ? ' is-disabled' : '');
    wrapper.setAttribute('data-tooltip', tooltip || label);

    var button = document.createElement('button');
    button.type = 'button';
    button.className = 'code-block-action-btn';
    if (iconHtml) {
        button.innerHTML = iconHtml + (text ? ' ' + text : '');
    } else {
        button.textContent = text || label;
    }
    button.setAttribute('aria-label', label);
    button.title = tooltip || label;
    if (action) {
        button.setAttribute('data-action', action);
    }
    button.disabled = !!disabled;
    if (!disabled) {
        button.onclick = onclick;
    }
    wrapper.appendChild(button);
    return wrapper;
}

function runCodeBlockCommand(pre, mode) {
    if (window.__davisStreamActive) {
        showToast('스트리밍 중에는 실행할 수 없습니다.');
        return;
    }
    if (currentPermissionMode === 'plan') {
        showToast('Plan mode에서는 코드 실행을 사용할 수 없습니다.');
        return;
    }
    if (typeof davisRunCodeCommand !== 'function') {
        showToast('코드 실행 기능을 사용할 수 없습니다.');
        return;
    }
    davisRunCodeCommand(JSON.stringify({
        command: getCodeBlockCommand(pre),
        mode: mode,
        messageId: getMessageTurnId(pre)
    }));
}

// Walk up from a code block to the enclosing chat bubble and return its turn id
// (e.g. "message-42_ai" -> "42"). There is no ".message" CSS class on bubbles —
// only the "message-" id prefix — so this cannot use closest('.message').
function getMessageTurnId(node) {
    while (node && node !== document) {
        if (node.id && node.id.indexOf('message-') === 0) {
            var messageId = node.id.substring('message-'.length);
            return messageId.endsWith('_ai') ? messageId.substring(0, messageId.length - 3) : messageId;
        }
        node = node.parentElement;
    }
    return '';
}

// Update disabled state of existing run buttons without rebuilding DOM.
function updateCodeActionButtonState() {
    var runDisabled = currentPermissionMode === 'plan';
    var disabledTooltip = 'Plan 모드에서는 명령 실행을 사용할 수 없습니다.';
    var runTerminalTooltip = '터미널에 명령을 입력합니다. 실행은 Enter로 직접 합니다.';
    var runSendTooltip = 'Runtime run_command로 실행하고 결과를 AI에 전달합니다.';
    var wrappers = document.querySelectorAll('.code-block-action-tooltip');
    Array.prototype.slice.call(wrappers).forEach(function(wrapper) {
        var button = wrapper.querySelector('.code-block-action-btn');
        if (!button) return;
        var action = button.getAttribute('data-action') || '';
        if (action !== 'run-terminal' && action !== 'run-send') return;
        var enabledTooltip = action === 'run-send' ? runSendTooltip : runTerminalTooltip;
        button.disabled = runDisabled;
        wrapper.classList.toggle('is-disabled', runDisabled);
        wrapper.setAttribute('data-tooltip', runDisabled ? disabledTooltip : enabledTooltip);
    });
}

function addCodeActionButtons(pre) {
    var language = extractLanguageFromCodeBlockForActions(pre);
    var showRunActions = isShellCodeBlockLanguage(language) && !window.__davisStreamActive;
    var runDisabled = currentPermissionMode === 'plan';

    var headerDiv = document.createElement('div');
    headerDiv.className = 'code-block-header';
    var langSpan = document.createElement('span');
    langSpan.className = 'code-block-lang';
    langSpan.textContent = language || '';
    headerDiv.appendChild(langSpan);

    var buttonsDiv = document.createElement('div');
    buttonsDiv.className = 'codeBlockButtons code-block-actions';

    if (showRunActions) {
        var disabledTooltip = 'Plan 모드에서는 명령 실행을 사용할 수 없습니다.';
        buttonsDiv.appendChild(createCodeActionButton(
            'Run in Terminal',
            runDisabled ? disabledTooltip : '터미널에 명령을 입력합니다. 실행은 Enter로 직접 합니다.',
            runDisabled,
            function() { runCodeBlockCommand(pre, 'terminal'); },
            'run-terminal',
            CODE_ACTION_ICONS.terminal,
            'Run'
        ));
        buttonsDiv.appendChild(createCodeActionButton(
            'Run & Send to AI',
            runDisabled ? disabledTooltip : 'Runtime run_command로 실행하고 결과를 AI에 전달합니다.',
            runDisabled,
            function() { runCodeBlockCommand(pre, 'tool'); },
            'run-send',
            CODE_ACTION_ICONS.ai,
            // text 는 innerHTML 로 들어가므로 & 를 이스케이프한다 (label 은 setAttribute 라 원문 그대로).
            'Run &amp; Send to AI'
        ));
    }

    buttonsDiv.appendChild(createCodeActionButton('Copy', '코드 복사', false, function(event) {
        davisCopyCode(getCodeBlockCommand(pre));
        var button = event && event.currentTarget ? event.currentTarget : null;
        if (button) {
            button.classList.add('copied');
            button.innerHTML = CODE_ACTION_ICONS.check + ' Copied';
            button.title = 'Copied!';
            setTimeout(function() {
                button.classList.remove('copied');
                button.innerHTML = CODE_ACTION_ICONS.copy + ' Copy';
                button.title = 'Copy code';
            }, 2000);
        }
        showToast('복사됨');
    }, 'copy', CODE_ACTION_ICONS.copy, 'Copy'));

    var codeBlock = document.createElement('div');
    codeBlock.className = 'codeBlock';
    pre.parentNode.insertBefore(codeBlock, pre);
    headerDiv.appendChild(buttonsDiv);
    codeBlock.appendChild(headerDiv);
    codeBlock.appendChild(pre);
}
// Check if user is at the bottom of scroll
function isScrolledToBottom() {
    var content = document.getElementById('content');
    if (!content) return true;

    // 여유 범위: 하단에서 50px 이내면 "하단에 있다"고 판단
    var threshold = 50;
    var scrollPosition = content.scrollTop + content.clientHeight;
    var scrollHeight = content.scrollHeight;

    return scrollHeight - scrollPosition <= threshold;
}

// RAF 추종 스크롤 루프 — 목표(_smoothScrollTarget)로 프레임마다 34% 접근.
// 이미 루프가 돌고 있으면 목표 갱신만 하고 새 루프를 띄우지 않는다.
function _startSmoothScrollLoop(content) {
    if (_smoothScrollRaf) return;
    programmaticScroll = true;
    function animate() {
        if (!autoScrollEnabled) {
            // 사용자가 위로 올린 경우 루프 중단
            _smoothScrollRaf = null;
            programmaticScroll = false;
            return;
        }
        var target = _smoothScrollTarget;
        var current = content.scrollTop;
        var delta = target - current;
        if (Math.abs(delta) < 1) {
            content.scrollTop = target;
            _smoothScrollRaf = null;
            setTimeout(function() { programmaticScroll = false; }, 50);
            return;
        }
        content.scrollTop = current + delta * 0.34;
        _smoothScrollRaf = requestAnimationFrame(animate);
    }
    _smoothScrollRaf = requestAnimationFrame(animate);
}

// 콘텐츠 변경 시 호출 — 목표만 갱신하고 루프가 따라감 (즉시 점프 없음)
function smoothScrollToBottom() {
    if (!autoScrollEnabled) return;
    var content = document.getElementById('content');
    if (!content) return;
    _smoothScrollTarget = content.scrollHeight;
    _startSmoothScrollLoop(content);
}

// 종료·렌더 완료 후 호출 — 2 RAF 뒤 DOM 레이아웃 확정 후 목표 갱신
function smoothScrollAfterRender() {
    if (!autoScrollEnabled) return;
    var content = document.getElementById('content');
    if (!content) return;
    requestAnimationFrame(function() {
        requestAnimationFrame(function() {
            _smoothScrollTarget = content.scrollHeight;
            _startSmoothScrollLoop(content);
        });
    });
}

function clearChat() {
    var content = document.getElementById('content');
    content.innerHTML = '';
    // 대화가 비었으므로 내보내기 버튼 비활성화
    setExportButtonEnabled(false);

    // Reset all message-related global state. Prior versions only cleared
    // the DOM, so every history switch left stale entries in messageStore /
    // messageUpdateTimers / pendingMessageUpdates / _toolRegistry. Over
    // repeated switches these grew without bound, loaded down WebKit, and
    // eventually provoked SWT's windowSendEvent busy loop — surfacing as a
    // progressive-slowdown-then-hang.
    if (typeof messageStore !== 'undefined') {
        messageStore = { notify: {}, tool: {} };
    }
    if (typeof pendingMessageUpdates !== 'undefined') {
        pendingMessageUpdates = {};
    }
    if (typeof _toolRegistry !== 'undefined') {
        _toolRegistry = {};
    }
    if (typeof _currentStreamingMessageId !== 'undefined') {
        _currentStreamingMessageId = null;
    }
    // DC-1112: 히스토리 전환 시 이전 대화의 버블 재사용 매핑이 새 대화로 새어 들어가지 않도록 리셋.
    if (typeof _turnBubbleAlias !== 'undefined') {
        _turnBubbleAlias = {};
    }
    if (typeof _activeTurnAssistantBubbleId !== 'undefined') {
        _activeTurnAssistantBubbleId = null;
    }

    // Cancel any pending per-message update timers, then drop the map.
    if (typeof messageUpdateTimers !== 'undefined' && messageUpdateTimers) {
        for (var k in messageUpdateTimers) {
            if (Object.prototype.hasOwnProperty.call(messageUpdateTimers, k) && messageUpdateTimers[k]) {
                try { clearTimeout(messageUpdateTimers[k]); } catch (e) {}
            }
        }
        messageUpdateTimers = {};
    }

    // Cancel singleton debounce timers so they don't fire against the
    // now-empty DOM.
    if (typeof renderCodeTimeout !== 'undefined' && renderCodeTimeout) {
        try { clearTimeout(renderCodeTimeout); } catch (e) {}
        renderCodeTimeout = null;
    }
    if (typeof scrollTimeout !== 'undefined' && scrollTimeout) {
        try { clearTimeout(scrollTimeout); } catch (e) {}
        scrollTimeout = null;
    }
    if (typeof updateParagraphCodeTimeout !== 'undefined' && updateParagraphCodeTimeout) {
        try { clearTimeout(updateParagraphCodeTimeout); } catch (e) {}
        updateParagraphCodeTimeout = null;
    }
    // RAF 추종 스크롤 루프 정리
    if (_smoothScrollRaf) {
        try { cancelAnimationFrame(_smoothScrollRaf); } catch (e) {}
        _smoothScrollRaf = null;
    }
    _smoothScrollTarget = 0;
    programmaticScroll = false;

    // HIL interrupt 큐·세션 자동 승인 상태 초기화 (clearChatAndReconnect와 동기)
    if (typeof _toolApprovalQueue !== 'undefined') {
        _toolApprovalQueue = [];
    }
    if (typeof _userQuestionQueue !== 'undefined') {
        _userQuestionQueue = [];
    }
    if (typeof _planApprovalQueue !== 'undefined') {
        _planApprovalQueue = [];
    }
    if (typeof dismissToolApproval === 'function') {
        dismissToolApproval();
    }
    if (typeof dismissUserQuestion === 'function') {
        dismissUserQuestion();
    }
    if (typeof dismissPlanApproval === 'function') {
        dismissPlanApproval();
    }

    // DC-987: 새 채팅 시작 시 이전 세션의 컨텍스트 사용량 게이지를 초기화 (stale 값 방지)
    if (typeof resetContextUsageGauge === 'function') {
        resetContextUsageGauge();
    }
    // 컨텍스트 위험 경고도 채팅 단위 — 떠 있던 배너를 내리고 1회 표시 플래그를 되돌린다
    if (typeof resetContextDangerBanner === 'function') {
        resetContextDangerBanner();
    }
    // 턴 한도 안내는 채팅 단위 — 새 채팅·이력 전환에서 내린다 (판정 플래그는 Java 쪽이 되돌린다)
    if (typeof clearTurnLimitNotice === 'function') {
        clearTurnLimitNotice();
    }
    // 서브에이전트 카드가 화면에서 사라졌으므로 잡 패널의 실행 중 개수를 다시 센다
    renderLoopPanel();

    // New chat (or license reset) ends the resumed state -> restore default
    // placeholder + rotation. Guarded: setResumedSession may run before the
    // rotation block defines its helpers during early load, so check existence.
    if (typeof setResumedSession === 'function') {
        // Keep-session(resume) load also routes through clearChat() (via
        // davisClearChatKeepSession -> Java -> clearChat). In that case the resume
        // placeholder must survive; handleSessionClick sets the flag below so this
        // one clear skips the reset. New chat / license reset leave the flag false.
        if (isResumeLoadInProgress) {
            isResumeLoadInProgress = false;
        } else {
            setResumedSession(false);
        }
    }
}

/** Clear transcript, message stores, subtitle; show welcome — used when license key changes (VS Code parity). */
function resetChatForLicenseChange() {
    clearChat();
    messageStore = { notify: {}, tool: {} };
    var subtitleElement = document.getElementById('subtitle');
    if (subtitleElement) {
        subtitleElement.textContent = '새 채팅';
    }
    if (typeof showWelcomeMessage === 'function') {
        showWelcomeMessage();
    }
}

// Message storage for notify and tool messages
// ES5 compatible Map replacement using plain objects
var messageStore = {
    notify: {},
    tool: {}
};

// Helper functions for Map-like operations
function mapSet(obj, key, value) {
    obj[key] = value;
}

function mapGet(obj, key) {
    return obj[key];
}

function mapSize(obj) {
    return Object.keys(obj).length;
}

// Generate unique ID
function generateMessageId(prefix) {
    return prefix + '-' + Date.now() + '-' + Math.random().toString(36).substr(2, 9);
}

// Get icon for notify type
function getNotifyIcon(type) {
    var icons = {
        info: SVG.info,
        warning: SVG.warn,
        error: SVG.alert,
        success: '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><circle cx="8" cy="8" r="6.5"/><path d="M5.5 8l2 2 3.5-3.5"/></svg>'
    };
    return icons[type] || icons.info;
}

// Append notify message
function appendNotifyMessage(notifyData) {
    console.debug('DEBUG: appendNotifyMessage called with:', notifyData);
    console.debug('DEBUG: typeof notifyData:', typeof notifyData);

    // Handle both simple string and complex object
    var data;
    if (typeof notifyData === 'string') {
        // Try to parse as JSON first, fallback to simple string
        try {
            data = JSON.parse(notifyData);

            if (!data.id) {
                data.id = generateMessageId('notify');
            }
        } catch (e) {

            // Not JSON, treat as simple string
            data = {
                id: generateMessageId('notify'),
                type: 'info',
                message: notifyData,
                timestamp: new Date().toISOString()
            };
        }
    } else {
        data = notifyData;
        if (!data.id) {
            data.id = generateMessageId('notify');
        }
    }

    // Store in message store
    mapSet(messageStore.notify, data.id, data);

    // Render the notify message
    renderNotifyMessage(data);
    smoothScrollToBottom();
}

// Render notify message
function renderNotifyMessage(data) {
    var content = document.getElementById('content');

    var messageDiv = document.createElement('div');
    messageDiv.id = 'message-' + data.id;
    messageDiv.className = 'chat-bubble notify ' + (data.type || 'info');

    var html = '<div class="notify-icon">' + getNotifyIcon(data.type) + '</div>' +
        '<div class="notify-content">';

    if (data.title) {
        html += '<div class="notify-title">' + data.title + '</div>';
    }

    html += '<div class="notify-message">' + data.message + '</div>';

    if (data.actions && data.actions.length > 0) {
        html += '<div class="notify-actions">';
        data.actions.forEach(function(action) {
            html += '<button onclick="handleNotifyAction(\'' + data.id + '\', \'' + action.action + '\')">' + action.label + '</button>';
        });
        html += '</div>';
    }

    html += '</div>';
    messageDiv.innerHTML = html;

    content.appendChild(messageDiv);
}

// Handle notify action button clicks
function handleNotifyAction(notifyId, action) {
    var data = mapGet(messageStore.notify, notifyId);
    if (data) {
        if (action === 'toggle_details') {
            // Toggle additional details visibility
            var detailsElement = document.getElementById('details-' + notifyId);
            if (detailsElement) {
                var isVisible = detailsElement.style.display !== 'none';
                detailsElement.style.display = isVisible ? 'none' : 'block';

                // Update button text
                var button = document.querySelector('button[onclick="handleNotifyAction(\'' + notifyId + '\', \'toggle_details\')"]');
                if (button) {
                    button.textContent = isVisible ? '상세 보기' : '상세 숨기기';
                }
            }
        } else if (action === 'retry_last_request') {
            // AI 모델 서버 일시 오류 카드의 "재시도" — 이 카드 앞의 마지막 사용자 메시지를
            // regenerateMessage 로 그대로 다시 보낸다(카드와 그 뒤 메시지는 지워지고 재전송).
            var notifyEl = document.getElementById('message-' + notifyId);
            var prev = notifyEl ? notifyEl.previousElementSibling : null;
            while (prev && prev.getAttribute('data-role') !== 'user') {
                prev = prev.previousElementSibling;
            }
            var userMessageId = prev ? prev.getAttribute('data-message-id') : null;
            if (userMessageId) {
                regenerateMessage(userMessageId);
            }
        } else if (action === 'open_personal_llm_settings') {
            // DC-1046: personal_llm_forced 에러 카드의 "설정하러 가기" — 기존 davisOpenSettings
            // 브릿지(OpenSettingsFunction, BrowserFunctionRegistry에 이미 등록됨)를 그대로 재사용한다.
            // davisHandleNotifyAction 브릿지는 Java 쪽에 등록된 곳이 없어(죽은 경로) 쓰지 않는다.
            if (window.davisOpenSettings) {
                window.davisOpenSettings();
            }
        } else {
            // Call Java backend with action
            if (window.davisHandleNotifyAction) {
                window.davisHandleNotifyAction(notifyId, action);
            }
        }
    }
}

// Append notify message with additional details (for error messages)
function appendNotifyMessageWithDetails(notifyJsonString, additionalDetails) {
    console.debug('DEBUG: appendNotifyMessageWithDetails called');
    console.debug('DEBUG: notifyJsonString:', notifyJsonString);
    console.debug('DEBUG: additionalDetails:', additionalDetails);

    try {
        var data = JSON.parse(notifyJsonString);
        console.debug('DEBUG: Parsed notify data:', data);

        // Store in message store
        mapSet(messageStore.notify, data.id, data);

        // Render the notify message with details section
        renderNotifyMessageWithDetails(data, additionalDetails);
        smoothScrollToBottom();
    } catch (e) {
        console.error('Error parsing notify message JSON:', e);
        console.error('Failed notifyJsonString:', notifyJsonString);
    }
}

// Render notify message with additional details
function renderNotifyMessageWithDetails(data, additionalDetails) {
    var content = document.getElementById('content');

    var messageDiv = document.createElement('div');
    messageDiv.id = 'message-' + data.id;
    // AI 모델 서버 오류는 DAVIS 오류와 다른 카드(청회색·출처 라벨)로 그린다 — 문구를 읽지
    // 않아도 출처가 갈리게 해서 LLM 무응답을 DAVIS 결함으로 오인하지 않게 한다.
    var isLlmServer = data.source === 'llm_server';
    messageDiv.className = 'chat-bubble notify ' + (data.type || 'info') + (isLlmServer ? ' llm-server' : '');
    if (data.source) {
        messageDiv.setAttribute('data-error-source', data.source);
    }

    var html = '<div class="notify-icon">' + (isLlmServer ? '⌁' : getNotifyIcon(data.type)) + '</div>' +
        '<div class="notify-content">';

    if (isLlmServer) {
        html += '<div class="notify-source">AI 모델 서버</div>';
    }

    // 스트리밍 도중 끊긴 경우 제목은 결과를 먼저 말하고 원인(표의 제목)은 본문으로 내린다.
    var title = data.title;
    var body = data.message;
    if (isLlmServer && data.partialResponse) {
        body = (data.title ? data.title + ' — ' : '') + (data.message || '');
        title = '응답이 완전히 생성되지 못했습니다';
    }

    if (title) {
        html += '<div class="notify-title">' + title + '</div>';
    }

    html += '<div class="notify-message">' + body + '</div>';

    if (data.actions && data.actions.length > 0) {
        html += '<div class="notify-actions">';
        data.actions.forEach(function(action) {
            html += '<button onclick="handleNotifyAction(\'' + data.id + '\', \'' + action.action + '\')">' + action.label + '</button>';
        });
        html += '</div>';
    }

    // Add details section (initially hidden)
    html += '<div id="details-' + data.id + '" class="notify-details" style="display: none;">' +
            '<div class="details-label">상세 오류 정보:</div>' +
            '<pre class="details-content">' + escapeHtml(additionalDetails) + '</pre>' +
        '</div>';

    html += '</div>';

    // 오류 메시지일 때 피드백 버튼 (VSCode/IntelliJ: 오른쪽 중간)
    if (data.type === 'error') {
        html += '<button type="button" class="notify-error-feedback-btn notify-feedback-btn" title="이 오류에 대한 피드백 보내기">'
            + '<svg width="11" height="11" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round">'
            + '<path d="M14 2H2a1 1 0 0 0-1 1v9a1 1 0 0 0 1 1h3l3 2 3-2h3a1 1 0 0 0 1-1V3a1 1 0 0 0-1-1z"/>'
            + '</svg>'
            + '오류 보내기</button>';
    }

    messageDiv.innerHTML = html;

    content.appendChild(messageDiv);

    // 피드백 버튼 핸들러 연결: onclick 인라인 문자열에 메시지를 끼워넣으면
    // 줄바꿈/따옴표 등으로 JS가 깨져 클릭이 동작하지 않으므로 클로저로 연결한다.
    if (data.type === 'error') {
        var feedbackBtn = messageDiv.querySelector('.notify-feedback-btn');
        if (feedbackBtn) {
            var errorCode = extractFeedbackErrorCode(data);
            var errorMessage = buildFeedbackErrorMessage(data);
            feedbackBtn.addEventListener('click', function() {
                openFeedbackOverlay('error', { errorCode: errorCode, errorMessage: errorMessage });
            });
        }
    }
}

// Append code diff bubble
/* [DEPRECATED - Inline code diff로 대체됨]

/*

// Handle code diff actions [DEPRECATED]
/*

*/

// Get human-readable label for tool status
function getToolStatusLabel(status) {
    if (status === 'success') return '완료';
    if (status === 'error') return '실패';
    if (status === 'running') return '진행 중';
    if (status === 'cancelled') return '취소됨';
    return status;
}

// Append tool message
function appendToolMessage(toolData) {
    // Ensure ID exists
    if (!toolData.id) {
        toolData.id = generateMessageId('tool');
    }

    // Default values
    if (toolData.expanded === undefined) {
        toolData.expanded = false;
    }
    if (!toolData.status) {
        toolData.status = 'running';
    }

    // Store in message store
    mapSet(messageStore.tool, toolData.id, toolData);

    // Render the tool message
    renderToolMessage(toolData);
    smoothScrollToBottom();
}

// Render tool message
function renderToolMessage(data) {
    var content = document.getElementById('content');

    var messageDiv = document.createElement('div');
    messageDiv.id = 'message-' + data.id;
    messageDiv.className = 'chat-bubble tool';

    var html = '<div class="tool-header" onclick="toggleTool(\'' + data.id + '\')">' +
            '<span class="tool-icon ' + (data.expanded ? 'expanded' : '') + '">▶</span>' +
            '<span class="tool-name">[' + data.toolName + ']</span>' +
            '<span class="tool-status status-' + data.status + '">' + getToolStatusLabel(data.status) + '</span>' +
        '</div>' +
        '<div class="tool-body ' + (data.expanded ? 'expanded' : '') + '" id="tool-body-' + data.id + '">';

    if (data.sections && data.sections.length > 0) {
        data.sections.forEach(function(section) {
            html += renderToolSection(section);
        });
    }

    html += '</div>';
    messageDiv.innerHTML = html;

    content.appendChild(messageDiv);
}

// Render tool section
function renderToolSection(section) {
    var contentHtml = '';

    if (section.type === 'json') {
        contentHtml = JSON.stringify(section.content, null, 2);
    } else if (section.type === 'code') {
        contentHtml = escapeHtml(section.content);
    } else {
        contentHtml = section.content;
    }

    return '<div class="tool-section">' +
            '<div class="tool-section-label">' + section.label + '</div>' +
            '<div class="tool-section-content type-' + (section.type || 'text') + '">' +
                contentHtml +
            '</div>' +
        '</div>';
}

// Toggle tool expansion
function toggleTool(toolId) {
    var data = mapGet(messageStore.tool, toolId);
    if (data) {
        data.expanded = !data.expanded;

        // Update UI
        var toolBody = document.getElementById('tool-body-' + toolId);
        var toolIcon = document.querySelector('#message-' + toolId + ' .tool-icon');

        if (toolBody) {
            toolBody.classList.toggle('expanded');
        }
        if (toolIcon) {
            toolIcon.classList.toggle('expanded');
        }
        refreshAssistantRailAfterTransition(
            toolBody,
            toolBody ? toolBody.closest('[data-role="assistant"]') : null
        );
    }
}

// Update tool message status
function updateToolStatus(toolId, status) {
    var data = mapGet(messageStore.tool, toolId);
    if (data) {
        data.status = status;

        // Update UI
        var statusElement = document.querySelector('#message-' + toolId + ' .tool-status');
        if (statusElement) {
            statusElement.className = 'tool-status status-' + status;
            statusElement.textContent = getToolStatusLabel(status);
        }
    }
}

// Add tool section to existing tool message
function addToolSection(toolId, section) {
    var data = mapGet(messageStore.tool, toolId);
    if (data) {
        if (!data.sections) {
            data.sections = [];
        }
        data.sections.push(section);

        // Update UI
        var toolBody = document.getElementById('tool-body-' + toolId);
        if (toolBody) {
            var sectionHtml = renderToolSection(section);
            toolBody.insertAdjacentHTML('beforeend', sectionHtml);
        }
    }
}

// Helper function to escape HTML
function escapeHtml(text) {
    var map = {
        '&': '&amp;',
        '<': '&lt;',
        '>': '&gt;',
        '"': '&quot;',
        "'": '&#039;'
    };
    return text.replace(/[&<>"']/g, function(m) { return map[m]; });
}


// ========== Mode System (Quick / Edit / Agent) ==========

var MODES = [
    { id: 'quick',  svgIcon: SVG.chat,  label: 'Quick',  cssClass: 'mode-quick',  placeholder: '간단한 질문을 입력하세요...', budget: '~1.7K tokens', desc: '간단한 질문, 개념 설명 (토큰 최소)' },
    { id: 'edit',   svgIcon: SVG.edit,  label: 'Edit',   cssClass: 'mode-edit',   placeholder: '변경할 내용을 설명하세요...', budget: '~9.5K tokens', desc: '파일 편집, 리팩토링 (토큰 중간)' },
    { id: 'auto',   svgIcon: SVG.edit,  label: 'Auto',   cssClass: 'mode-auto',   placeholder: '코드 변경을 리뷰 후 적용합니다...', budget: '~9.5K tokens', desc: '코드 변경 즉시 적용 (Ctrl+Z 되돌리기)' },
    { id: 'agent',  svgIcon: SVG.agent, label: 'Agent',  cssClass: 'mode-agent',  placeholder: '작업을 지시하세요...', budget: '~21K tokens', desc: '멀티스텝 자율 작업 (토큰 최대)' }
];
var currentModeIndex = 0;

function getCurrentMode() {
    return MODES[currentModeIndex];
}

function cycleMode() {
    // Cycle through unified modes via Tab
    var keys = Object.keys(UNIFIED_MODES);
    var idx = keys.indexOf(currentUnifiedMode);
    var nextKey = keys[(idx + 1) % keys.length];
    selectUnifiedMode(nextKey);
}

function setMode(modeId) {
    for (var i = 0; i < MODES.length; i++) {
        if (MODES[i].id === modeId) {
            currentModeIndex = i;
            applyMode();
            return;
        }
    }
}

function applyMode() {
    var mode = MODES[currentModeIndex];
    var input = document.getElementById('chat-input');
    var container = document.getElementById('input-container');

    if (input) {
        // Resume placeholder takes priority over mode placeholder.
        if (!isResumedSession) {
            input.placeholder = mode.placeholder;
        }
        // Update rotation base hint to current mode placeholder
        if (typeof placeholderRotation !== 'undefined') {
            placeholderRotation.hints[0] = mode.placeholder;
            placeholderRotation.index = 0;
        }
    }

    // Apply mode-specific border tint to container
    if (container) {
        container.classList.remove('container-mode-quick', 'container-mode-edit', 'container-mode-agent', 'container-mode-auto');
        container.classList.add('container-mode-' + mode.id);
    }

    console.debug('Mode changed to:', mode.id);
}

// ========== Announcement System (Modal + Toast) ==========

var _announcementModalQueue = [];

// ===== Push Banner (DC-487 push path: banner → click → modal) =====
var _pushQueue = [];
var _pushPhase = 'idle'; // 'idle' | 'banner' | 'modal'

// DC-993: SSE 는 전 IDE 공지를 내려주므로, 다른 IDE 전용 update 공지는 이 플러그인에서 팝업하지 않는다.
// update + release.category 가 (내 IDE 아닌) 특정 IDE 이면 억제. runtime/공용/release 없음/내 IDE 는 표시.
var _OTHER_IDE_CATEGORIES = ['vscode', 'intellij', 'eclipse'];
function _isOtherIdeUpdate(ann, myIde) {
    var rc = (ann && ann.release) ? ann.release.category : null;
    return !!ann && ann.category === 'update' && !!rc && _OTHER_IDE_CATEGORIES.indexOf(rc) !== -1 && rc !== myIde;
}

function showPushAnnouncement(json) {
    var ann;
    try { ann = JSON.parse(json); } catch (e) { return; }
    // 다른 IDE 전용 update 공지는 팝업하지 않는다 (DC-993, board 에는 여전히 노출).
    if (_isOtherIdeUpdate(ann, 'eclipse')) return;
    _pushQueue.push(ann);
    if (_pushPhase === 'idle') {
        _showPushBanner();
    } else if (_pushPhase === 'banner') {
        _updatePushBannerCount();
    }
}

function _showPushBanner() {
    if (_pushQueue.length === 0) { _pushPhase = 'idle'; return; }
    _pushPhase = 'banner';
    var ann = _pushQueue[0];
    var area = document.getElementById('push-banner-area');
    if (!area) { _pushPhase = 'idle'; return; }

    var priority = String(ann.priority || 'normal').toLowerCase();
    var isUrgent = priority === 'urgent' || priority === 'critical';
    var isLow = priority === 'low';
    var accentColor = isUrgent ? '#f85149' : isLow ? '#6e7681' : '#58a6ff';
    var badgeText = isUrgent ? '긴급' : isLow ? '알림' : '공지';
    var queueCount = _pushQueue.length;

    var badgeBg = isUrgent ? 'rgba(248,81,73,0.15)' : isLow ? 'rgba(110,118,129,0.15)' : 'rgba(88,166,255,0.15)';
    var badgeBorder = isUrgent ? 'rgba(248,81,73,0.3)' : isLow ? 'rgba(110,118,129,0.3)' : 'rgba(88,166,255,0.3)';
    var bellIcon = '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M8 1a5 5 0 0 1 5 5v3l1.5 2H1.5L3 9V6a5 5 0 0 1 5-5z"/><path d="M6.5 13a1.5 1.5 0 0 0 3 0"/></svg>';
    var queueHtml = (queueCount > 1)
        ? '<span class="push-queue-count" style="font-size:11px;padding:1px 6px;border-radius:10px;background:rgba(88,166,255,0.12);color:#58a6ff;flex-shrink:0;">+' + (queueCount - 1) + '</span>'
        : '';

    var inner = document.createElement('div');
    inner.id = 'push-banner-inner';
    inner.style.cssText = 'display:flex;align-items:center;gap:10px;padding:10px 12px;background:var(--panel-bg,#1c2128);border:1px solid var(--border,#30363d);border-left:3px solid ' + accentColor + ';border-radius:8px;box-shadow:0 -2px 12px rgba(0,0,0,0.2),0 2px 8px rgba(0,0,0,0.15);cursor:pointer;opacity:0;transform:translateY(-12px);transition:transform 0.22s cubic-bezier(0.34,1.56,0.64,1),opacity 0.18s ease;';
    inner.onclick = _onPushBannerClick;
    inner.innerHTML =
        '<span style="color:' + accentColor + ';display:flex;align-items:center;flex-shrink:0;">' + bellIcon + '</span>' +
        '<span style="display:inline-block;font-size:11px;font-weight:700;padding:2px 8px;border-radius:20px;letter-spacing:0.3px;flex-shrink:0;background:' + badgeBg + ';color:' + accentColor + ';border:1px solid ' + badgeBorder + ';">' + badgeText + '</span>' +
        '<span style="flex:1;font-size:13px;font-weight:600;color:var(--text-primary,#e6edf3);overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">' + escapeHtml(ann.title || '') + '</span>' +
        queueHtml +
        '<span style="font-size:11px;color:var(--text-secondary,#8b949e);flex-shrink:0;opacity:0.7;">클릭하여 보기</span>' +
        '<button onclick="event.stopPropagation();_dismissPushBanner();" style="background:none;border:none;color:var(--text-secondary,#8b949e);cursor:pointer;font-size:18px;line-height:1;padding:0 2px;flex-shrink:0;border-radius:4px;" title="닫기">×</button>';

    area.innerHTML = '';
    area.style.cssText = 'margin:0 8px 6px;';
    area.appendChild(inner);

    requestAnimationFrame(function() {
        requestAnimationFrame(function() {
            inner.style.opacity = '1';
            inner.style.transform = 'translateY(0)';
        });
    });
}

function _updatePushBannerCount() {
    var countEl = document.querySelector('#push-banner-inner .push-queue-count');
    if (countEl) {
        countEl.textContent = '+' + (_pushQueue.length - 1);
    } else if (_pushQueue.length > 1) {
        _showPushBanner();
    }
}

function _dismissPushBanner() {
    var area = document.getElementById('push-banner-area');
    if (area) area.innerHTML = '';
    _pushQueue.forEach(function(ann) {
        if (ann && ann.id) dismissAnnouncement(String(ann.id));
    });
    _pushQueue = [];
    _pushPhase = 'idle';
}

// DC-993: 배너 클릭 분기. davisOpenBoard(Java)가 클릭 시점에 adminBackendUrl 을 재확인해
// 게시판을 열면 true, 미설정(standalone)·실패면 false 를 반환한다. false 일 때만 기존 모달로
// 폴백한다. 가용 여부를 클릭 시점에 Java 가 판정하므로 캐시 플래그의 stale 문제가 없다.
// VS Code/IntelliJ 정책과 동일 — 게시판 별도 버튼은 두지 않는다.
// DC-1537: 게시판을 연 시점이 곧 읽음이므로 배너도 함께 닫는다(× 와 동일하게 큐 전체 dismiss).
function _onPushBannerClick() {
    if (typeof window.davisOpenBoard === 'function') {
        var ann = _pushQueue[0];
        var opened = window.davisOpenBoard(ann && ann.id != null ? String(ann.id) : '');
        if (opened) {
            _dismissPushBanner();
            return;
        }
    }
    _openPushModal();
}

function _openPushModal() {
    var area = document.getElementById('push-banner-area');
    if (area) area.innerHTML = '';
    _pushPhase = 'modal';
    _announcementModalQueue.push(_pushQueue.shift());
    showNextAnnouncementModal();
}

// ===== DC-1019: Context Danger Warning Banner =====
// 채팅당 한 번 — 닫힌 뒤 danger 가 이어져도 다시 띄우지 않는다. 새 채팅·이력 열기(clearChat)에서
// resetContextDangerBanner() 가 되돌린다.
var _contextDangerBannerShown = false;
var CONTEXT_DANGER_NOTICE_TEXT = '컨텍스트 사용량이 위험 수준입니다. 대화를 정리하거나 새 채팅을 시작해주세요.';
var CONTEXT_DANGER_NOTICE_DURATION_MS = 5000;
var _contextDangerBannerTimer = null;      // 자동 소멸
var _contextDangerBannerHideTimer = null;  // 닫힘 전환 뒤 DOM 정리

function _clearContextDangerBannerTimers() {
    if (_contextDangerBannerTimer) { clearTimeout(_contextDangerBannerTimer); _contextDangerBannerTimer = null; }
    if (_contextDangerBannerHideTimer) { clearTimeout(_contextDangerBannerHideTimer); _contextDangerBannerHideTimer = null; }
}

function showContextDangerBanner() {
    if (_contextDangerBannerShown) return;
    _contextDangerBannerShown = true;

    var area = document.getElementById('context-danger-banner-area');
    if (!area) return;

    var inner = document.createElement('div');
    inner.id = 'context-danger-banner-inner';
    inner.className = 'context-danger-banner-content';
    inner.setAttribute('role', 'alert');
    inner.innerHTML =
        '<span class="danger-icon">⚠️</span>' +
        '<span class="danger-message"></span>' +
        '<button class="danger-dismiss-btn" onclick="dismissContextDangerBanner();" title="닫기">×</button>';
    inner.querySelector('.danger-message').textContent = CONTEXT_DANGER_NOTICE_TEXT;

    // 앞서 닫을 때 영역에 남긴 전환 스타일과 타이머를 걷어낸다 — 남아 있으면 새 배너가 보이지 않는다.
    _clearContextDangerBannerTimers();
    area.style.opacity = '';
    area.style.transform = '';
    area.innerHTML = '';
    area.className = 'context-danger-banner-area';
    area.appendChild(inner);

    // Animate in
    requestAnimationFrame(function() {
        requestAnimationFrame(function() {
            inner.style.opacity = '1';
            inner.style.transform = 'translateY(0)';
        });
    });

    // DC-987: VSCode 파리티 — 5초 후 자동 소멸(수동 × 버튼은 그대로 유지)
    _contextDangerBannerTimer = setTimeout(function() {
        dismissContextDangerBanner();
    }, CONTEXT_DANGER_NOTICE_DURATION_MS);
}

// ===== 대화 턴 한도 안내 — 컨텍스트 경고 배너와 같은 자리·모양(헤더 아래 전용 줄) =====
// 도달은 새 채팅 전까지 유지하므로 닫기 버튼·타이머가 없다. 띄우고 내리는 판정은 Java 쪽
// TurnLimitNoticePolicy 가 하고, 여기서는 그리기만 한다.
function showTurnLimitNotice(kind, text) {
    var area = document.getElementById('turn-limit-notice-area');
    if (!area) return;

    var inner = document.createElement('div');
    inner.className = 'context-danger-banner-content turn-limit-notice';
    inner.setAttribute('data-kind', kind);
    inner.setAttribute('role', 'status');
    inner.innerHTML = '<span class="danger-icon">⚠️</span><span class="danger-message"></span>';
    inner.querySelector('.danger-message').textContent = text;

    area.innerHTML = '';
    area.className = 'context-danger-banner-area';
    area.appendChild(inner);

    requestAnimationFrame(function() {
        requestAnimationFrame(function() {
            inner.style.opacity = '1';
            inner.style.transform = 'translateY(0)';
        });
    });
}

function clearTurnLimitNotice() {
    var area = document.getElementById('turn-limit-notice-area');
    if (area) {
        area.innerHTML = '';
        area.className = '';
    }
}

function dismissContextDangerBanner() {
    _clearContextDangerBannerTimers();
    var area = document.getElementById('context-danger-banner-area');
    if (area) {
        area.style.opacity = '0';
        area.style.transform = 'translateY(-12px)';
        _contextDangerBannerHideTimer = setTimeout(function() {
            _contextDangerBannerHideTimer = null;
            area.innerHTML = '';
            area.className = '';
            area.style.opacity = '';
            area.style.transform = '';
        }, 200);
    }
}

// 새 채팅·이력 열기 — 떠 있는 배너를 바로 내리고 다시 띄울 수 있게 되돌린다.
function resetContextDangerBanner() {
    _clearContextDangerBannerTimers();
    _contextDangerBannerShown = false;
    var area = document.getElementById('context-danger-banner-area');
    if (area) {
        area.innerHTML = '';
        area.className = '';
        area.style.opacity = '';
        area.style.transform = '';
    }
}

// ===== DC-987: 입력창 툴바 컨텍스트 사용량 도넛 게이지 (VSCode 파리티) =====
// updateMessageTokenUsage(삭제됨)가 쓰던 것과 동일한 STREAM_END 데이터를 받아
// 입력창 툴바 안(#context-usage-gauge-area, +/이미지 버튼 다음)의 도넛 게이지에
// 렌더한다. hover: 퍼센트 툴팁, click: 토큰 분해 팝오버 토글, danger 진입 시
// showContextDangerBanner() 트리거(과거 updateMessageTokenUsage 안에 있던 트리거를
// 이 함수로 이전 — 그 함수가 삭제되면서 유일한 호출부가 없어지기 때문).
var _contextUsageGaugeDetailsOpen = false;
var GAUGE_RADIUS = 7;
var GAUGE_CIRCUMFERENCE = 2 * Math.PI * GAUGE_RADIUS;

// DC-987: #input-toolbar-left가 overflow:hidden(파일칩 말줄임용)이라, 그 안에 있는 게이지에서
// position:absolute로 위쪽에 띄우면 그 overflow에 잘려 안 보인다. position:fixed + 뷰포트 기준
// 좌표(getBoundingClientRect)로 직접 계산해 이 클리핑을 피한다.
function positionAboveTrigger(triggerEl, targetEl, centerHorizontally) {
    if (!triggerEl || !targetEl) return;
    var rect = triggerEl.getBoundingClientRect();
    targetEl.style.bottom = (window.innerHeight - rect.top + 6) + 'px';
    if (centerHorizontally) {
        targetEl.style.left = (rect.left + rect.width / 2) + 'px';
        targetEl.style.transform = 'translateX(-50%)';
    } else {
        targetEl.style.left = rect.left + 'px';
    }
}

function updateContextUsageGauge(lastInputTokens, contextLength, contextBreakdownJson, usageWarningLevel, effectiveWorkingWindow) {
    var area = document.getElementById('context-usage-gauge-area');
    if (!area) return;

    if (!contextLength || contextLength <= 0) {
        area.innerHTML = '';
        return;
    }

    var contextBreakdown = null;
    if (contextBreakdownJson && contextBreakdownJson !== 'null' && contextBreakdownJson.startsWith('{')) {
        try {
            contextBreakdown = JSON.parse(contextBreakdownJson);
        } catch (e) {
            // Silently ignore JSON parse errors
        }
    }

    var fmtToken = function(n) {
        if (n >= 1000000) return (n / 1000000).toFixed(1) + 'M';
        if (n >= 1000) return (n / 1000).toFixed(1) + 'K';
        return Number(n).toLocaleString();
    };

    // DC-987: 80% 이상 주황, 100% 초과 빨강 — 백엔드 usageWarningLevel(caution/danger)과는
    // 별개로 프론트에서 직접 계산한 usagePercent 기준(VSCode ContextUsageIndicator와 동일 규칙).
    var percent = Math.round((lastInputTokens / contextLength) * 100);
    var ringColor = 'var(--accent-blue)';
    if (percent > 100) {
        ringColor = '#d63838';
    } else if (percent >= 80) {
        ringColor = '#d97706';
    }
    var clampedFraction = Math.max(0, Math.min(100, percent)) / 100;
    var dashOffset = GAUGE_CIRCUMFERENCE * (1 - clampedFraction);

    var breakdownCategories = [
        { key: 'systemPrompt', label: '시스템 프롬프트' },
        { key: 'agent', label: '에이전트' },
        { key: 'memory', label: '메모리' },
        { key: 'skills', label: '스킬' },
        { key: 'conversation', label: '대화' },
        { key: 'toolResults', label: '도구 결과' }
    ];
    var detailItems = [];
    if (contextBreakdown && typeof contextBreakdown === 'object') {
        for (var k = 0; k < breakdownCategories.length; k++) {
            var cat = breakdownCategories[k];
            if (contextBreakdown[cat.key] && contextBreakdown[cat.key] > 0) {
                detailItems.push({ label: cat.label, value: fmtToken(contextBreakdown[cat.key]) });
            }
        }
    }
    var hasDetails = detailItems.length > 0;

    var html = '<div class="context-usage-gauge-trigger">' +
        '<svg width="18" height="18" viewBox="0 0 18 18">' +
        '<circle class="context-usage-gauge-track" cx="9" cy="9" r="' + GAUGE_RADIUS + '" fill="none" stroke-width="2.5"/>' +
        '<circle cx="9" cy="9" r="' + GAUGE_RADIUS + '" fill="none" stroke="' + ringColor + '" stroke-width="2.5" ' +
        'stroke-dasharray="' + GAUGE_CIRCUMFERENCE + '" stroke-dashoffset="' + dashOffset + '" stroke-linecap="round" transform="rotate(-90 9 9)"/>' +
        '</svg>' +
        '<span class="context-usage-gauge-tooltip">' + percent + '% context used</span>' +
        '</div>';

    if (hasDetails) {
        html += '<div class="context-usage-details" style="display:' + (_contextUsageGaugeDetailsOpen ? 'block' : 'none') + '">' +
            '<div class="breakdown-header">토큰 분해</div>';
        for (var i = 0; i < detailItems.length; i++) {
            html += '<div class="breakdown-item"><span class="breakdown-label">' + detailItems[i].label + ':</span>' +
                '<span class="breakdown-value">' + detailItems[i].value + '</span></div>';
        }
        html += '</div>';
    }

    area.innerHTML = '<div class="context-usage-gauge">' + html + '</div>';

    var triggerEl = area.querySelector('.context-usage-gauge-trigger');
    var tooltipEl = area.querySelector('.context-usage-gauge-tooltip');
    positionAboveTrigger(triggerEl, tooltipEl, true);

    if (hasDetails) {
        var detailsEl = area.querySelector('.context-usage-details');
        positionAboveTrigger(triggerEl, detailsEl, false);
        if (triggerEl && detailsEl) {
            triggerEl.onclick = function() {
                _contextUsageGaugeDetailsOpen = !_contextUsageGaugeDetailsOpen;
                detailsEl.style.display = _contextUsageGaugeDetailsOpen ? 'block' : 'none';
                // 팝오버를 다시 열 때 위치 재계산 (그사이 리사이즈 등으로 트리거 위치가 바뀌었을 수 있음)
                if (_contextUsageGaugeDetailsOpen) {
                    positionAboveTrigger(triggerEl, detailsEl, false);
                }
            };
        }
    }

    // DC-1019/DC-987: 위험 수준 진입 시 배너 트리거 (채팅당 1회, showContextDangerBanner 내부에서 가드)
    if (usageWarningLevel === 'danger' && typeof showContextDangerBanner === 'function') {
        showContextDangerBanner();
    }
}

function resetContextUsageGauge() {
    var area = document.getElementById('context-usage-gauge-area');
    if (area) area.innerHTML = '';
    _contextUsageGaugeDetailsOpen = false;
}

// ===== Modal Popup (urgent/critical) =====

function showNextAnnouncementModal() {
    if (_announcementModalQueue.length === 0) return;

    var ann = _announcementModalQueue[0];
    var modal = document.getElementById('announcementModal');
    if (!modal) return;

    var priority = String(ann.priority || 'normal').toLowerCase();
    var isUrgent = priority === 'urgent' || priority === 'critical';
    var isLow = priority === 'low';
    var accentColor = isUrgent ? '#f85149' : isLow ? '#6e7681' : '#58a6ff';
    var badgeText = isUrgent ? '긴급' : isLow ? '알림' : '공지';
    var badgeClass = isUrgent ? 'ann-badge-urgent' : isLow ? 'ann-badge-low' : 'ann-badge-normal';

    // Accent top border on card
    var card = modal.querySelector('.ann-modal-card');
    if (card) card.style.borderTop = '3px solid ' + accentColor;

    // Bell icon color
    var bellEl = document.getElementById('annModalBellIcon');
    if (bellEl) bellEl.style.color = accentColor;

    var badge = document.getElementById('annModalBadge');
    badge.textContent = badgeText;
    badge.className = 'ann-modal-badge ' + badgeClass;

    // Queue count
    var countEl = document.getElementById('annQueueCount');
    if (countEl) {
        if (_announcementModalQueue.length > 1) {
            countEl.textContent = _announcementModalQueue.length + '개 대기 중';
            countEl.style.display = '';
        } else {
            countEl.style.display = 'none';
        }
    }

    document.getElementById('annModalTitle').textContent = ann.title || '';
    document.getElementById('annModalContent').textContent = ann.content || ann.message || '';

    var releaseEl = document.getElementById('annModalRelease');
    if (ann.release) {
        var r = ann.release;
        var dateStr = '';
        if (r.release_date) {
            try {
                dateStr = new Date(r.release_date).toLocaleDateString('ko-KR', { year: 'numeric', month: 'long', day: 'numeric' });
            } catch(e) {
                dateStr = String(r.release_date).substring(0, 10);
            }
        }
        var metaHtml = '';
        if (r.version) metaHtml += '<span class="ann-release-version">' + escapeHtml(r.version) + '</span>';
        if (r.category) metaHtml += '<span class="ann-release-category">' + escapeHtml(r.category) + '</span>';
        if (dateStr) metaHtml += '<span class="ann-release-date">' + escapeHtml(dateStr) + '</span>';
        document.getElementById('annReleaseMeta').innerHTML = metaHtml;
        releaseEl.style.display = '';
    } else {
        releaseEl.style.display = 'none';
    }

    modal.style.display = 'flex';
    modal.setAttribute('data-ann-id', ann.id || '');
}

function closeAnnouncementModal(event) {
    if (event && event.target !== document.getElementById('announcementModal')) return;

    var modal = document.getElementById('announcementModal');
    if (!modal) return;

    var annId = modal.getAttribute('data-ann-id');
    modal.style.display = 'none';

    // Dismiss this announcement
    if (annId) {
        dismissAnnouncement(annId);
    }

    _announcementModalQueue.shift();
    if (_pushQueue.length > 0) {
        // push path: remaining items → back to banner
        _pushPhase = 'idle';
        _showPushBanner();
    } else if (_announcementModalQueue.length > 0) {
        // polling path: more urgent items → show next modal
        setTimeout(showNextAnnouncementModal, 300);
    } else {
        _pushPhase = 'idle';
    }
}

// ===== Common =====

function dismissAnnouncement(announcementId) {
    if (typeof davisDismissAnnouncement === 'function') {
        davisDismissAnnouncement(announcementId);
    }
}

// ========== Resource Chips Functions ==========


function removeResourceChip(path) {
    if (typeof removeResource === 'function') {
        removeResource(path);
    }
}


// ========== DC-980: Slash 2단계 네임스페이스 (전략 A — 클라이언트 재조립) ==========
// slashCommands.ts 순수 로직 이식. runtime 라우팅은 무변경 — 제출 시 display→canonical 와이어로 재조립.
// 카테고리(agent/skill/mcp/command)는 type과 1:1 고정. normalize 는 [_-]→space. toDisplay 는 {type}- 1회 제거.
(function(global) {
    var SLASH_CATEGORIES = [
        { namespace: 'agent',   type: 'agent',   description: '에이전트로 실행' },
        { namespace: 'skill',   type: 'skill',   description: '스킬 실행' },
        { namespace: 'mcp',     type: 'mcp',     description: 'MCP 도구 호출' },
        { namespace: 'command', type: 'command', description: '커맨드 실행' }
    ];
    var CATEGORY_BY_NS = {};
    SLASH_CATEGORIES.forEach(function(c) { CATEGORY_BY_NS[c.namespace] = c; });

    // §3 매칭 정규화: 대소문자·underscore↔space·연속공백. 하이픈은 [_-] 로 함께 접는다(canonical 은 별도 보존).
    function normalize(s) {
        return String(s == null ? '' : s)
            .trim().toLowerCase()
            .replace(/[_-]/g, ' ')
            .replace(/\s+/g, ' ');
    }

    // §2 canonical → display: skill/mcp/agent 는 선행 "{type}-" 1회만 제거, command 는 원본. split('-') 금지.
    // mcp-tool 은 canonical "mcp-{server}:{tool}" → ':' 뒤 tool 이름만.
    function toDisplay(item) {
        if (item.type === 'command') return item.name;
        if (item.type === 'mcp-tool') {
            var ci = item.name.lastIndexOf(':');
            return ci >= 0 ? item.name.slice(ci + 1) : item.name;
        }
        var prefix = item.type + '-';
        return item.name.indexOf(prefix) === 0 ? item.name.slice(prefix.length) : item.name;
    }

    // §4 caret 앞 텍스트 단계 판정. '/' 는 텍스트 맨 앞에서만.
    function parseSlashInput(text) {
        if (String(text).charAt(0) !== '/') return { kind: 'none' };
        var rest = text.slice(1);
        var sp = rest.indexOf(' ');
        if (sp === -1) return { kind: 'category', query: rest };
        var first = rest.slice(0, sp);
        var cat = CATEGORY_BY_NS[normalize(first)];
        if (!cat) return { kind: 'none' };                                  // §5-3 유효하지 않은 카테고리
        var afterNs = rest.slice(sp + 1);
        if (afterNs.indexOf(' ') === -1) {
            return { kind: 'item', namespace: cat.namespace, type: cat.type, query: afterNs };
        }
        return { kind: 'prompt', namespace: cat.namespace, type: cat.type };
    }

    function filterCategories(query) {
        var q = normalize(query);
        return SLASH_CATEGORIES.filter(function(c) { return !q || c.namespace.indexOf(q) === 0; });
    }

    // 1단계(카테고리 레벨)에 직접 노출되는 커맨드(/loop 등) 판정 — 채팅 컨텍스트 조작
    // (/command 하위)이 아닌 독립 기능의 성격 구분. Java 는 문자열("true")로 보낸다.
    function isTopLevel(r) {
        return r.topLevel === true || r.topLevel === 'true';
    }

    function itemsOfType(registry, type) {
        // topLevel 커맨드는 카테고리 네임스페이스 소속이 아니다 — 목록·제출 재조립 모두
        // 제외 (직접 `/loop …` 만 유효, 1단계 노출은 topLevelCommands 가 담당)
        return registry.filter(function(r) { return r.type === type && !isTopLevel(r); }).map(function(r) {
            return { display: toDisplay(r), description: r.description || '', type: r.type, canonicalName: r.name, namespace: type };
        });
    }

    // 1단계(카테고리 레벨)에 직접 노출할 topLevel 커맨드 — query 로 prefix 필터.
    function topLevelCommands(registry, query) {
        var q = normalize(query);
        return (registry || []).filter(isTopLevel).map(function(r) {
            return { display: toDisplay(r), description: r.description || '', type: r.type, canonicalName: r.name, namespace: r.type };
        }).filter(function(it) {
            return !q || normalize(it.display).indexOf(q) === 0;
        });
    }

    function filterItems(registry, type, query) {
        var q = normalize(query);
        return itemsOfType(registry, type).filter(function(it) {
            return !q || normalize(it.display).indexOf(q) !== -1 || normalize(it.description).indexOf(q) !== -1;
        });
    }

    // ── MCP 3단계: 서버 확정 후 도구 힌트(발견성) + 선택적 고정 ──
    // 특정 MCP 서버(canonical `mcp-{server}`)에 속한 도구 목록. query 로 필터.
    function mcpToolsForServer(registry, serverCanonical, query) {
        var q = normalize(query || '');
        return (registry || []).filter(function(r) {
            return r.type === 'mcp-tool' && r.server === serverCanonical;
        }).map(function(r) {
            return { display: toDisplay(r), description: r.description || '', type: 'mcp-tool', canonicalName: r.name, namespace: 'mcp' };
        }).filter(function(it) {
            return !q || normalize(it.display).indexOf(q) !== -1 || normalize(it.description).indexOf(q) !== -1;
        });
    }

    // `/mcp {server} {toolquery}` 도구-힌트 서브단계 판정.
    // 서버가 확정(뒤에 공백)되고, 그 뒤가 아직 단일 토큰(도구 입력 중)일 때만 힌트를 띄운다.
    // 도구 토큰이 완성돼 공백이 더 들어오면(프롬프트/고정) null.
    function mcpToolStage(text, registry) {
        if (String(text).charAt(0) !== '/') return null;
        var rest = text.slice(1);
        var sp = rest.indexOf(' ');
        if (sp === -1) return null;
        if (normalize(rest.slice(0, sp)) !== 'mcp') return null;
        var after = rest.slice(sp + 1);
        var endsWithSpace = /\s$/.test(after);
        var parts = after.split(/\s+/).filter(Boolean);
        var servers = itemsOfType(registry || [], 'mcp');
        var server = null, consumed = 0;
        var maxS = Math.min(parts.length, MAX_ITEM_WORDS);
        for (var k = maxS; k >= 1; k--) {
            var cand = normalize(parts.slice(0, k).join(' '));
            var hit = null;
            for (var i = 0; i < servers.length; i++) {
                if (normalize(servers[i].display) === cand) { hit = servers[i]; break; }
            }
            if (hit) { server = hit; consumed = k; break; }
        }
        if (!server) return null; // 서버 미확정
        var restParts = parts.slice(consumed);
        if (restParts.length === 0) {
            return endsWithSpace ? { serverDisplay: server.display, serverCanonical: server.canonicalName, query: '' } : null;
        }
        if (restParts.length === 1 && !endsWithSpace) {
            return { serverDisplay: server.display, serverCanonical: server.canonicalName, query: restParts[0] };
        }
        return null;
    }

    var MAX_ITEM_WORDS = 8; // 공백 포함 항목명 longest-match 상한(runtime 과 동일)

    // 제출 해석(전략 A 핵심): passthrough / send(재조립) / error 분기. 프롬프트 절단 없음.
    function resolveSubmit(text, registry) {
        registry = registry || [];
        if (String(text).charAt(0) !== '/') return { action: 'passthrough' };
        var rest = text.slice(1);
        var sp = rest.indexOf(' ');
        var first = sp === -1 ? rest : rest.slice(0, sp);
        var cat = CATEGORY_BY_NS[normalize(first)];
        if (!cat) return { action: 'passthrough' };                         // 직접/구형(§5-9)/일반(§5-3) 입력은 원문 그대로

        var after = sp === -1 ? '' : rest.slice(sp + 1);
        if (normalize(after) === '') {
            return { action: 'error', message: '「/' + cat.namespace + '」 뒤에 실행할 항목을 선택하세요.' }; // §5-4
        }

        // mcp 는 서버 + (선택) 도구 2레벨. 서버 확정 후 다음 토큰이 그 서버의 도구면 고정.
        if (cat.type === 'mcp') return resolveMcpSubmit(after, registry);

        var items = itemsOfType(registry, cat.type);
        var tokens = after.split(/\s+/).filter(Boolean);

        // longest-match: 긴 후보부터 정확 일치 탐색(공백 포함 항목명 대응). 뒤는 프롬프트.
        var maxK = Math.min(tokens.length, MAX_ITEM_WORDS);
        for (var k = maxK; k >= 1; k--) {
            var candidate = normalize(tokens.slice(0, k).join(' '));
            var hit = null;
            for (var i = 0; i < items.length; i++) {
                if (normalize(items[i].display) === candidate) { hit = items[i]; break; }
            }
            if (hit) {
                var prompt = tokens.slice(k).join(' ');
                return { action: 'send', wire: prompt ? '/' + hit.canonicalName + ' ' + prompt : '/' + hit.canonicalName };
            }
        }

        // §5-7: 미선택 부분입력(프롬프트 없음)에서 유일 prefix 매칭이면 그 항목으로 전송.
        var q = normalize(after);
        var prefixHits = items.filter(function(it) { return normalize(it.display).indexOf(q) === 0; });
        if (prefixHits.length === 1) {
            return { action: 'send', wire: '/' + prefixHits[0].canonicalName };
        }

        return { action: 'error', message: '존재하지 않는 ' + cat.namespace + ': "' + after.trim() + '"' }; // §5-5/5-7
    }

    // mcp 제출 해석 — 서버 longest-match 후, 다음 토큰이 그 서버의 도구면 도구를 고정
    // (`/mcp-{server}:{tool}`), 아니면 server-level(`/mcp-{server}`)로 전송.
    function resolveMcpSubmit(after, registry) {
        var servers = itemsOfType(registry, 'mcp');
        var tokens = after.split(/\s+/).filter(Boolean);
        var maxK = Math.min(tokens.length, MAX_ITEM_WORDS);
        for (var k = maxK; k >= 1; k--) {
            var cand = normalize(tokens.slice(0, k).join(' '));
            var server = null;
            for (var i = 0; i < servers.length; i++) {
                if (normalize(servers[i].display) === cand) { server = servers[i]; break; }
            }
            if (!server) continue;
            var restToks = tokens.slice(k);
            // 도구 고정: 다음 토큰이 이 서버의 도구명과 일치하면 그 도구로.
            if (restToks.length >= 1) {
                var tools = mcpToolsForServer(registry, server.canonicalName);
                var tool = null;
                for (var j = 0; j < tools.length; j++) {
                    if (normalize(tools[j].display) === normalize(restToks[0])) { tool = tools[j]; break; }
                }
                if (tool) {
                    var tprompt = restToks.slice(1).join(' ');
                    return { action: 'send', wire: tprompt ? '/' + tool.canonicalName + ' ' + tprompt : '/' + tool.canonicalName };
                }
            }
            // server-level (기존 동작): 도구 미지정
            var sprompt = restToks.join(' ');
            return { action: 'send', wire: sprompt ? '/' + server.canonicalName + ' ' + sprompt : '/' + server.canonicalName };
        }
        // 서버 미확정: 유일 prefix 면 그 서버로, 아니면 에러
        var q = normalize(after);
        var prefixHits = servers.filter(function(s) { return normalize(s.display).indexOf(q) === 0; });
        if (prefixHits.length === 1) return { action: 'send', wire: '/' + prefixHits[0].canonicalName };
        return { action: 'error', message: '존재하지 않는 mcp: "' + after.trim() + '"' };
    }

    function isEmptyNamespace(registry, type) {
        return !(registry || []).some(function(r) { return r.type === type; });
    }

    global.DavisSlash = {
        SLASH_CATEGORIES: SLASH_CATEGORIES,
        normalize: normalize,
        toDisplay: toDisplay,
        parseSlashInput: parseSlashInput,
        filterCategories: filterCategories,
        filterItems: filterItems,
        topLevelCommands: topLevelCommands,
        mcpToolsForServer: mcpToolsForServer,
        mcpToolStage: mcpToolStage,
        resolveSubmit: resolveSubmit,
        isEmptyNamespace: isEmptyNamespace
    };
})(window);

// Java 가 push 하는 병합 레지스트리(builtin + runtime 캐시, canonical 이름).
window.__davisSlashRegistry = window.__davisSlashRegistry || [];
// DC-980: '/' 오픈 시 레지스트리 재요청 throttle(3초). 세션 인증 후 로드된 agent 반영용.
var __lastSlashRegistryReq = 0;

// Java → JS 레지스트리 push 진입점. 팝업이 열려 있으면 즉시 재렌더
// (인증 후 뒤늦게 로드된 agent 가 "항목 없음" 을 채우도록).
window.davisSlashRegistry = function(json) {
    try { window.__davisSlashRegistry = JSON.parse(json) || []; }
    catch (e) { window.__davisSlashRegistry = []; }
    var input = document.getElementById('chat-input');
    if (input && input.value.charAt(0) === '/' && isAutocompleteVisible()) {
        handleSlashInput(input.value);
    }
};

// ========== Autocomplete Popup Functions ==========

var autocompleteSelectedIndex = 0;
var autocompleteItems = [];
var lastSlashCmdToken = null;

// type(대문자) → 팝업 아이콘.
function autocompleteIconFor(type) {
    if (type === 'DIRECTORY') return '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M2 3h4l2 2h6v8H2V3z"/></svg>';
    if (type === 'COMMAND') return SVG.gear;
    if (type === 'SKILL') return SVG.sparkle;
    if (type === 'MCP' || type === 'MCP_TOOL') return SVG.plug;
    if (type === 'AGENT') return SVG.person;
    if (type === 'MODEL') return '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><ellipse cx="8" cy="3.5" rx="5" ry="2"/><path d="M3 3.5v4c0 1.1 2.2 2 5 2s5-.9 5-2v-4M3 7.5v4c0 1.1 2.2 2 5 2s5-.9 5-2v-4"/></svg>';
    return SVG.file;
}

// DC-1322: '/model' 단계 — 자동완성 팝업을 툴바와 동일한 모델 목록으로 채운다.
function renderModelSlashPopup(text) {
    var query = text.replace(/^\/model\s*/i, '').trim().toLowerCase();
    var items = buildModelMenuOptions(query).map(function(opt) {
        return { name: opt.label, desc: '', type: 'MODEL', _slash: true, _kind: 'model-item', model: opt.model };
    });

    if (items.length === 0) {
        renderSlashEmpty(llmSourceForModelSwitcher === 'personal' ? '/model — 모델 목록을 불러오는 중…' : '/model');
        return;
    }
    renderSlashPopup('/model', items);
}

// DC-980: '/' 입력의 2단계 팝업을 JS 로컬에서 렌더. (Java 는 registry 공급·'@' 만 담당)
function handleSlashInput(text) {
    if (typeof DavisSlash === 'undefined') return;

    // DC-1322: model 은 Runtime 슬래시 레지스트리에 없는 클라이언트 전용 가상 카테고리라
    // DavisSlash.parseSlashInput 보다 먼저 처리한다(그쪽엔 'model' 네임스페이스가 없어 유효하지
    // 않은 카테고리로 판정돼 팝업이 닫혀버린다).
    if (/^\/model(\s|$)/i.test(text)) {
        if (modelSwitcherEligible()) renderModelSlashPopup(text);
        else hideAutocompletePopup();
        return;
    }

    var parse = DavisSlash.parseSlashInput(text);
    var registry = window.__davisSlashRegistry || [];

    // DC-980 mcp 3단계: '/mcp {server} ' 이후 그 서버 도구를 힌트로 노출(발견성). parse 는 'prompt' 로 판정됨.
    // 자동 하이라이트 없음 → Enter=전송(server-level), ↓/클릭=도구 고정(`/mcp {server} {tool} `).
    var mt = DavisSlash.mcpToolStage(text, registry);
    if (mt) {
        var tools = DavisSlash.mcpToolsForServer(registry, mt.serverCanonical, mt.query);
        if (tools.length > 0) {
            var thints = tools.map(function(t) {
                return { name: t.display, desc: t.description, type: 'MCP_TOOL',
                         _slash: true, _kind: 'mcp-tool', namespace: 'mcp',
                         serverDisplay: mt.serverDisplay, canonicalName: t.canonicalName };
            });
            renderSlashPopup(mt.serverDisplay + ' 도구 · 바로 요청을 입력해도 됩니다', thints, true);
            return;
        }
        // 도구 0개 → server-level 프롬프트로(팝업 닫음).
    }

    if (parse.kind === 'none' || parse.kind === 'prompt') { hideAutocompletePopup(); return; }

    // DC-980: '/' 팝업이 열릴 때마다 레지스트리를 강제 재요청(3초 throttle).
    // agent/skill 은 세션 인증·컨텍스트 로드가 끝난 뒤에야 런타임 캐시에 채워지므로(§6),
    // 최초 fetch 가 인증 전이면 agent 만 0개로 굳는다. 도착하면 window.davisSlashRegistry() 가 즉시 재렌더한다.
    var __now = Date.now();
    if (__now - __lastSlashRegistryReq > 3000 && typeof davisRequestSlashRegistry === 'function') {
        __lastSlashRegistryReq = __now;
        try { davisRequestSlashRegistry(); } catch (e) {}
    }

    if (parse.kind === 'category') {
        var cats = DavisSlash.filterCategories(parse.query);
        var citems = cats.map(function(c) {
            return { name: c.namespace, desc: c.description, type: c.type.toUpperCase(),
                     _slash: true, _kind: 'category', namespace: c.namespace };
        });
        // DC-1322: 'model'도 최상위 카테고리 후보로 노출(가능할 때만) — 다른 카테고리와 동일한
        // prefix 필터 규칙 적용.
        if (modelSwitcherEligible() && 'model'.indexOf(DavisSlash.normalize(parse.query)) === 0) {
            citems.push({ name: 'model', desc: '다른 모델로 계속 대화하기', type: 'MODEL',
                          _slash: true, _kind: 'model-category', namespace: 'model' });
        }
        // topLevel 커맨드(/loop 등) — 카테고리와 같은 레벨에 직접 노출.
        // 채팅 컨텍스트 조작(/command 하위)과 성격이 달라 1단계로 분리한다.
        var tops = DavisSlash.topLevelCommands(registry, parse.query);
        tops.forEach(function(t) {
            citems.push({ name: t.display, desc: t.description, type: t.type.toUpperCase(),
                          _slash: true, _kind: 'toplevel', namespace: t.namespace, canonicalName: t.canonicalName });
        });
        if (citems.length === 0) { hideAutocompletePopup(); return; }
        renderSlashPopup('슬래시 명령 — 범주 선택', citems);
        return;
    }

    // 2단계(item): 재요청은 위에서 throttle 처리, type 항목 0개면 "항목 없음"(§5-6).
    // 뒤늦게 agent 가 도착하면 davisSlashRegistry() 재렌더가 채운다.
    var header = '/' + parse.namespace;
    if (DavisSlash.isEmptyNamespace(registry, parse.type)) { renderSlashEmpty(header); return; }
    var ditems = DavisSlash.filterItems(registry, parse.type, parse.query);
    if (ditems.length === 0) { renderSlashEmpty(header); return; }
    var mapped = ditems.map(function(d) {
        return { name: d.display, desc: d.description, type: d.type.toUpperCase(),
                 _slash: true, _kind: 'item', namespace: d.namespace, canonicalName: d.canonicalName };
    });
    renderSlashPopup(header, mapped);
}

// noAutoHighlight: mcp 도구 힌트처럼 무선택(-1)으로 시작 → Enter 는 전송으로 흘리고 ↓/클릭으로만 선택.
function renderSlashPopup(headerText, items, noAutoHighlight) {
    var popup = document.getElementById('autocomplete-popup');
    var header = document.getElementById('autocomplete-header');
    var list = document.getElementById('autocomplete-list');
    if (!popup || !list) return;
    autocompleteActiveTrigger = '/';
    autocompleteItems = items;
    autocompleteSelectedIndex = noAutoHighlight ? -1 : 0;
    if (header) header.innerHTML = '<span>' + escapeHtml(headerText) + '</span><span class="autocomplete-hint">Esc로 닫기</span>';
    list.innerHTML = '';
    for (var i = 0; i < items.length; i++) {
        var item = items[i];
        var div = document.createElement('div');
        div.className = 'autocomplete-item' + (i === autocompleteSelectedIndex ? ' selected' : '');
        div.setAttribute('data-index', i);
        var icon = autocompleteIconFor(item.type);
        var drill = item._kind === 'category' ? '<span class="autocomplete-item-badge">›</span>' : '';
        var check = (item._kind === 'model-item' && item.model === currentSelectedModel)
            ? '<span class="autocomplete-item-badge">✓</span>' : '';
        div.innerHTML =
            '<span class="autocomplete-item-icon">' + icon + '</span>' +
            '<div class="autocomplete-item-text">' +
                '<div class="autocomplete-item-name">' + escapeHtml(item.name) + '</div>' +
                (item.desc ? '<div class="autocomplete-item-desc">' + escapeHtml(item.desc) + '</div>' : '') +
            '</div>' + drill + check;
        div.addEventListener('click', (function(idx) { return function() { selectAutocompleteItem(idx); }; })(i));
        div.addEventListener('mouseenter', (function(idx) { return function() { highlightAutocompleteItem(idx); }; })(i));
        list.appendChild(div);
    }
    popup.style.display = 'flex';
}

// §5-6 빈 카테고리: 선택 불가 "항목 없음" 표시.
function renderSlashEmpty(headerText) {
    var popup = document.getElementById('autocomplete-popup');
    var header = document.getElementById('autocomplete-header');
    var list = document.getElementById('autocomplete-list');
    if (!popup || !list) return;
    autocompleteActiveTrigger = '/';
    autocompleteItems = [];
    autocompleteSelectedIndex = -1;
    if (header) header.innerHTML = '<span>' + escapeHtml(headerText) + '</span><span class="autocomplete-hint">Esc로 닫기</span>';
    list.innerHTML = '<div class="autocomplete-empty">항목 없음</div>';
    popup.style.display = 'flex';
}

// 슬래시 항목/카테고리 선택 시 입력창을 직접 재구성. 1단계 → 팝업 유지 후 2단계 재오픈, 2단계 → 닫힘.
function insertSlashText(newValue, keepPopup) {
    var input = document.getElementById('chat-input');
    if (!input) return;
    input.value = newValue;
    var pos = newValue.length;
    try { input.setSelectionRange(pos, pos); } catch (e) {}
    input.focus();
    input.style.height = 'auto';
    input.style.height = Math.min(input.scrollHeight, 150) + 'px';
    updateChatInputHighlight();
    if (keepPopup) { handleSlashInput(newValue); }
    else { hideAutocompletePopup(); }
}

// DC-980: 제출 직전 2단계 재조립·검증. error 면 안내 후 null(전송 차단), 아니면 전송할 wire 반환.
function davisResolveSlashForSubmit(rawText) {
    if (typeof DavisSlash === 'undefined') return rawText;
    var res = DavisSlash.resolveSubmit(rawText, window.__davisSlashRegistry || []);
    if (res.action === 'error') { if (typeof showToast === 'function') showToast(res.message, 3500); return null; }
    return res.action === 'send' ? res.wire : rawText;
}

function showAutocompletePopup(trigger, itemsJson) {
    var popup = document.getElementById('autocomplete-popup');
    var header = document.getElementById('autocomplete-header');
    var list = document.getElementById('autocomplete-list');
    if (!popup || !list) return;

    autocompleteActiveTrigger = trigger || '';

    try {
        autocompleteItems = JSON.parse(itemsJson);
    } catch (e) {
        console.error('Failed to parse autocomplete items', e);
        return;
    }

    if (autocompleteItems.length === 0) {
        list.innerHTML = '<div class="autocomplete-empty">결과 없음</div>';
        header.innerHTML = trigger === '@' ? SVG.search + ' 파일 검색' : 'Skills / Commands';
        popup.style.display = 'flex';
        return;
    }

    // Set header with Esc hint
    var headerText = trigger === '@'
        ? SVG.search + ' 파일 검색 — ' + autocompleteItems.length + '개'
        : 'Skills / Commands';
    header.innerHTML = '<span>' + headerText + '</span><span class="autocomplete-hint">Esc로 닫기</span>';

    // Render items
    autocompleteSelectedIndex = 0;
    list.innerHTML = '';
    for (var i = 0; i < autocompleteItems.length; i++) {
        var item = autocompleteItems[i];
        var div = document.createElement('div');
        div.className = 'autocomplete-item' + (i === 0 ? ' selected' : '');
        div.setAttribute('data-index', i);

        var icon = SVG.file;
        if (item.type === 'DIRECTORY') icon = '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M2 3h4l2 2h6v8H2V3z"/></svg>';
        else if (item.type === 'COMMAND') icon = SVG.gear;
        else if (item.type === 'SKILL') icon = SVG.sparkle;
        else if (item.type === 'MCP') icon = SVG.plug;
        else if (item.type === 'AGENT') icon = SVG.person;

        var badge = '';
        if (item.type === 'DIRECTORY') badge = '<span class="autocomplete-item-badge">폴더</span>';

        div.innerHTML =
            '<span class="autocomplete-item-icon">' + icon + '</span>' +
            '<div class="autocomplete-item-text">' +
                '<div class="autocomplete-item-name">' + escapeHtml(item.name) + '</div>' +
                (item.desc ? '<div class="autocomplete-item-desc">' + escapeHtml(item.desc) + '</div>' : '') +
            '</div>' + badge;

        div.addEventListener('click', (function(idx) {
            return function() { selectAutocompleteItem(idx); };
        })(i));

        div.addEventListener('mouseenter', (function(idx) {
            return function() { highlightAutocompleteItem(idx); };
        })(i));

        list.appendChild(div);
    }

    popup.style.display = 'flex';
}

function hideAutocompletePopup() {
    var popup = document.getElementById('autocomplete-popup');
    if (popup) popup.style.display = 'none';
    autocompleteItems = [];
    autocompleteSelectedIndex = 0;
    autocompleteActiveTrigger = '';
}

function updateChatInputHighlight() {
    var input = document.getElementById('chat-input');
    var mirror = document.getElementById('chat-input-highlight');
    if (!input || !mirror) return;
    var text = input.value;
    if (lastSlashCmdToken && !text.startsWith(lastSlashCmdToken)) {
        lastSlashCmdToken = null;
    }
    if (lastSlashCmdToken && text.startsWith(lastSlashCmdToken)) {
        mirror.innerHTML = '<span class="slash-cmd">' + escapeHtml(lastSlashCmdToken) + '</span>' + escapeHtml(text.slice(lastSlashCmdToken.length));
    } else {
        // 직접 타이핑 시 2단계 세그먼트(`/네임스페이스 항목`)까지 강조(VSCode 일관).
        // early-return 금지 — 아래 미러 스크롤 동기화가 모든 경로에서 실행돼야 한다.
        var _seg2 = null;
        if (typeof DavisSlash !== 'undefined') {
            var _sp = DavisSlash.parseSlashInput(text);
            if (_sp.kind === 'item' || _sp.kind === 'prompt') {
                _seg2 = text.match(/^(\/\S+\s+\S+)([\s\S]*)$/) || text.match(/^(\/\S+\s*)([\s\S]*)$/);
            }
        }
        var match = _seg2 || text.match(/^(\/\S+)([\s\S]*)$/);
        if (match) {
            mirror.innerHTML = '<span class="slash-cmd">' + escapeHtml(match[1]) + '</span>' + escapeHtml(match[2]);
        } else {
            mirror.textContent = text;
        }
    }
    // DC-1193: #chat-input은 텍스트가 transparent이고 실제 렌더링은 이 미러 div가 담당한다.
    // 긴 텍스트 붙여넣기 등으로 input이 내부 스크롤되면 미러도 같이 스크롤해야
    // 화면에 보이는 영역이 실제 커서/스크롤 위치와 일치한다 — 안 하면 위쪽 내용만 고정 표시된다.
    mirror.scrollTop = input.scrollTop;
}

// DC-952: 입력창(chat-input) 비우기 표준 패턴 3단계를 한 번에 수행.
// 1) value='' 로 내용 제거, 2) style.height='auto' 로 textarea auto-resize 높이 리셋,
// 3) updateChatInputHighlight() 로 슬래시커맨드 하이라이트 미러(#chat-input-highlight) 동기화.
// 전송/리셋 지점(Enter/send-btn)에서 쓰는 패턴과 동일하며, Java 의 double-ESC 경로에서 호출한다.
function clearChatInput() {
    var input = document.getElementById('chat-input');
    if (!input) return;
    input.value = '';
    input.style.height = 'auto';
    updateChatInputHighlight();
}

// Track which trigger character (@, /) opened the autocomplete
var autocompleteActiveTrigger = '';

function moveAutocompleteSelection(direction) {
    if (autocompleteItems.length === 0) return;
    var oldIndex = autocompleteSelectedIndex;
    autocompleteSelectedIndex += direction;
    if (autocompleteSelectedIndex < 0) autocompleteSelectedIndex = autocompleteItems.length - 1;
    if (autocompleteSelectedIndex >= autocompleteItems.length) autocompleteSelectedIndex = 0;
    highlightAutocompleteItem(autocompleteSelectedIndex);
}

function highlightAutocompleteItem(index) {
    var list = document.getElementById('autocomplete-list');
    if (!list) return;
    var items = list.querySelectorAll('.autocomplete-item');
    for (var i = 0; i < items.length; i++) {
        items[i].classList.toggle('selected', i === index);
    }
    autocompleteSelectedIndex = index;
    // Scroll into view
    if (items[index]) {
        items[index].scrollIntoView({ block: 'nearest' });
    }
}

function confirmAutocompleteSelection() {
    if (autocompleteSelectedIndex >= 0 && autocompleteSelectedIndex < autocompleteItems.length) {
        var item = autocompleteItems[autocompleteSelectedIndex];
        // DC-980: '/' 2단계 항목은 JS 로컬에서 입력창 재구성(Java 왕복 없음).
        if (item && item._slash) {
            if (item._kind === 'category') {
                insertSlashText('/' + item.namespace + ' ', true);   // 1단계 → 후행 공백 삽입·팝업 유지→2단계
            } else if (item._kind === 'model-category') {
                // DC-1322: 'model' 카테고리 선택 → '/model ' 삽입 후 팝업 유지(모델 목록 단계로 재진입).
                insertSlashText('/model ', true);
            } else if (item._kind === 'model-item') {
                // DC-1322: 모델 항목 선택은 텍스트를 채우는 게 아니라 selectedModel 상태를 바꾸는
                // 것이므로, 입력창을 비우고 팝업을 닫는다(다른 슬래시 선택과 달리 Runtime 전송 없음).
                selectModel(item.model);
                var modelInput = document.getElementById('chat-input');
                if (modelInput) {
                    modelInput.value = '';
                    modelInput.style.height = 'auto';
                    updateChatInputHighlight();
                }
                hideAutocompletePopup();
            } else if (item._kind === 'toplevel') {
                // topLevel 커맨드(/loop 등) — 카테고리 재진입 없이 '/{name} ' 삽입 후 닫힘.
                // 제출 시 resolveSubmit 이 카테고리 미매칭으로 passthrough → Runtime 이 파싱.
                insertSlashText('/' + item.canonicalName + ' ', false);
            } else if (item._kind === 'mcp-tool') {
                // 도구 고정: '/mcp {server} {tool} ' 삽입 후 닫힘 → 제출 시 resolveMcpSubmit 이 도구로 라우팅.
                insertSlashText('/mcp ' + item.serverDisplay + ' ' + item.name + ' ', false);
            } else {
                // 2단계 항목 선택 → '/{ns} {display} ' 삽입.
                // DC-980: mcp 서버는 선택 즉시 도구 힌트 서브단계(§3)로 이어져야 하므로 keepPopup=true 로
                // 재평가(handleSlashInput → mcpToolStage)해 힌트를 바로 띄운다. 재평가 없이 닫으면
                // 사용자가 스페이스를 한 번 더 눌러야 힌트가 떠 발견성이 깨진다. 그 외 카테고리는 닫힘.
                var keepForMcpHint = (item.namespace === 'mcp');
                insertSlashText('/' + item.namespace + ' ' + item.name + ' ', keepForMcpHint);
            }
            return;
        }
        // '@' 파일/디렉토리 선택은 기존 Java 브리지 경로 유지.
        if (typeof davisAutocompleteSelect === 'function') {
            davisAutocompleteSelect(JSON.stringify(item));
        }
    }
    hideAutocompletePopup();
}

function selectAutocompleteItem(index) {
    autocompleteSelectedIndex = index;
    confirmAutocompleteSelection();
}

function isAutocompleteVisible() {
    var popup = document.getElementById('autocomplete-popup');
    return popup && popup.style.display !== 'none';
}

// ========== Model Badge Functions ==========

function updateModelBadge(modelName) {
    // Model badge removed — single model, no need to display
}

function removeEmptyAssistantMessage(messageElement) {
    if (!messageElement || messageElement.getAttribute('data-role') !== 'assistant') {
        return false;
    }

    var textBlocks = messageElement.querySelectorAll('.text-block');
    Array.prototype.slice.call(textBlocks).forEach(function(block) {
        var text = (block.textContent || '').replace(/\u200b/g, '').trim();
        if (!text && !block.querySelector('img, video, canvas, svg, pre, code, table')) {
            block.remove();
        }
    });

    var hasContent = messageElement.querySelector(
        '.text-block, .diff-engine-panel, .tool-container, .agent-task-container, .thinking-block, .turn-review-panel, .cc-interrupted-label'
    );
    var tazArea = findTazAreaForMessage(messageElement);
    if (hasContent || (tazArea && tazArea.querySelector('.taz-item'))) {
        messageElement.classList.remove('ai-message-empty');
        return false;
    }

    removeTazAreaForMessage(messageElement);
    var tokenRow = findTokenUsageForMessage(messageElement);
    if (tokenRow) tokenRow.remove();
    removeDavisingIndicator(messageElement);
    messageElement.remove();
    return true;
}

/* DC-XXX: rail 은 이제 per-node CSS ::before/::after 세그먼트(chatview.base.css)로만 그린다.
   과거 JS 단일 rail(--assistant-rail-height)은 폐기됐고 이 함수들은 no-op 으로 남긴다.
   (호출부가 스트리밍/토글 경로 곳곳에 있어 시그니처만 유지 — 실제 rail 계산/DOM 측정은 하지 않는다.) */
function scheduleAssistantRailRefresh(messageElement) {}

/** DC-XXX: 폐기된 JS rail 의 잔재 — no-op (위 scheduleAssistantRailRefresh 주석 참조). */
function refreshAssistantRailAfterTransition(expander, messageElement) {}

// 추론(reasoning) 블록 함수(appendThinkingChunk/closeOpenThinkingBlock/toggleThinkingBlock)는
// web/js/chatview.render.js 로 분리됨

// DC-1043 — 채팅 세션 제목 인라인 편집 (Cursor/claude.ai 표준: 제자리 편집).
// blur 저장과 Enter/Esc 키 처리가 겹쳐 중복 commit 되는 것을 막는 가드.
var subtitleEditClosing = false;

function startSubtitleEdit() {
    var wrap = document.getElementById('subtitle-wrap');
    var subtitleEl = document.getElementById('subtitle');
    var input = document.getElementById('subtitle-edit-input');
    if (!subtitleEl || !input) { return; }
    subtitleEditClosing = false;
    input.value = subtitleEl.textContent || '';
    if (wrap) { wrap.classList.add('editing'); }
    subtitleEl.style.display = 'none';
    input.style.display = '';
    // 입력 포커스 + 전체 선택
    setTimeout(function() { input.focus(); input.select(); }, 0);
}

function endSubtitleEdit() {
    var wrap = document.getElementById('subtitle-wrap');
    var subtitleEl = document.getElementById('subtitle');
    var input = document.getElementById('subtitle-edit-input');
    if (input) { input.style.display = 'none'; }
    if (subtitleEl) { subtitleEl.style.display = ''; }
    if (wrap) { wrap.classList.remove('editing'); }
}

function commitSubtitleEdit() {
    if (subtitleEditClosing) { return; }
    subtitleEditClosing = true;
    var subtitleEl = document.getElementById('subtitle');
    var input = document.getElementById('subtitle-edit-input');
    var title = input ? (input.value || '').trim() : '';
    var current = subtitleEl ? (subtitleEl.textContent || '') : '';
    if (title && title !== current) {
        // optimistic 헤더 갱신 — 런타임 chat_history_title echo 로 최종 확정됨
        if (subtitleEl) { subtitleEl.textContent = title; }
        if (typeof davisRenameChatSession === 'function') {
            davisRenameChatSession(title);
        }
    }
    endSubtitleEdit();
}

function cancelSubtitleEdit() {
    subtitleEditClosing = true;
    endSubtitleEdit();
}

// DC-1043 — `/rename 새 제목` 슬래시 커맨드: Runtime 전송 대신 현재 세션 제목 변경.
// 제목 인자가 없으면(`/rename` 단독) 입력을 유지(미전송)해 사용자가 이어서 입력하게 둔다.
// 처리했으면 true 반환(전송 차단), 아니면 false.
function handleRenameSlashCommand(text) {
    if (text !== '/rename' && text.indexOf('/rename ') !== 0) { return false; }
    var title = text.slice('/rename'.length).trim();
    if (title && typeof davisRenameChatSession === 'function') {
        var subtitleEl = document.getElementById('subtitle');
        if (subtitleEl) { subtitleEl.textContent = title; }
        davisRenameChatSession(title);
    }
    return true;
}

// Initialize
document.addEventListener('DOMContentLoaded', function() {
    // 뷰 재오픈 시 ProgressAdapter.completed 미발화 → Java init 폴백
    if (typeof davisNotifyBrowserReady === 'function') {
        try {
            davisNotifyBrowserReady();
        } catch (e) {
            console.warn('davisNotifyBrowserReady failed', e);
        }
    }
    syncHasTazAreaClasses();
    showWelcomeMessage();

    // ========== HTML Input Container Setup ==========
    var chatInput = document.getElementById('chat-input');
    if (chatInput) {
        // Auto-resize textarea + typing glow
        var typingGlowTimer = null;
        chatInput.addEventListener('input', function() {
            this.style.height = 'auto';
            this.style.height = Math.min(this.scrollHeight, 150) + 'px';

            // Typing glow effect
            var container = document.getElementById('input-container');
            if (container && this.value.trim().length > 0) {
                var mode = getCurrentMode();
                container.classList.add('typing-active');
                container.classList.remove('mode-edit-glow', 'mode-agent-glow', 'mode-auto-glow');
                if (mode.id === 'edit') container.classList.add('mode-edit-glow');
                else if (mode.id === 'agent') container.classList.add('mode-agent-glow');
                else if (mode.id === 'auto') container.classList.add('mode-auto-glow');
            }
            clearTimeout(typingGlowTimer);
            typingGlowTimer = setTimeout(function() {
                var c = document.getElementById('input-container');
                if (c) c.classList.remove('typing-active', 'mode-edit-glow', 'mode-agent-glow', 'mode-auto-glow');
            }, 1500);

            // DC-980: '/' 는 JS 로컬 2단계 처리, '@' 등은 Java(davisSyncInputText) 파일검색 경로 유지.
            if (this.value.charAt(0) === '/') {
                handleSlashInput(this.value);
            } else if (typeof davisSyncInputText === 'function') {
                davisSyncInputText(this.value);
            }

            updateChatInputHighlight();
        });

        // DC-1193: 내용 변경 없이 스크롤만 되는 경우(마우스 휠, 방향키 이동)도
        // 미러(#chat-input-highlight)가 따라가도록 별도 sync.
        chatInput.addEventListener('scroll', function() {
            var mirror = document.getElementById('chat-input-highlight');
            if (mirror) mirror.scrollTop = this.scrollTop;
        });

        // DC-947: 클립보드 이미지 붙여넣기 (Ctrl/Cmd+V) → base64|mimeType 를 Java(davisClipboardPaste)로 전달.
        chatInput.addEventListener('paste', function(e) {
            // 이미지 미지원 모델이면 이미지를 받지 않는다 (텍스트 붙여넣기는 기본 동작 그대로)
            if (_imageAttachBlockedReason) return;
            var clipboard = e.clipboardData || (e.originalEvent && e.originalEvent.clipboardData);
            if (!clipboard || !clipboard.items) return;
            var items = clipboard.items;
            for (var i = 0; i < items.length; i++) {
                if (items[i].type && items[i].type.indexOf('image') !== -1) {
                    e.preventDefault(); // 이미지일 때만 기본 텍스트 붙여넣기 차단
                    var blob = items[i].getAsFile();
                    if (!blob) return;
                    var reader = new FileReader();
                    reader.onload = function(ev) {
                        var dataUri = String(ev.target.result); // data:image/png;base64,XXXX
                        var comma = dataUri.indexOf(',');
                        if (comma < 0) return;
                        var header = dataUri.substring(0, comma);
                        var base64 = dataUri.substring(comma + 1);
                        var mimeMatch = header.match(/data:(.*?);/);
                        var mimeType = mimeMatch ? mimeMatch[1] : 'image/png';
                        if (typeof window.davisClipboardPaste === 'function') {
                            window.davisClipboardPaste(base64 + '|' + mimeType);
                        }
                    };
                    reader.readAsDataURL(blob);
                    return;
                }
            }
        });

        // DC-821: 우클릭 → "최근 메시지" 메뉴 (Java SWT 메뉴를 BrowserFunction으로 표시).
        // 전역 contextmenu 차단(disableBrowserRestrictions)으로 기본 메뉴는 막히고, 우리 메뉴만 뜬다.
        chatInput.addEventListener('contextmenu', function(e) {
            e.preventDefault();
            if (typeof davisShowRecentMessages === 'function') {
                davisShowRecentMessages();
            }
        });

        // IME 조합 상태 수동 추적 — ESC 조합 취소가 isComposing=false 로 내려오는
        // Windows IME 이벤트 순서(compositionend 가 keydown 보다 먼저 처리) 대응.
        chatInput.addEventListener('compositionstart', function() {
            __chatInputComposing = true;
        });
        chatInput.addEventListener('compositionend', function() {
            __chatInputComposing = false;
            __chatInputCompositionEndedAt = Date.now();
        });

        // Handle Enter to send, Shift+Enter for newline
        chatInput.addEventListener('keydown', function(e) {
            // DC-980 §5-8: IME(한/중/일) 조합 확정용 Enter/Tab 은 전송·선택을 오작동시키지 않게 무시.
            if ((e.isComposing || e.keyCode === 229) && (e.key === 'Enter' || e.key === 'Tab')) {
                return;
            }
            // Let autocomplete handle keys first
            if (isAutocompleteVisible()) {
                if (e.key === 'ArrowUp' || e.key === 'ArrowDown') {
                    e.preventDefault();
                    moveAutocompleteSelection(e.key === 'ArrowUp' ? -1 : 1);
                    return;
                }
                if (e.key === 'Enter' || e.key === 'Tab') {
                    // DC-980: mcp 도구 힌트 무선택(index<0) → Enter 는 소비하지 않고 전송 경로로(server-level).
                    // Tab 은 포커스 이동만 막고 무시(선택 없음).
                    if (autocompleteSelectedIndex < 0) {
                        if (e.key === 'Tab') { e.preventDefault(); return; }
                        // Enter: 아래 "Plain Enter = send" 블록으로 흐르도록 여기서 return 하지 않음.
                    } else {
                        e.preventDefault();
                        confirmAutocompleteSelection();
                        return;
                    }
                }
                if (e.key === 'Escape') {
                    e.preventDefault();
                    hideAutocompletePopup();
                    return;
                }
            }

            // DC-605: 모드 UI 미완성 — Tab 키 모드 전환 진입점 임시 비활성화.
            // 향후 모드 기능 완성 시 아래 블록을 복원.
            // if (e.key === 'Tab' && !e.shiftKey && !e.ctrlKey && !e.altKey) {
            //     if (!isAutocompleteVisible()) {
            //         e.preventDefault();
            //         cycleMode();
            //         return;
            //     }
            // }

            // DC-654: Shift+Tab → PermissionMode 순환 (default → plan → acceptEdits → default)
            if (e.key === 'Tab' && e.shiftKey && !e.ctrlKey && !e.altKey) {
                if (!isAutocompleteVisible()) {
                    e.preventDefault();
                    cyclePermissionMode();
                    return;
                }
            }

            // Plain Enter = send (with mode)
            if (e.key === 'Enter' && !e.shiftKey && !e.ctrlKey && !e.altKey) {
                e.preventDefault();
                var text = chatInput.value.trim();
                if (text) {
                    var mode = getCurrentMode();
                    // DC-980: 2단계 재조립·검증 먼저. error 면 입력 유지·전송 차단(§5).
                    var wire = davisResolveSlashForSubmit(text);
                    if (wire === null) { return; }
                    chatInput.value = '';
                    chatInput.style.height = 'auto';
                    updateChatInputHighlight();
                    hideAutocompletePopup();
                    // 응답 진행 중에는 로컬 인터셉트(/clear·/rename·/model)를 실행하지 않고
                    // wire 그대로 Java 큐로 넘긴다 — 인터셉트 판정은 flush 시점
                    // (davisDispatchQueuedWire)에 수행한다 (chat-input-queueing 스펙 §4).
                    if (!__davisProcessing) {
                        // DC-415: `/clear`(재조립 후 wire 기준) 단독 입력은 Runtime 전송 대신 새 채팅 흐름을 트리거.
                        if (wire === '/clear' && typeof davisClearChat === 'function') {
                            davisClearChat();
                            return;
                        }
                        // DC-1043: `/rename 새 제목` 은 Runtime 전송 대신 세션 제목 변경.
                        if (handleRenameSlashCommand(wire)) {
                            return;
                        }
                        // DC-1322: `/model[ 이름]` 은 Runtime 전송 대신 모델 선택 팝업/직접 전환으로 처리.
                        if (tryHandleModelSlashSubmit(wire)) {
                            return;
                        }
                    }
                    if (typeof davisHtmlSendMessage === 'function') {
                        davisHtmlSendMessage(wire, mode.id, currentSelectedModel);
                    }
                }
            }

            // Ctrl+L = clear chat
            if (e.key === 'l' && e.ctrlKey) {
                e.preventDefault();
                if (typeof davisClearChatKeepSession === 'function') {
                    davisClearChatKeepSession();
                }
            }

            // Escape = cancel stream
            // 소비 사다리: 자동완성 팝업(위에서 소비) > IME 조합 > 스트림 취소.
            // IME 조합(취소) ESC 는 스트림 취소로 흘리지 않는다 — Windows 한글 IME 는
            // compositionend 가 keydown 보다 먼저 처리돼 e.isComposing 이 false 로 내려오므로
            // 수동 추적 플래그 + keyCode 229 + 종료 직후 유예창(100ms)을 함께 판정한다.
            if (e.key === 'Escape' && !isAutocompleteVisible()) {
                if (isCompositionEscEvent(e)) {
                    return;
                }
                if (typeof davisCancelStream === 'function') {
                    davisCancelStream();
                }
            }

            // Ctrl+/ = shortcut help
            if (e.key === '/' && e.ctrlKey) {
                e.preventDefault();
                toggleShortcutPopup();
            }
        });


    }

    // Close autocomplete on outside click
    // 판정은 mousedown 시점에 한다. click 시점으로 두면 팝업 안에서 단계를 넘기는 선택
    // (카테고리 → 항목, mcp 서버 → 도구 힌트)에서 목록을 다시 그리며 클릭된 요소가 DOM 에서
    // 빠지고, 그 뒤 document 까지 버블링된 같은 이벤트에서 popup.contains(e.target) 가 false 가 돼
    // 바깥 클릭으로 오판한다. mousedown 시점에는 아직 재렌더 전이라 팝업 안이 정확히 판정된다.
    document.addEventListener('mousedown', function(e) {
        if (e.button !== 0) return;   // 좌클릭만 닫는다 — 우클릭·휠클릭은 click 이벤트가 없어 원래 닫지 않았다
        if (!isAutocompleteVisible()) return;
        var popup = document.getElementById('autocomplete-popup');
        var input = document.getElementById('chat-input');
        if (popup && !popup.contains(e.target) && e.target !== input) {
            hideAutocompletePopup();
        }
    });

    // Close autocomplete when trigger character is deleted
    if (chatInput) {
        chatInput.addEventListener('input', function() {
            if (isAutocompleteVisible() && autocompleteActiveTrigger) {
                var val = this.value;
                var cursorPos = this.selectionStart;
                var textBefore = val.substring(0, cursorPos);
                // Find the last occurrence of the trigger character before cursor
                var triggerIdx = textBefore.lastIndexOf(autocompleteActiveTrigger);
                if (triggerIdx === -1) {
                    hideAutocompletePopup();
                }
            }
        });
    }

    // Add event listener for send button
    var sendBtn = document.getElementById('send-btn');
    if (sendBtn) {
        sendBtn.onclick = function() {
            if (sendBtn.classList.contains('cancel-mode')) {
                console.debug('Send button clicked in cancel mode');
                if (typeof davisCancelStream === 'function') {
                    davisCancelStream();
                } else {
                    console.error('davisCancelStream function not available');
                }
                return;
            }
            var chatInput = document.getElementById('chat-input');
            if (chatInput) {
                var text = chatInput.value.trim();
                if (text && typeof davisHtmlSendMessage === 'function') {
                    var mode = getCurrentMode();
                    // DC-980: 2단계 재조립·검증 먼저. error 면 입력 유지·전송 차단(§5).
                    var wire = davisResolveSlashForSubmit(text);
                    if (wire === null) { return; }
                    chatInput.value = '';
                    chatInput.style.height = 'auto';
                    updateChatInputHighlight();
                    hideAutocompletePopup();
                    // DC-415: `/clear`(재조립 후 wire 기준) 단독 입력은 Runtime 전송 대신 새 채팅 흐름을 트리거.
                    if (wire === '/clear' && typeof davisClearChat === 'function') {
                        davisClearChat();
                        return;
                    }
                    // DC-1043: `/rename 새 제목` 은 Runtime 전송 대신 세션 제목 변경.
                    if (handleRenameSlashCommand(wire)) {
                        return;
                    }
                    // DC-1322: `/model[ 이름]` 은 Runtime 전송 대신 모델 선택 팝업/직접 전환으로 처리.
                    if (tryHandleModelSlashSubmit(wire)) {
                        return;
                    }
                    davisHtmlSendMessage(wire, mode.id, currentSelectedModel);
                }
            }
        };
    }

    // 채팅 내보내기 — 진입점 1개(헤더 버튼), 드롭다운에서 파일 저장/클립보드 복사 선택.
    // Markdown 생성은 Runtime, 저장/복사는 Java(davisExportChatSession)가 담당한다.
    var exportBtn = document.getElementById('export-btn');
    if (exportBtn) {
        exportBtn.disabled = true; // 초기: 내보낼 대화 없음
        exportBtn.onclick = function(e) {
            e.stopPropagation();
            if (!exportBtn.disabled) { toggleExportMenu(); }
        };
    }
    document.addEventListener('click', function(e) {
        var popup = document.getElementById('export-menu-popup');
        if (!popup || popup.style.display === 'none') return;
        var btn = document.getElementById('export-btn');
        if (!popup.contains(e.target) && !(btn && btn.contains(e.target))) { popup.style.display = 'none'; }
    });

    // DC-1929: 설정 새로고침 — 클릭 시 config_reload, 마우스 오버 시 config_status(반영 시점) 조회.
    var reloadConfigBtn = document.getElementById('reload-config-btn');
    if (reloadConfigBtn) {
        reloadConfigBtn.onclick = function(e) {
            e.stopPropagation();
            if (reloadConfigBtn.disabled) return;
            reloadConfigBtn.disabled = true;
            if (typeof davisReloadConfig === 'function') { davisReloadConfig(); }
            setTimeout(function() { reloadConfigBtn.disabled = false; }, 2000);
        };
        reloadConfigBtn.addEventListener('mouseenter', function() {
            if (typeof davisGetConfigStatus === 'function') { davisGetConfigStatus(); }
        });
        reloadConfigBtn.addEventListener('mouseleave', function() {
            var popup = document.getElementById('config-status-popup');
            if (popup) { popup.style.display = 'none'; }
        });
    }

    // Add event listener for history button
    var historyBtn = document.getElementById('history-btn');
    if (historyBtn) {
        historyBtn.onclick = function() {
            showHistoryPopup();
        };
    }

    // Add event listener for new chat button
    var newChatBtn = document.getElementById('new-chat-btn');
    if (newChatBtn) {
        newChatBtn.onclick = function() {
            clearChat();
            showWelcomeMessage();
            var subtitleElement = document.getElementById('subtitle');
            if (subtitleElement) {
                subtitleElement.textContent = '새 채팅';
            }
            davisClearChat(); // Call Java method to clear chat state
        };
    }

    // DC-1043 — 세션 제목 인라인 편집: 더블클릭/연필 버튼/우클릭으로 진입(Cursor/claude.ai 표준).
    // 전역 contextmenu 차단(disableBrowserRestrictions)으로 기본 메뉴는 막히고 우리 편집만 뜬다.
    var subtitleForRename = document.getElementById('subtitle');
    if (subtitleForRename) {
        subtitleForRename.title = '더블클릭하여 이름 변경';
        subtitleForRename.addEventListener('dblclick', function(e) {
            e.preventDefault();
            startSubtitleEdit();
        });
        subtitleForRename.addEventListener('contextmenu', function(e) {
            e.preventDefault();
            startSubtitleEdit();
        });
    }
    var subtitleEditBtn = document.getElementById('subtitle-edit-btn');
    if (subtitleEditBtn) {
        subtitleEditBtn.addEventListener('click', function(e) {
            e.preventDefault();
            startSubtitleEdit();
        });
    }
    var subtitleEditInput = document.getElementById('subtitle-edit-input');
    if (subtitleEditInput) {
        subtitleEditInput.addEventListener('keydown', function(e) {
            if (e.key === 'Enter') { e.preventDefault(); commitSubtitleEdit(); }
            else if (e.key === 'Escape') { e.preventDefault(); cancelSubtitleEdit(); }
        });
        subtitleEditInput.addEventListener('blur', function() { commitSubtitleEdit(); });
    }

    // Add event listener for new chat with keep session button
    var newChatKeepSessionBtn = document.getElementById('new-chat-keep-session-btn');
    if (newChatKeepSessionBtn) {
        newChatKeepSessionBtn.onclick = function() {
            davisClearChatKeepSession(); // Call Java method to clear chat but keep session
        };
    }

    // Add event listener for settings button (opens Eclipse DAVIS Code main Preferences)
    var settingsBtn = document.getElementById('settings-btn');
    if (settingsBtn) {
        settingsBtn.onclick = function() {
            if (typeof davisOpenPreferences === 'function') {
                davisOpenPreferences();
            } else {
                console.warn('davisOpenPreferences not available');
            }
        };
    }

    // Add event listener for image attach button
    var imageBtn = document.getElementById('image-btn');
    if (imageBtn) {
        imageBtn.onclick = function() {
            // 이미지 미지원 모델 — 비활성 (사유는 툴팁)
            if (_imageAttachBlockedReason) return;
            if (typeof davisAttachImage === 'function') {
                davisAttachImage();
            } else {
                console.warn('davisAttachImage not available');
            }
        };
    }

    // Add event listener for file button
    var fileBtn = document.getElementById('file-btn');
    if (fileBtn) {
        fileBtn.onclick = function() {
            showResourcePopup(); // Show web-based resource management popup
        };
    }

    // Add event listener for debug-dom button
    var debugDomBtn = document.getElementById('debug-dom-btn');
    if (debugDomBtn) {
        debugDomBtn.onclick = function() {
            debugPrintDomHtml();
        };
    }

    // 초기 파일 버튼 상태 설정 (실제 리소스 데이터로)
    try {
        var resourcesJson = getResourceList();
        if (resourcesJson && resourcesJson !== 'undefined') {
            currentResources = JSON.parse(resourcesJson) || [];
        } else {
            currentResources = [];
        }
        updateFileButtonState();
    } catch (error) {
        console.error('Failed to load initial resources for button state:', error);
        currentResources = [];
        updateFileButtonState();
    }

    // Add scroll event listener to detect user manual scrolling
    var content = document.getElementById('content');
    if (content) {
        var scrollDebounceTimer = null;
        var lastScrollTop = 0;

        // 스크롤 위치 체크 함수
        function checkScrollPosition() {
            // 사용자가 맨 아래로 스크롤했는지 확인
            if (isScrolledToBottom()) {
                // 맨 아래에 있으면 자동 스크롤 재개
                if (!autoScrollEnabled) {
                    autoScrollEnabled = true;
                    console.debug('Auto-scroll re-enabled (user scrolled to bottom)');
                }
            } else {
                // 맨 아래가 아니면 자동 스크롤 중지
                if (autoScrollEnabled) {
                    autoScrollEnabled = false;
                    console.debug('Auto-scroll disabled (user scrolled up)');
                }
            }
        }

        // scroll 이벤트: 모든 스크롤 방식 (휠, 스크롤바, 키보드 등)
        content.addEventListener('scroll', function() {
            // 프로그램에 의한 스크롤이면 무시
            if (programmaticScroll) {
                return;
            }

            var currentScrollTop = content.scrollTop;

            // 위로 스크롤 감지 (이전 위치보다 작으면 위로 스크롤)
            if (currentScrollTop < lastScrollTop) {
                // 위로 스크롤 중 - 자동 스크롤 즉시 중지
                if (autoScrollEnabled) {
                    autoScrollEnabled = false;
                    console.debug('Auto-scroll disabled immediately (scrolled up)');
                }
            }

            // 현재 위치 저장
            lastScrollTop = currentScrollTop;

            // 스크롤 중임을 표시
            userScrolling = true;

            // Debounce: 스크롤이 멈춘 후 150ms 후에 위치 재확인
            if (scrollDebounceTimer) {
                clearTimeout(scrollDebounceTimer);
            }

            scrollDebounceTimer = setTimeout(function() {
                userScrolling = false;
                checkScrollPosition();
            }, 150);
        });

        // wheel 이벤트: 마우스 휠 스크롤 즉시 감지
        content.addEventListener('wheel', function(e) {
            // 휠 방향 확인 (deltaY > 0: 아래로, deltaY < 0: 위로)
            if (e.deltaY < 0) {
                // 위로 스크롤 중 - 자동 스크롤 즉시 중지
                if (autoScrollEnabled) {
                    autoScrollEnabled = false;
                    console.debug('Auto-scroll disabled immediately (wheel up)');
                }
            }
            // 아래로 스크롤은 scroll 이벤트에서 처리 (debounce 적용)
        });

        console.debug('Scroll and wheel event listeners attached to content');
    }
});

// 리소스 관리 팝업 관련 전역 변수
var currentResources = [];

// Active editor 관련 전역 변수
var activeEditorEnabled = true; // 기본 on 상태
var currentEditorInfo = null; // { fileName, filePath, selectionStart, selectionEnd }

// 리소스 관리 팝업 함수들
function showResourcePopup() {
    document.getElementById('resourceOverlay').style.display = 'block';
    loadResources();
}

function closeResourcePopup() {
    //console.debug('=== closeResourcePopup function called ===');
    document.getElementById('resourceOverlay').style.display = 'none';
}

function closeDetailPopup() {
    document.getElementById('detailOverlay').style.display = 'none';
}

// 리소스 로드
function loadResources() {
    try {
        var resourcesJson = getResourceList();
        if (resourcesJson && resourcesJson !== 'undefined') {
            currentResources = JSON.parse(resourcesJson) || [];
        } else {
            currentResources = [];
        }
        renderResourceList();
    } catch (error) {
        console.error('Failed to load resources:', error);
        currentResources = [];
        renderResourceList();
    }
}

// 리소스 목록 렌더링
function renderResourceList() {
    var listContainer = document.getElementById('resourceList');
    var clearAllBtn = document.getElementById('clearAllBtn');

    if (clearAllBtn) {
        clearAllBtn.disabled = currentResources.length === 0;
    }

    // 파일 버튼 상태 업데이트
    updateFileButtonState();

    if (currentResources.length === 0) {
        if (listContainer) {
            listContainer.innerHTML = '<div class="empty-state">등록된 리소스가 없습니다.</div>';
        }
        return;
    }

    if (!listContainer) {
        console.error('listContainer is null!');
        return;
    }

    listContainer.innerHTML = currentResources.map(function(resource, index) {
        // 선택영역이 있는 경우 파일명에 추가 표시
        var displayName = escapeHtml(resource.name);
        var hasSelection = resource.selectionStart !== null && resource.selectionEnd !== null;
        var nameClass = hasSelection ? 'resource-name has-selection' : 'resource-name';

        if (hasSelection) {
            displayName += ':' + resource.selectionStart + ':' + resource.selectionEnd;
        }

        return '<div class="resource-item" onclick="showResourceDetail(' + index + ')">' +
            '<div class="resource-icon">' + (resource.type === 'FILE' ? SVG.file : '<svg width="14" height="14" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M2 3h4l2 2h6v8H2V3z"/></svg>') + '</div>' +
            '<div class="resource-info">' +
                '<div class="' + nameClass + '" title="' + escapeHtml(resource.name) + '">' + displayName + '</div>' +
            '</div>' +
            '<div class="resource-actions">' +
                '<button class="action-btn detail-btn" onclick="event.stopPropagation(); showResourceDetail(' + index + ')">상세</button>' +
                '<button class="action-btn delete-btn" onclick="event.stopPropagation(); deleteResource(' + index + ')">✕</button>' +
            '</div>' +
        '</div>';
    }).join('');
}

// 파일 버튼 상태 업데이트
function updateFileButtonState() {
    var fileBtn = document.getElementById('file-btn');
    if (fileBtn) {
        if (currentResources.length > 0) {
            fileBtn.classList.add('has-resources');
            fileBtn.disabled = false;
        } else {
            fileBtn.classList.remove('has-resources');
            fileBtn.disabled = false; // 리소스가 없어도 버튼은 활성화 (리소스 추가를 위해)
        }
    }
}

// 백엔드에서 호출되는 실시간 업데이트 함수들
function updateFileButtonStateFromBackend() {
    console.debug('updateFileButtonStateFromBackend called');
    try {
        var resourcesJson = getResourceList();
        if (resourcesJson && resourcesJson !== 'undefined') {
            currentResources = JSON.parse(resourcesJson) || [];
        } else {
            currentResources = [];
        }
        updateFileButtonState();
        console.debug('File button state updated from backend, resources count:', currentResources.length);
    } catch (error) {
        console.error('Failed to update file button state from backend:', error);
    }
}

function refreshResourcePopupIfOpen() {
    console.debug('refreshResourcePopupIfOpen called');
    var resourceOverlay = document.getElementById('resourceOverlay');
    if (resourceOverlay && resourceOverlay.style.display === 'block') {
        console.debug('Resource popup is open, refreshing...');
        loadResources();
    } else {
        console.debug('Resource popup is not open, skipping refresh');
    }
}

// 상세정보 표시
function showResourceDetail(index) {
    var resource = currentResources[index];
    if (!resource) return;

    var detailContent = document.getElementById('detailContent');

    var selectionInfo = '';
    if (resource.selectionStart !== null && resource.selectionEnd !== null) {
        var selectionLength = resource.selectionEnd - resource.selectionStart;
        selectionInfo = '<div class="detail-row">' +
            '<div class="detail-label">선택영역:</div>' +
            '<div class="detail-value">' + resource.selectionStart + '~' + resource.selectionEnd + ' (' + selectionLength + ')</div>' +
        '</div>';
        console.debug('Resource has selection:', resource.name, 'start:', resource.selectionStart, 'end:', resource.selectionEnd);
    } else {
        console.debug('Resource has no selection:', resource.name);
    }

    detailContent.innerHTML = '<div class="detail-row">' +
            '<div class="detail-label">타입:</div>' +
            '<div class="detail-value">' + (resource.type === 'FILE' ? '파일' : '폴더') + '</div>' +
        '</div>' +
        '<div class="detail-row">' +
            '<div class="detail-label">이름:</div>' +
            '<div class="detail-value">' + escapeHtml(resource.name) + '</div>' +
        '</div>' +
        '<div class="detail-row">' +
            '<div class="detail-label">프로젝트:</div>' +
            '<div class="detail-value">' + escapeHtml(resource.projectName || 'N/A') + '</div>' +
        '</div>' +
        '<div class="detail-row">' +
            '<div class="detail-label">상대 경로:</div>' +
            '<div class="detail-value">' + escapeHtml(resource.relativePath) + '</div>' +
        '</div>' +
        '<div class="detail-row">' +
            '<div class="detail-label">절대 경로:</div>' +
            '<div class="detail-value">' + escapeHtml(resource.absolutePath) + '</div>' +
        '</div>' +
        selectionInfo;

    document.getElementById('detailOverlay').style.display = 'block';
}

// 리소스 삭제
function deleteResource(index) {
    var resource = currentResources[index];
    if (!resource) return;

    //if (confirm('\'' + resource.name + '\' 리소스를 삭제하시겠습니까?')) {
        try {
            var resourceJson = JSON.stringify(resource);
            var success = removeResource(resourceJson);
            if (success) {
                // Backend will notify via onResourceRemoved callback
                // which calls refreshResourcePopupIfOpen() -> loadResources() -> renderResourceList()
                // DO NOT manipulate currentResources array directly to avoid index mismatch
                console.debug('Resource delete request sent to backend');
            } else {
                // DC-532: native alert → toast (테마 일관성)
                showToast('리소스 삭제에 실패했습니다.', 2500);
            }
        } catch (error) {
            console.error('Failed to delete resource:', error);
            showToast('리소스 삭제에 실패했습니다.', 2500);
        }
    //}
}

// 전체 삭제
// DC-532: native confirm/alert을 채팅뷰 테마와 일치하는 커스텀 모달/토스트로 교체.
function clearAllResources() {
    console.debug('=== clearAllResources function called ===');
    console.debug('currentResources.length:', currentResources.length);

    if (currentResources.length === 0) {
        console.debug('No resources to clear');
        showToast('삭제할 리소스가 없습니다.');
        return;
    }

    var count = currentResources.length;
    showConfirmModal({
        title: '컨텍스트 리소스 전체 삭제',
        message: '등록된 리소스 ' + count + '개를 모두 삭제하시겠습니까?',
        confirmText: '삭제',
        cancelText: '취소',
        danger: true
    }, function() {
        try {
            console.debug('User confirmed deletion, calling clearAllResourceList...');

            // DC-532 follow-up: 백엔드 호출을 먼저 수행. 성공 시 백엔드의
            // onResourcesCleared 콜백이 closeResourcePopup() 및 UI 갱신을 자체
            // 처리하므로 JS에서는 currentResources나 popup을 직접 조작하지 않는다.
            // (deleteResource와 동일 패턴 — 라인 3162 주석 참조)
            // 실패 시 UI를 그대로 두면 데이터-화면 불일치도 자동으로 회피된다.
            var success = clearAllResourceList();
            console.debug('clearAllResourceList result:', success);

            if (!success) {
                console.error('clearAllResourceList returned false');
                showToast('전체 삭제에 실패했습니다.', 2500);
                return;
            }
            console.debug('Resources cleared successfully — backend will refresh UI via onResourcesCleared');
        } catch (error) {
            console.error('Failed to clear all resources:', error);
            showToast('전체 삭제에 실패했습니다: ' + error.message, 2500);
        }
    });
}

// 오버레이 클릭시 팝업 닫기 이벤트 추가
document.addEventListener('DOMContentLoaded', function() {
    // 리소스 오버레이 클릭 이벤트 (bubble 팝업이므로 아무 곳이나 클릭하면 닫기)
    var resourceOverlay = document.getElementById('resourceOverlay');
    if (resourceOverlay) {
        resourceOverlay.addEventListener('click', function(e) {
            // 팝업 내부가 아닌 곳을 클릭했을 때만 닫기
            if (!e.target.closest('.resource-popup')) {
                closeResourcePopup();
            }
        });
    }

    // 상세정보 오버레이 클릭 이벤트
    var detailOverlay = document.getElementById('detailOverlay');
    if (detailOverlay) {
        detailOverlay.addEventListener('click', function(e) {
            if (e.target === this) {
                closeDetailPopup();
            }
        });
    }

    // ESC 키로 팝업 닫기
    document.addEventListener('keydown', function(e) {
        if (e.key === 'Escape') {
            if (document.getElementById('detailOverlay').style.display === 'block') {
                closeDetailPopup();
            } else if (document.getElementById('resourceOverlay').style.display === 'block') {
                closeResourcePopup();
            }
        }
    });
});

// Functions to handle selected-resource display
function updateSelectedResource(resourceName, resourcePath, selectionStart, selectionEnd) {
    var selectedResourceElement = document.getElementById('selected-resource');
    if (selectedResourceElement) {
        // 에디터 정보 저장
        currentEditorInfo = {
            fileName: resourceName,
            filePath: resourcePath,
            selectionStart: selectionStart,
            selectionEnd: selectionEnd
        };

        // 표시 텍스트 생성
        var displayText = resourceName;
        if (selectionStart !== undefined && selectionEnd !== undefined && selectionStart !== null && selectionEnd !== null) {
            displayText = resourceName + ':' + selectionStart + ':' + selectionEnd;
        }

        selectedResourceElement.textContent = displayText;
        selectedResourceElement.title = '클릭: 토글 (on/off) | 더블클릭: 리소스 목록에 추가 - ' + resourcePath;
        selectedResourceElement.classList.add('visible');

        // 토글 상태 반영
        if (activeEditorEnabled) {
            selectedResourceElement.classList.remove('disabled');
            selectedResourceElement.classList.add('enabled');
        } else {
            selectedResourceElement.classList.remove('enabled');
            selectedResourceElement.classList.add('disabled');
        }

        // Remove existing listeners if any
        selectedResourceElement.onclick = null;
        selectedResourceElement.ondblclick = null;

        var clickTimer = null;

        // Single click handler - toggle on/off
        selectedResourceElement.onclick = function() {
            if (clickTimer !== null) {
                // This is part of a double click, ignore single click
                return;
            }

            clickTimer = setTimeout(function() {
                toggleActiveEditor();
                clickTimer = null;
            }, 300); // 300ms delay to check for double click
        };

        // Double click handler - add to resource list
        // DC-527: 9d0544db("feat: SoC")에서 의도치 않게 주석 처리되어 더블클릭 동작이
        // 비활성화돼 있었음. tooltip은 "더블클릭: 리소스 목록에 추가"를 안내하므로
        // 주석을 해제해 원래 의도된 동작을 복원.
        selectedResourceElement.ondblclick = function() {
            if (clickTimer !== null) {
                clearTimeout(clickTimer);
                clickTimer = null;
            }
            addSelectedResourceToList(resourcePath);
        };

        console.debug('Updated selected resource display:', displayText, 'enabled:', activeEditorEnabled);
    }
}

function clearSelectedResource() {
    var selectedResourceElement = document.getElementById('selected-resource');
    if (selectedResourceElement) {
        selectedResourceElement.textContent = '';
        selectedResourceElement.title = '';
        selectedResourceElement.classList.remove('visible', 'enabled', 'disabled');
        selectedResourceElement.onclick = null;
        selectedResourceElement.ondblclick = null;

        // 상태 초기화 - activeEditorEnabled는 유지 (이전 토글 상태 보존)
        // activeEditorEnabled = true;  // 제거: 토글 상태를 항상 유지
        currentEditorInfo = null;

        console.debug('Cleared selected resource display (toggle state preserved)');
    }
}

function toggleActiveEditor() {
    activeEditorEnabled = !activeEditorEnabled;
    var selectedResourceElement = document.getElementById('selected-resource');

    if (selectedResourceElement) {
        if (activeEditorEnabled) {
            selectedResourceElement.classList.remove('disabled');
            selectedResourceElement.classList.add('enabled');
            console.debug('Active editor enabled');
        } else {
            selectedResourceElement.classList.remove('enabled');
            selectedResourceElement.classList.add('disabled');
            console.debug('Active editor disabled');
        }
    }
}


function addSelectedResourceToList(resourcePath) {
    // Call Java function to add resource to list
    if (typeof addResourceByPath === 'function') {
        addResourceByPath(resourcePath);
        console.debug('Adding resource to list:', resourcePath);

        // Show brief feedback
        var selectedResourceElement = document.getElementById('selected-resource');
        if (selectedResourceElement) {
            var originalText = selectedResourceElement.textContent;
            var originalTitle = selectedResourceElement.title;

            // Show added feedback
            selectedResourceElement.textContent = '✓ 추가됨';
            selectedResourceElement.style.color = '#10b981';

            setTimeout(function() {
                selectedResourceElement.textContent = originalText;
                selectedResourceElement.title = originalTitle;
                selectedResourceElement.style.color = '';
            }, 1000);
        }
    } else {
        console.error('addResourceByPath function not available');
    }
}

// Detect programming language from file path
function detectLanguageFromPath(path) {
    if (!path) return null;

    var extension = path.substring(path.lastIndexOf('.') + 1).toLowerCase();

    var languageMap = {
        'java': 'java',
        'js': 'javascript',
        'jsx': 'javascript',
        'ts': 'typescript',
        'tsx': 'typescript',
        'py': 'python',
        'rb': 'ruby',
        'php': 'php',
        'c': 'c',
        'cpp': 'cpp',
        'cc': 'cpp',
        'cxx': 'cpp',
        'h': 'cpp',
        'hpp': 'cpp',
        'cs': 'csharp',
        'go': 'go',
        'rs': 'rust',
        'swift': 'swift',
        'kt': 'kotlin',
        'scala': 'scala',
        'sh': 'bash',
        'bash': 'bash',
        'zsh': 'bash',
        'ps1': 'powershell',
        'sql': 'sql',
        'xml': 'xml',
        'html': 'html',
        'htm': 'html',
        'css': 'css',
        'scss': 'scss',
        'sass': 'sass',
        'less': 'less',
        'json': 'json',
        'yaml': 'yaml',
        'yml': 'yaml',
        'md': 'markdown',
        'markdown': 'markdown'
    };

    return languageMap[extension] || null;
}
















// ========== Tool Activity (Claude Code Plugin exact style) ==========
// All tools shown stacked with IN/OUT blocks. No hiding behind counters.
// ● ToolName description
//   IN  command/query
//   OUT result

var _toolRegistry = {};

/**
 * DC-2485: UTF-16 surrogate pair(이모지 등 BMP 밖 문자)를 반으로 쪼개지 않고 max 글자까지 자른다.
 *
 * str.substring(0, max) 는 code unit 단위로 잘라, 자르는 지점이 하필 surrogate pair 중간이면
 * high surrogate 만 남는다 — 그 반쪽은 유효한 UTF-8로 표현할 수 없어 렌더링 시 깨짐 문자(�)가 된다.
 */
function truncateUtf16Safe(str, max) {
    var cut = max;
    if (cut > 0 && cut < str.length) {
        var code = str.charCodeAt(cut - 1);
        if (code >= 0xD800 && code <= 0xDBFF) {
            cut -= 1;
        }
    }
    return str.substring(0, cut);
}

/**
 * Truncate text to max length
 */
function truncText(text, max) {
    if (!text) return '';
    var t = text.replace(/\n/g, ' ').trim();
    return t.length > max ? truncateUtf16Safe(t, max - 3) + '...' : t;
}

/**
 * Build tool description from query (Claude Code style inline summary)
 */
function filePathBasename(path) {
    var normalized = String(path).replace(/\\/g, '/').replace(/\/+$/, '');
    var slash = normalized.lastIndexOf('/');
    return slash >= 0 ? normalized.slice(slash + 1) : normalized;
}

// DC-822 도구 라벨/상세 생성기(buildToolDesc, buildToolInBlock)는 web/js/chatview.render.js 로 분리됨

/** VS Code parity: taz-area는 메인 turn rail(.chat-bubble.you) 밖, 버블 직후 형제로 둔다. */
function getMessageDomId(messageElement) {
    if (!messageElement) return '';
    var id = messageElement.getAttribute('data-message-id');
    if (id) return id;
    var elId = messageElement.id || '';
    return elId.indexOf('message-') === 0 ? elId.substring(8) : elId;
}

// DC-822 taz 판별 헬퍼(isTazAreaForMessage)는 web/js/chatview.render.js 로 분리됨

function findTokenUsageForMessage(messageElement) {
    if (!messageElement) return null;
    var domId = getMessageDomId(messageElement);
    var sibling = messageElement.nextElementSibling;
    while (sibling) {
        if (sibling.classList.contains('msg-token-usage') &&
            sibling.getAttribute('data-message-id') === domId) {
            return sibling;
        }
        if (sibling.classList.contains('chat-bubble')) {
            break;
        }
        sibling = sibling.nextElementSibling;
    }
    var legacy = messageElement.querySelector(':scope > .msg-token-usage');
    if (legacy) {
        return placeTokenUsageAfterBubble(messageElement, legacy);
    }
    return null;
}

/** VS Code parity: token row는 버블 밖, taz-area 바로 앞 */
function placeTokenUsageAfterBubble(messageElement, tokenRow) {
    if (!messageElement || !tokenRow) return tokenRow;
    tokenRow.setAttribute('data-message-id', getMessageDomId(messageElement));

    var parent = messageElement.parentNode;
    if (!parent) return tokenRow;

    if (tokenRow.parentNode === messageElement) {
        messageElement.removeChild(tokenRow);
    } else if (tokenRow.parentNode && tokenRow.parentNode !== parent) {
        tokenRow.parentNode.removeChild(tokenRow);
    }

    var insertBefore = null;
    var sibling = messageElement.nextElementSibling;
    while (sibling) {
        if (sibling.classList.contains('taz-area') &&
            isTazAreaForMessage(sibling, messageElement)) {
            insertBefore = sibling;
            break;
        }
        if (sibling.classList.contains('chat-bubble')) {
            break;
        }
        sibling = sibling.nextElementSibling;
    }

    if (tokenRow.parentNode !== parent || tokenRow.nextElementSibling !== insertBefore) {
        parent.insertBefore(tokenRow, insertBefore);
    }
    return tokenRow;
}

// DC-822 도구(taz) 그룹/마커/카운터 함수들은 web/js/chatview.render.js 로 분리됨
// (findTazAreaForMessage~collapseOpenTazGroups, addInlineToolStart, updateInlineToolResult 등)

function finalizeMessageStreamingUi(messageId) {
    onResponseComplete(messageId);
    if (!isHilUiOpen()) {
        if (typeof window.davisSetMode === 'function') {
            window.davisSetMode('idle');
        }
        if (typeof window.davisSetHint === 'function') {
            window.davisSetHint(null);
        }
        if (window.__davisHilActive) {
            window.__davisHilActive = false;
            __davisModeBeforeHil = null;
        }
    } else {
        // HIL 카드가 열려 있어 idle 을 건너뛴 터미널 종료 — "보류 idle"로 기록한다.
        // 다른 턴(세션 루프 종료 요약 등)이 카드 대기 중에 끝나는 경우, 카드가 닫힐 때
        // 재개 스트림이 없으면 davisHilLeave 가 이 보류분을 적용해야 인디케이터가
        // 꺼진다 (없으면 idle 을 다시 보낼 주체가 없어 스피너가 영구 잔존).
        window.__davisPendingIdleAfterHil = true;
    }
}

// ========== Message Streaming Indicator ==========

/**
 * Hide streaming indicator and briefly show completion badge
 */
function hideMessageStreamingIndicator(messageId) {
    var messageElement = document.getElementById('message-' + resolveBubbleMessageId(messageId)) || document.getElementById(messageId);
    if (!messageElement) return;

    // Remove all thinking/loading indicators
    removeDavisingIndicator(messageElement);

    moveCurrentToolToExpanded(messageElement);
    removeEmptyAssistantMessage(messageElement);
}

/**
 * Called from Java side when the full response is complete
 */
function onResponseComplete(messageId) {
    hideMessageStreamingIndicator(messageId);
    // 모든 툴 영역의 경과 시간 고정 (이후 카운터 토글 시 값 변동 없음)
    freezeTazCountersForMessage(messageId);

    var messageElement = document.getElementById('message-' + resolveBubbleMessageId(messageId)) || document.getElementById(messageId);
    if (messageElement) {
        // min-height 래칫 해제 — 스트리밍 종료 후 자연 높이로 복귀
        var wrappers = messageElement.querySelectorAll('.cc-assistant-message[data-seg]');
        Array.prototype.forEach.call(wrappers, function(w) { w.style.minHeight = ''; });

        // 스트리밍 중 skip했던 구문강조를 종료 후 일괄 적용
        if (typeof hljs !== 'undefined') {
            var codeEls = messageElement.querySelectorAll('pre code:not(.highlighted)');
            Array.prototype.forEach.call(codeEls, function(codeEl) {
                try { hljs.highlightBlock(codeEl); codeEl.classList.add('highlighted'); }
                catch(e) { codeEl.classList.add('highlighted'); }
            });
        }

        // 스트리밍 종료 후 (__davisStreamActive=false 상태) Run 버튼 보강
        // addCodeActionButtons 는 스트리밍 중에는 showRunActions=false 로 Run 버튼을 생략하므로
        // 스트림이 끝난 뒤 셸 코드 블록에 Run 버튼을 추가한다.
        var preEls = messageElement.querySelectorAll('pre');
        Array.prototype.forEach.call(preEls, function(pre) {
            if (pre.classList.contains('code-diff-code')) return;
            var language = typeof extractLanguageFromCodeBlockForActions === 'function'
                ? extractLanguageFromCodeBlockForActions(pre) : '';
            if (!isShellCodeBlockLanguage(language)) return;
            var existing = pre.parentNode && pre.parentNode.querySelector
                ? pre.parentNode.querySelector('.codeBlockButtons')
                : pre.querySelector('.codeBlockButtons');
            if (existing && existing.querySelector('button[data-action="run-terminal"]')) return; // 이미 있음
            if (existing) {
                // Copy만 있는 codeBlockButtons에 Run 버튼을 앞에 추가
                var runDisabled = currentPermissionMode === 'plan';
                var disabledTooltip = 'Plan 모드에서는 명령 실행을 사용할 수 없습니다.';
                existing.insertBefore(
                    createCodeActionButton('Run & Send to AI',
                        runDisabled ? disabledTooltip : 'Runtime run_command로 실행하고 결과를 AI에 전달합니다.',
                        runDisabled,
                        function() { runCodeBlockCommand(pre, 'tool'); },
                        'run-send',
                        CODE_ACTION_ICONS.ai,
                        'Run &amp; Send to AI'),
                    existing.firstChild
                );
                existing.insertBefore(
                    createCodeActionButton('Run in Terminal',
                        runDisabled ? disabledTooltip : '터미널에 명령을 입력합니다. 실행은 Enter로 직접 합니다.',
                        runDisabled,
                        function() { runCodeBlockCommand(pre, 'terminal'); },
                        'run-terminal',
                        CODE_ACTION_ICONS.terminal,
                        'Run'),
                    existing.firstChild
                );
            } else {
                // 버튼 자체가 없으면 새로 추가
                addCodeActionButtons(pre);
            }
        });
    }

    // falling edge 재스크롤 — 강조 재렌더로 높이 증가 후 마지막 줄 잘림 방지
    // 2 RAF: React commit + 브라우저 레이아웃 후
    var content = document.getElementById('content');
    if (content && autoScrollEnabled) {
        requestAnimationFrame(function() {
            requestAnimationFrame(function() {
                if (autoScrollEnabled) {
                    _smoothScrollTarget = content.scrollHeight;
                    _startSmoothScrollLoop(content);
                }
            });
        });
    }
}

/**
 * DC-822 E: 취소 완료 후 턴 말미에 interrupted 라벨을 한 번 추가.
 * 히스토리 재생 종료 시에도 호출되어 UI 상태를 idle로 복원한다.
 */
function markStreamInterrupted(messageId) {
    var container = getTurnContainer(messageId);
    if (!container) {
        // DC-952: 요청 전송 후 STREAM_START 도착 전(pending) 구간에 취소한 경우 assistant 버블이
        // 아직 없다. 빈 assistant 버블을 만들어 거기에 interrupted 라벨을 붙인다.
        // (messageId = '{reqId}_ai'. removeEmptyAssistantMessage는 cc-interrupted-label을
        //  content로 인정하므로 이 빈 버블이 정리 단계에서 지워지지 않는다.)
        if (typeof appendMessage === 'function' && /_ai$/.test(messageId || '')) {
            appendMessage(messageId, 'assistant');
            container = getTurnContainer(messageId);
        }
    }
    if (!container) return;
    if (!container.querySelector('.cc-interrupted-label')) {
        var label = document.createElement('div');
        label.className = 'cc-interrupted-label cc-turn-interrupted-label';
        label.textContent = 'interrupted';
        container.appendChild(label);
    }
    // DC-823 §8: 인터럽트 마킹 + 경과시간 동결(라이브: now-startedAt, 히스토리: 미표시). ticker 정지.
    container.setAttribute('data-turn-interrupted', '1');
    if (typeof stopTurnTicker === 'function') stopTurnTicker(container);
    if (typeof freezeTurnDuration === 'function') freezeTurnDuration(container);
    // 히스토리 재생 후 UI가 "요청중" 상태로 굳는 것을 방지
    cancelRunningTools(messageId);
    if (typeof window.davisOnStreamEnd === 'function') {
        window.davisOnStreamEnd(messageId);
    }
    // DC-823 §8: 멈춘 자리 그대로 턴 확정(reply 추출 안 함, 노드 1개/2개+ 규칙, 도착순 보존).
    if (typeof finalizeTurn === 'function') {
        finalizeTurn(messageId);
    }
}

/**
 * Freeze TAZ counter elapsed time at this moment for all tool areas in the given message.
 * Called when response streaming is fully complete to lock the counter display.
 */
function freezeTazCountersForMessage(messageId) {
    var messageElement = document.getElementById('message-' + resolveBubbleMessageId(messageId)) || document.getElementById(messageId);
    if (!messageElement) return;
    // DC-822: 한 턴에 도구 그룹이 여러 개일 수 있으므로 전부 고정.
    var groups = getAllTazGroups(messageElement);
    var now = Date.now();
    groups.forEach(function (toolArea) {
        if (!toolArea.getAttribute('data-end-time')) {
            toolArea.setAttribute('data-end-time', String(now));
        }
        // DC-822: 턴 종료 → 남은 도구 그룹을 닫는다(다중이면 접힘, 단일이면 그대로).
        collapseTazGroup(toolArea);
    });
    syncHasTazAreaClasses();
}

// Track current streaming message ID for cancel/complete
var _currentStreamingMessageId = null;


// ===== 응답 중 입력 큐잉 + ESC 중단 =====
// 동작 스펙: vscode 레포 docs/convention-guides/chat-input-queueing/README.md.
// 큐 상태의 정본은 Java(ChatContentView) — 여기는 표시(칩)·flush 시점 슬래시 인터셉트·
// processing 플래그 미러만 담당한다.

/** 응답 처리 중 여부 — Java davisSetProcessing 호출로 동기화. Enter 로컬 인터셉트 게이트. */
var __davisProcessing = false;
/** IME 조합 수동 추적 (ESC 조합 취소 판정용) */
var __chatInputComposing = false;
var __chatInputCompositionEndedAt = 0;
/** 조합 종료 직후 도착하는 ESC keydown 을 조합 취소로 간주하는 유예창(ms) */
var COMPOSITION_END_GRACE_MS = 100;

/**
 * ESC keydown 이 IME 조합(취소) 관련 이벤트인지 판정 — 4중 방어.
 * Windows 한글 IME 는 ESC 조합 취소 시 compositionend 가 keydown 보다 먼저 처리되어
 * isComposing=false 로 내려온다. 이 이벤트가 스트림 취소로 새면 조합만 취소하려던
 * 사용자의 응답이 끊긴다.
 */
function isCompositionEscEvent(e) {
    if (e.isComposing || __chatInputComposing) return true;
    if (e.keyCode === 229) return true;
    return (Date.now() - __chatInputCompositionEndedAt) < COMPOSITION_END_GRACE_MS;
}

/**
 * Java SWT KeyListener(ESC 처리, handleEscapeKey)용 조합 상태 질의.
 * SWT Browser 는 ESC keydown 을 HTML JS 로 넘기지 않아 실제 ESC 취소는 Java 경로로 온다 —
 * Java 는 keydown 이벤트 객체가 없으므로 추적 플래그 + 유예창만으로 판정한다.
 */
function davisIsImeComposingRecently() {
    if (__chatInputComposing) return true;
    return (Date.now() - __chatInputCompositionEndedAt) < COMPOSITION_END_GRACE_MS;
}

/**
 * Java 가 처리 시작/종료 시 호출 — 플래그 + placeholder 안내 동기화.
 * midTurn: 런타임이 턴 도중 입력을 받는가(ADR-071) — 받으면 Enter 입력이 진행 중인 응답에 반영된다.
 */
function davisSetProcessing(on, midTurn) {
    __davisProcessing = !!on;
    var input = document.getElementById('chat-input');
    if (input) {
        if (__davisProcessing) {
            input.setAttribute('data-prev-placeholder', input.getAttribute('placeholder') || '');
            input.setAttribute('placeholder', midTurn
                ? 'Enter 로 보내면 진행 중인 응답에 반영됩니다 · ESC: 중단'
                : 'Enter 로 보내면 응답이 끝난 뒤 보냅니다 · ESC: 중단');
        } else {
            var prev = input.getAttribute('data-prev-placeholder');
            if (prev !== null && prev !== '') input.setAttribute('placeholder', prev);
        }
    }
}

/**
 * 큐 칩 렌더 — Java renderQueuedChipsInBrowser 가 [{id, text, delivered, sent}] 로 호출.
 * sent=true(즉시 전송됨)는 서버 큐에서 뺄 수 없으므로 ✕ 를 숨긴다.
 * delivered=true 는 Runtime 이 턴 도중 입력으로 접수(ack queued:true)해 반영을 기다리는 항목이다.
 * ✕ 클릭 → davisRemoveQueuedMessage(id) (Java BrowserFunction).
 */
function renderQueuedChips(items) {
    var area = document.getElementById('queued-msg-area');
    if (!area) return;
    if (!items || items.length === 0) {
        area.innerHTML = '';
        area.style.display = 'none';
        return;
    }
    var html = '';
    for (var i = 0; i < items.length; i++) {
        var it = items[i];
        html += '<div class="queued-msg-chip" title="' + escapeHtml(it.text) + '">' +
            '<span class="queued-msg-chip-icon"><svg width="11" height="11" viewBox="0 0 16 16" fill="currentColor"><path d="M8 3.5a.5.5 0 0 0-1 0V9a.5.5 0 0 0 .252.434l3.5 2a.5.5 0 0 0 .496-.868L8 8.71V3.5z"/><path d="M8 16A8 8 0 1 0 8 0a8 8 0 0 0 0 16zm7-8A7 7 0 1 1 1 8a7 7 0 0 1 14 0z"/></svg></span>' +
            '<span class="queued-msg-chip-text">' + escapeHtml(it.text) + '</span>' +
            (it.delivered ? '<span class="queued-msg-chip-state">전달됨(반영 대기)</span>' : '') +
            (it.sent ? '' : '<span class="queued-msg-chip-remove" title="큐에서 제거" onclick="if (typeof davisRemoveQueuedMessage === \'function\') davisRemoveQueuedMessage(' + it.id + ');">&times;</span>') +
            '</div>';
    }
    // 즉시 보내지 못한 항목(슬래시 명령·거부·구버전 런타임)이 있으면 턴이 끝난 뒤 보낸다
    var waitsForTurnEnd = items.some(function(it) { return !it.sent; });
    html += '<div class="queued-msg-hint">' + (waitsForTurnEnd ? '응답 완료 후 자동 전송' : '진행 중인 응답에 반영') + '</div>';
    area.innerHTML = html;
    area.style.display = 'flex';
}

// ===== 세션 루프 패널 (ADR-039) =====
// 현재 대화의 활성 루프 카드(상태·반복 카운트·다음 실행 카운트다운·지시 요약·중지) +
// 다른 대화 활성 루프 수 한 줄. 데이터는 Java LoopStatusBroker push (davisUpdateLoopPanel).
var loopPanelState = { chatId: '', loops: [] };
var loopPanelTimer = null;
var LOOP_ENDED_STATES = { completed: true, cancelled: true, stopped: true };
var LOOP_STATE_LABEL = { running: '실행 중', waiting: '대기 중' };

function isLoopActive(loop) {
    return !LOOP_ENDED_STATES[String(loop && loop.state)];
}

// ===== 백그라운드 작업 패널 데이터 모델 =====
// 패널은 타입 구분 작업 리스트(BackgroundTask)를 소비한다 (vscode shared/backgroundTasks.ts 동일 계약).
// 세션 루프({type:'loop'})와 백그라운드 잡({type:'job'}, 공통 모듈 AxgenticJobs.jobToBackgroundTask)이
// 같은 리스트에 놓인다. Java 측은 raw LoopInfo 리스트 / kind=job envelope 원문을 push 하고
// 매핑·리듀스는 webview 가 담당한다.
function loopToBackgroundTask(loop) {
    return {
        type: 'loop',
        id: String(loop.loopId),
        chatId: String(loop.chatId),
        active: isLoopActive(loop),
        loop: loop
    };
}

/** 다음 실행까지 남은 시간 표기 — Runtime 이 push 한 nextRunAt(ISO) 기준 로컬 계산. */
function formatLoopRemaining(nextRunAt, nowMs) {
    if (!nextRunAt) return null;
    var at = new Date(nextRunAt).getTime();
    if (isNaN(at)) return null;
    var diffSec = Math.ceil((at - nowMs) / 1000);
    if (diffSec <= 0) return '곧 실행';
    if (diffSec >= 60) return Math.floor(diffSec / 60) + '분 ' + (diffSec % 60) + '초 후';
    return diffSec + '초 후';
}

// ===== 백그라운드 잡 store — 공통 모듈 리듀서(AxgenticJobs.applyJobEnvelope)가 정본 =====
// job_status 스냅샷 upsert(종결 sticky)·job_list 통째 교체·재접속 catch-up 을 한 곳에서 처리한다.
// IIFE 는 ChatViewHtmlLoader 가 chatview.js 앞에 인라인한다. 미로드(로더 결함)면 잡 패널만
// 비활성 — 루프 패널은 영향 없음.
var jobPanelStore = (window.AxgenticJobs && window.AxgenticJobs.EMPTY_JOB_STORE) || { jobs: [] };
// 최근 끝난 잡 카드 (DC-2520) — 접힘 상태(배지·제목 클릭)와 [닫기] 처리한 잡 id.
// 카드 TTL(60초) 만료가 store 의 sticky 종결을 가려 내므로 추가 정리 로직은 필요 없다.
var jobPanelFinishedExpanded = {};
var jobPanelDismissedJobs = {};

/** Java → JS 진입점 — kind=job envelope {kind, action, replyTo, data} JSON 원문. */
function davisHandleJobMessage(json) {
    if (!window.AxgenticJobs) return;
    try {
        var env = JSON.parse(json);
        var next = window.AxgenticJobs.applyJobEnvelope(jobPanelStore, env);
        if (next === jobPanelStore) return; // 무관 envelope·거부 응답 — 리렌더 불필요
        jobPanelStore = next;
        renderLoopPanel();
    } catch (e) {
        console.error('davisHandleJobMessage failed', e);
    }
}

/** Java → JS — 대화 전환 시 잡 카드 필터 기준(chatId)만 갱신. 목록은 유지한다. */
function davisSetJobPanelChat(chatId) {
    var next = String(chatId == null ? '' : chatId);
    if (next === loopPanelState.chatId) return;
    loopPanelState.chatId = next;
    renderLoopPanel();
}

/** Java → JS 진입점 — payload = {chatId, loops:[LoopInfo...]} JSON. */
function davisUpdateLoopPanel(json) {
    try {
        var p = JSON.parse(json) || {};
        loopPanelState = {
            chatId: String(p.chatId == null ? '' : p.chatId),
            loops: Array.isArray(p.loops) ? p.loops : []
        };
        renderLoopPanel();
    } catch (e) {
        console.error('davisUpdateLoopPanel parse failed', e);
    }
}

/** 루프 작업 카드 HTML — task.type === 'loop' 분기 전용. */
function buildLoopTaskCardHtml(loop, nowMs) {
    var stateLabel = LOOP_STATE_LABEL[loop.state] || String(loop.state);
    var remaining = loop.state === 'waiting' ? formatLoopRemaining(loop.nextRunAt, nowMs) : null;
    var maxIterations = loop.limits && loop.limits.maxIterations;
    var intervalNote = (loop.pacing === 'interval' && loop.intervalSec) ? loop.intervalSec + '초 간격' : '';
    // 대기 중엔 간격 대신 남은 시간 카운트다운 — 간격은 hover 로 확인
    var meta = '반복 ' + (loop.iteration || 0) + (maxIterations ? '/' + maxIterations : '');
    if (remaining) meta += ' · 다음 실행 ' + remaining;
    else if (intervalNote) meta += ' · ' + intervalNote;
    meta += ' ·';
    // 제목은 사용자 원문(sourceLabel) 우선 — prompt 는 모델이 변환한 실행
    // 지시문이라 사용자가 요청한 문장과 다를 수 있다. hover 로 실행 프롬프트 확인
    var title = loop.sourceLabel || loop.prompt || '';
    return '<div class="loop-panel-card">' +
        '<span class="loop-panel-state loop-panel-state-' + escapeHtml(String(loop.state)) + '" title="루프 ' + escapeHtml(String(loop.loopId)) + '">' + escapeHtml(stateLabel) + '</span>' +
        '<span class="loop-panel-meta" title="' + escapeHtml(intervalNote) + '">' + escapeHtml(meta) + '</span>' +
        '<span class="loop-panel-prompt" title="' + escapeHtml(String(loop.prompt || '')) + '">' + escapeHtml(String(title)) + '</span>' +
        // 큐 칩(davisRemoveQueuedMessage)과 동일한 inline onclick 패턴 — 카운트다운
        // 1초 재렌더(innerHTML 교체)로 addEventListener 바인딩이 유실/분리될 수 있어
        // 렌더 산출물에 핸들러를 내장한다
        '<button type="button" class="loop-panel-cancel" title="루프 취소" data-loop-id="' + escapeHtml(String(loop.loopId)) + '" onclick="davisLoopCancelClick(this)">중지</button>' +
        '</div>';
}

/** 출력 끝부분을 펼친 잡 id — 1초 재렌더(innerHTML 교체)를 넘어 펼침 상태를 유지한다. */
var jobOutputExpanded = {};

/**
 * 잡 작업 카드 HTML — task.type === 'job' 분기 전용. 표시값은 공통 뷰모델만 쓴다.
 * outputTail 이 있으면 [출력] 으로 마지막 줄들을 펼치고(기본 접힘), outputPath 가 있으면
 * [출력 열기] 로 편집기에서 연다. 값이 없는 구버전 런타임 잡은 두 버튼을 그리지 않는다.
 */
function buildJobTaskCardHtml(job, nowMs, outputExpanded) {
    var TAIL_LINES = 15;
    var m = window.AxgenticJobs.buildJobCardModel(job, nowMs);
    var hasTail = typeof m.outputTail === 'string' && m.outputTail.trim() !== '';
    var tailHtml = '';
    if (hasTail && outputExpanded) {
        var lines = m.outputTail.replace(/\s+$/, '').split(/\r?\n/).slice(-TAIL_LINES);
        tailHtml = '<pre class="job-output-tail">' + escapeHtml(lines.join('\n')) + '</pre>';
    }
    // 경과 · 출력 크기 (· 종결 결과 · 알림 조건). 끝의 · 는 제목과의 구분점 — loop 카드와 동일 표기
    var meta = [m.elapsedText, m.outputText, m.resultText, m.notifyText].filter(Boolean).join(' · ');
    if (meta) meta += ' ·';
    return '<div class="loop-panel-card loop-panel-card-job">' +
        '<span class="loop-panel-state ' + escapeHtml(m.stateClass) + '" title="잡 ' + escapeHtml(m.jobId) + '">' + escapeHtml(m.stateLabel) + '</span>' +
        '<span class="loop-panel-meta" title="' + escapeHtml(m.cwd) + '">' + escapeHtml(meta) + '</span>' +
        // 제목은 명령 첫 줄(60자 상한) — 전문은 hover 로 확인
        '<span class="loop-panel-prompt" title="' + escapeHtml(m.command) + '">' + escapeHtml(m.title) + '</span>' +
        // 루프 카드와 같은 inline onclick 패턴 — 1초 재렌더(innerHTML 교체)로 리스너가 유실되므로
        (hasTail
            ? '<button type="button" class="loop-panel-action job-output-toggle" aria-expanded="' + (outputExpanded ? 'true' : 'false') + '" title="출력 마지막 줄 보기" data-job-id="' + escapeHtml(m.jobId) + '" onclick="davisJobOutputToggleClick(this)">출력 ' + (outputExpanded ? '▾' : '▸') + '</button>'
            : '') +
        (m.outputPath
            ? '<button type="button" class="loop-panel-action job-output-open" title="' + escapeHtml(m.outputPath) + '" data-job-id="' + escapeHtml(m.jobId) + '" onclick="davisJobOutputOpenClick(this)">출력 열기</button>'
            : '') +
        (m.canCancel
            ? '<button type="button" class="loop-panel-cancel" title="잡 중지" data-job-id="' + escapeHtml(m.jobId) + '" onclick="davisJobCancelClick(this)">중지</button>'
            : '') +
        tailHtml +
        '</div>';
}

/** 잡 카드 [출력] 클릭 — 펼침 상태를 뒤집고 다시 그린다. */
function davisJobOutputToggleClick(btn) {
    var jobId = btn ? btn.getAttribute('data-job-id') : null;
    if (!jobId) return;
    jobOutputExpanded[jobId] = !jobOutputExpanded[jobId];
    renderLoopPanel();
}

/** 잡 카드 [출력 열기] 클릭 — 경로는 store 의 런타임 값만 넘기고 Java 가 범위를 검사한 뒤 연다. */
function davisJobOutputOpenClick(btn) {
    var jobId = btn ? btn.getAttribute('data-job-id') : null;
    var job = jobPanelStore.jobs.filter(function(j) { return j.jobId === jobId; })[0];
    if (job && job.outputPath && typeof davisJobOpenOutput === 'function') {
        davisJobOpenOutput(job.outputPath);
    } else {
        console.error('[job] open output failed: fnType=' + (typeof davisJobOpenOutput) + ' jobId=' + jobId);
    }
}

/** 현재 채팅 화면에서 종료 신호도 취소 표시도 없는 서브에이전트 카드 수. */
function countRunningSubAgents() {
    var cards = document.querySelectorAll('#content .agent-task-container');
    var count = 0;
    for (var i = 0; i < cards.length; i++) {
        if (isAgentTaskInProgress(cards[i])) count++;
    }
    return count;
}

/** 최근 끝난 잡 카드 HTML — 종결 결과·요구 시간을 접힌 1줄로 남기고( DC-2520 )
 *  배지·제목 클릭으로 outputTail 접힘/펼침, [닫기] 로 TTL(60초) 전에 꺼낸다.
 *  표시값은 활성 카드와 같은 공통 뷰모델(buildJobCardModel)만 쓴다. */
function buildFinishedJobCardHtml(job, nowMs) {
    var m = window.AxgenticJobs.buildJobCardModel(job, nowMs);
    // 종결 결과·요구 시간 — 실패 원인이 바로 보이는 것이 유지 표시의 목적
    var meta = [m.elapsedText, m.outputText, m.resultText].filter(Boolean).join(' · ');
    if (meta) meta += ' ·';
    var expanded = !!jobPanelFinishedExpanded[m.jobId];
    var html = '<div class="loop-panel-card loop-panel-card-finished">' +
        '<span class="loop-panel-state ' + escapeHtml(m.stateClass) + '" title="잡 ' + escapeHtml(m.jobId) + ' — 출력 보기" onclick="davisJobFinishedToggle(\'' + escapeHtml(m.jobId) + '\')">' + escapeHtml(m.stateLabel) + '</span>' +
        '<span class="loop-panel-meta" title="' + escapeHtml(m.cwd) + '">' + escapeHtml(meta) + '</span>' +
        '<span class="loop-panel-prompt" title="' + escapeHtml(m.command) + '" onclick="davisJobFinishedToggle(\'' + escapeHtml(m.jobId) + '\')">' + escapeHtml(m.title) + '</span>' +
        '<button type="button" class="loop-panel-dismiss" title="닫기" onclick="davisJobFinishedDismiss(\'' + escapeHtml(m.jobId) + '\')">×</button>';
    if (expanded && m.outputTail !== null && m.outputTail !== undefined) {
        html += '<pre class="loop-panel-jobtail">' + escapeHtml(m.outputTail) + '</pre>';
    }
    return html + '</div>';
}

/** 최근 끝난 잡 카드 [펼침] 진입점 — inline onclick 패턴(1초 리렌더가 리스너를 유실함). */
function davisJobFinishedToggle(jobId) {
    if (!jobId) return;
    if (jobPanelFinishedExpanded[jobId]) delete jobPanelFinishedExpanded[jobId];
    else jobPanelFinishedExpanded[jobId] = true;
    renderLoopPanel();
}

/** 최근 끝난 잡 카드 [닫기] 진입점 — 종결은 sticky 라 TTL 만료 전 store 에 계속 있으므로
 *  id 로 거른다. 이번 세션 동안 같은 잡은 다시 안 보인다. */
function davisJobFinishedDismiss(jobId) {
    if (!jobId) return;
    jobPanelDismissedJobs[jobId] = true;
    delete jobPanelFinishedExpanded[jobId];
    renderLoopPanel();
}

function renderLoopPanel() {
    var area = document.getElementById('loop-panel');
    if (!area) return;
    var chatId = loopPanelState.chatId;
    var tasks = loopPanelState.loops.map(loopToBackgroundTask);
    if (window.AxgenticJobs) {
        tasks = tasks.concat(jobPanelStore.jobs.map(window.AxgenticJobs.jobToBackgroundTask));
    }
    var currentActive = [];
    var otherActiveCount = 0;
    for (var i = 0; i < tasks.length; i++) {
        var t = tasks[i];
        if (!t.active) continue;
        if (chatId && t.chatId === chatId) currentActive.push(t);
        else otherActiveCount++;
    }
    // 최근 끝난 잡 카드( DC-2520 ) — 공통 판정(TTL 60초·최신 3개). 종결은 sticky 라
    // TTL 만료 전 store 에 계속 있으므로 [닫기] 한 잡은 id 로 거른다
    var currentFinished = [];
    if (window.AxgenticJobs && window.AxgenticJobs.recentFinishedTasks) {
        currentFinished = window.AxgenticJobs
            .recentFinishedTasks(
                tasks.filter(function(t) { return t.type === 'job'; }),
                Date.now()
            )
            .filter(function(t) { return chatId && t.chatId === chatId && !jobPanelDismissedJobs[t.id]; });
    }

    // 1초 틱 — 대기 중 루프의 카운트다운(nextRunAt 있음) 또는 실행 중 잡의 경과 시간이
    // 있는 동안만 가동 (없으면 타이머 미가동). 최근 끝난 잡 카드는 60초 TTL 을
    // 지탱하기 위해 그 시간 동안 틱이 필요하다
    var hasCountdown = currentActive.some(function(t) {
        if (t.type === 'loop') return t.loop.state === 'waiting' && !!t.loop.nextRunAt;
        return t.type === 'job' && t.active;
    }) || currentFinished.length > 0;
    if (hasCountdown && !loopPanelTimer) {
        loopPanelTimer = window.setInterval(renderLoopPanel, 1000);
    } else if (!hasCountdown && loopPanelTimer) {
        window.clearInterval(loopPanelTimer);
        loopPanelTimer = null;
    }

    var subAgentCount = countRunningSubAgents();
    if (currentActive.length === 0 && otherActiveCount === 0 && subAgentCount === 0 &&
        currentFinished.length === 0) {
        area.innerHTML = '';
        area.style.display = 'none';
        return;
    }

    var nowMs = Date.now();
    var html = '';
    for (var j = 0; j < currentActive.length; j++) {
        var task = currentActive[j];
        switch (task.type) {
            case 'loop':
                html += buildLoopTaskCardHtml(task.loop, nowMs);
                break;
            case 'job':
                html += buildJobTaskCardHtml(task.job, nowMs, !!jobOutputExpanded[task.job.jobId]);
                break;
        }
    }
    for (var k = 0; k < currentFinished.length; k++) {
        html += buildFinishedJobCardHtml(currentFinished[k].job, nowMs);
    }
    if (subAgentCount > 0) {
        html += '<div class="loop-panel-others">서브에이전트 ' + subAgentCount + '개 실행 중</div>';
    }
    if (otherActiveCount > 0) {
        html += '<div class="loop-panel-others">다른 대화에서 작업 ' + otherActiveCount + '개 실행 중</div>';
    }
    area.innerHTML = html;
    area.style.display = 'flex';
}

/** 루프 카드 [중지] 클릭 진입점 — 브릿지 부재/인자 결손을 삼키지 않고 콘솔로 표면화한다
 *  (console.* 는 ConsoleLogFunction 브릿지로 Java 로그에 남는다). */
function davisLoopCancelClick(btn) {
    var loopId = btn ? btn.getAttribute('data-loop-id') : null;
    if (loopId && typeof davisLoopCancel === 'function') {
        console.log('[loop] cancel click → davisLoopCancel: ' + loopId);
        davisLoopCancel(loopId);
    } else {
        console.error('[loop] cancel click failed: fnType=' + (typeof davisLoopCancel) + ' loopId=' + loopId);
    }
}

/** 잡 카드 [중지] 클릭 진입점 — 브릿지(davisJobCancel BrowserFunction) 부재/인자 결손을 삼키지 않고
 *  콘솔로 표면화한다 (BrowserFunction 초기화 race 진단용). */
function davisJobCancelClick(btn) {
    var jobId = btn ? btn.getAttribute('data-job-id') : null;
    if (jobId && typeof davisJobCancel === 'function') {
        console.log('[job] cancel click → davisJobCancel: ' + jobId);
        davisJobCancel(jobId);
    } else {
        console.error('[job] cancel click failed: fnType=' + (typeof davisJobCancel) + ' jobId=' + jobId);
    }
}

/**
 * flush 시점 디스패처 — Java maybeFlushQueuedMessage 가 큐 선두 wire 로 호출.
 * 슬래시 인터셉트(/clear·/rename·/model) 판정을 입력 시점이 아닌 이 시점에 수행한다.
 * 로컬 소비된 경우(전송 없음) davisFlushQueuedNext 로 Java 에 다음 항목 진행을 요청한다.
 * queuedId 는 전송에 그대로 넘긴다 — Java 가 그 항목의 이미지만 싣고 입력창 첨부 이미지는 남긴다(DC-2388).
 */
function davisDispatchQueuedWire(wire, queuedId) {
    if (!wire) return;
    if (wire === '/clear' && typeof davisClearChat === 'function') {
        davisClearChat();
        return; // 새 채팅 전환이 남은 큐를 폐기한다
    }
    var locallyConsumed = false;
    if (typeof handleRenameSlashCommand === 'function' && handleRenameSlashCommand(wire)) {
        locallyConsumed = true;
    } else if (typeof tryHandleModelSlashSubmit === 'function' && tryHandleModelSlashSubmit(wire)) {
        locallyConsumed = true;
    }
    if (locallyConsumed) {
        // 전송이 없어 다음 턴 완료 신호가 오지 않으므로 남은 큐를 이어서 flush.
        if (typeof davisFlushQueuedNext === 'function') davisFlushQueuedNext();
        return;
    }
    var mode = getCurrentMode();
    if (typeof davisHtmlSendMessage === 'function') {
        davisHtmlSendMessage(wire, mode.id, currentSelectedModel, queuedId);
    }
}

/** 취소/에러 시 큐 복원 — 기존 입력이 있으면 복원 텍스트를 앞에 배치 */
function restoreQueuedTextToInput(text) {
    if (!text) return;
    var input = document.getElementById('chat-input');
    if (!input) return;
    var existing = input.value;
    input.value = existing && existing.trim() ? text + '\n' + existing : text;
    input.style.height = 'auto';
    input.style.height = Math.min(input.scrollHeight, 150) + 'px';
    if (typeof updateChatInputHighlight === 'function') updateChatInputHighlight();
    input.focus();
}

// Cancel button functions
function showCancelButton() {
    var sendBtn = document.getElementById('send-btn');
    if (sendBtn) {
        sendBtn.classList.add('cancel-mode');
        sendBtn.disabled = false;
        sendBtn.title = '스트림 취소 (Esc)';
        sendBtn.setAttribute('aria-label', '스트림 취소');
        sendBtn.innerHTML = '<svg width="14" height="14" viewBox="0 0 16 16" fill="currentColor"><rect x="3" y="3" width="10" height="10" rx="2"/></svg>';
        console.debug('Cancel button shown');
    }
}

function hideCancelButton() {
    var sendBtn = document.getElementById('send-btn');
    if (sendBtn) {
        sendBtn.classList.remove('cancel-mode');
        sendBtn.disabled = !__sendButtonEnabled;
        sendBtn.title = '메시지 전송 (Enter)';
        sendBtn.setAttribute('aria-label', '메시지 전송');
        sendBtn.innerHTML = '<svg width="14" height="14" viewBox="0 0 16 16" fill="currentColor"><path d="M8 12a.5.5 0 0 0 .5-.5V5.707l2.146 2.147a.5.5 0 0 0 .708-.708l-3-3a.5.5 0 0 0-.708 0l-3 3a.5.5 0 1 0 .708.708L7.5 5.707V11.5a.5.5 0 0 0 .5.5z"/></svg>';
        console.debug('Cancel button hidden');
    }
    // Mark all running tools as cancelled and hide streaming indicator
    if (_currentStreamingMessageId) {
        cancelRunningTools(_currentStreamingMessageId);
        hideMessageStreamingIndicator(_currentStreamingMessageId);
        _currentStreamingMessageId = null;
    }
}

/**
 * Mark all running tools/agent-tasks as cancelled (called on stream cancel or end)
 */
function cancelRunningTools(messageId) {
    var messageElement = document.getElementById('message-' + resolveBubbleMessageId(messageId)) || document.getElementById(messageId);
    if (!messageElement) return;

    // Mark running tools as cancelled
    var runningItems = messageElement.querySelectorAll('.taz-item.taz-running');
    Array.prototype.slice.call(runningItems).forEach(function(item) {
        item.classList.remove('taz-running');
        item.classList.add('taz-cancelled');
        setToolMarkerStatus(item, 'cancelled');
    });

    // Move current to completed
    moveCurrentToolToExpanded(messageElement);

    // Cancel agent tasks (header status + timeline tool entries)
    var runningTasks = Array.prototype.slice.call(messageElement.querySelectorAll('.task-status.running'));
    runningTasks.forEach(function(statusEl) {
        statusEl.textContent = '취소됨';
        statusEl.className = 'task-status cancelled';
        var container = statusEl.closest('.agent-task-container');
        if (!container) {
            return;
        }
        container.classList.remove('agent-task-running');
        container.classList.add('agent-task-cancelled');
        var titleEl = container.querySelector('.task-message-start');
        if (titleEl) {
            titleEl.classList.add('task-message-end');
        }
        var timeline = getAgentTaskTimeline(container);
        finalizeAgentTaskTextStream(timeline);
        setAgentTaskExpanded(container, false);
    });
    var runningTimelineTools = messageElement.querySelectorAll(
        '.agent-task-container .timeline-entry.timeline-tool.is-running'
    );
    Array.prototype.slice.call(runningTimelineTools).forEach(function(entry) {
        entry.classList.remove('is-running');
        entry.classList.add('is-cancelled');
        var dot = entry.querySelector('.timeline-dot');
        if (dot) dot.className = 'timeline-dot is-cancelled';
    });
    renderLoopPanel();
}

// Language to file extension mapping
var languageToExtension = {
    'java': '.java',
    'python': '.py',
    'py': '.py',
    'javascript': '.js',
    'js': '.js',
    'typescript': '.ts',
    'ts': '.ts',
    'html': '.html',
    'css': '.css',
    'json': '.json',
    'xml': '.xml',
    'sql': '.sql',
    'shell': '.sh',
    'bash': '.sh',
    'yaml': '.yml',
    'yml': '.yml',
    'c': '.c',
    'cpp': '.cpp',
    'go': '.go',
    'rust': '.rs',
    'php': '.php'
};

// Extract language information from code block
function extractLanguageFromCodeBlock(pre) {
    // Method 1: Check code element's class
    var codeElement = pre.querySelector('code');
    if (codeElement && codeElement.className) {
        var match = codeElement.className.match(/language-(\w+)/);
        if (match) {
            console.debug('Language extracted from code element:', match[1]);
            return match[1].toLowerCase();
        }
    }

    // Method 2: Check pre element's class
    if (pre.className) {
        var match = pre.className.match(/language-(\w+)/);
        if (match) {
            console.debug('Language extracted from pre element:', match[1]);
            return match[1].toLowerCase();
        }
    }

    console.debug('No language information found, will use .source extension');
    return null;
}



// Get file extension from language
function getFileExtension(language) {
    var extension = languageToExtension[language] || '.source';
    console.debug('Language: ' + language + ' -> Extension: ' + extension);
    return extension;
}

// New File creation function
function davisCreateNewFile(codeContent, language) {
    console.debug('🆕 New File creation requested with content length:', codeContent.length, 'language:', language);

    try {
        // Call Java BrowserFunction to show new file wizard with language info
        if (typeof showNewFileWizard === 'function') {
            showNewFileWizard(codeContent, language);
        } else {
            console.error('showNewFileWizard function not available');
        }
    } catch (error) {
        console.error('Error creating new file:', error);
    }
}

// Send button enable/disable function (also controls history button)
// Note: New chat button is always enabled to allow reconnection attempts
function setHtmlTextareaEnabled(enabled) {
    var chatInput = document.getElementById('chat-input');
    if (chatInput) {
        chatInput.disabled = !enabled;
        chatInput.style.opacity = enabled ? '1' : '0.5';
        if (enabled) {
            // Resume placeholder takes priority once the input is re-enabled.
            chatInput.placeholder = isResumedSession ? RESUME_PLACEHOLDER : '메시지를 입력하세요...';
        } else {
            chatInput.placeholder = '런타임 연결 대기 중...';
        }
    }
}

var __sendButtonEnabled = false;

function setSendButtonEnabled(enabled) {
    __sendButtonEnabled = !!enabled;
    var sendBtn = document.getElementById('send-btn');
    if (sendBtn && !sendBtn.classList.contains('cancel-mode')) {
        sendBtn.disabled = !enabled;
        console.debug('Send button enabled:', enabled);
    }

    var newChatBtn = document.getElementById('new-chat-btn');
    if (newChatBtn) {
        // Always keep new chat button enabled for reconnection
        newChatBtn.disabled = false;
        console.debug('New chat button always enabled for reconnection');
    }

    var historyBtn = document.getElementById('history-btn');
    if (historyBtn) {
        historyBtn.disabled = !enabled;
        console.debug('History button enabled:', enabled);
    }
}


// Send button enable/disable function (also controls new chat and history buttons)
function setNewChatEnabled(enabled) {
    var newChatBtn = document.getElementById('new-chat-btn');
    if (newChatBtn) {
        newChatBtn.disabled = !enabled;
        console.debug('New chat button enabled:', enabled);
    }
}

// 내보내기 버튼 활성/비활성 — 내보낼 메시지가 없으면 비활성 (setNewChatEnabled 패턴)
function setExportButtonEnabled(enabled) {
    var exportBtn = document.getElementById('export-btn');
    if (exportBtn) {
        exportBtn.disabled = !enabled;
    }
    if (!enabled) {
        var popup = document.getElementById('export-menu-popup');
        if (popup) { popup.style.display = 'none'; }
    }
}

function toggleExportMenu() {
    var popup = document.getElementById('export-menu-popup');
    if (!popup) return;
    popup.style.display = popup.style.display === 'none' ? '' : 'none';
}

function handleExportMenuItem(mode) {
    var popup = document.getElementById('export-menu-popup');
    if (popup) { popup.style.display = 'none'; }
    if (typeof davisExportChatSession === 'function') {
        // 세션 제목을 저장 기본 파일명 힌트로 함께 전달 (다른 IDE 와 동일: {제목}.md)
        var subtitleEl = document.getElementById('subtitle');
        var title = subtitleEl ? (subtitleEl.textContent || '').trim() : '';
        davisExportChatSession(mode, title);
    }
}

// DC-1929: 설정 새로고침 — 반영 시점 호버 툴팁 / 새로고침 결과 토스트.
// VSCode ChatHeader.tsx의 formatNextRefresh/buildDisplayItems와 동일한 규칙을 그대로 이식한다:
// Runtime이 내려주는 9개 항목 중 5개(프로젝트 설정·에이전트·MCP 서버·스킬·훅)만 노출하고,
// 훅은 별도 캐시가 없어 "설정" 항목의 next_refresh_in_seconds 값을 그대로 재사용한다.
function formatConfigNextRefresh(seconds) {
    if (seconds === null || seconds === undefined) return '자동 갱신 없음';
    if (seconds <= 0) return '곧 자동 갱신';
    var minutes = Math.ceil(seconds / 60);
    return minutes + '분 후 자동 갱신';
}

function buildConfigStatusDisplayItems(items) {
    var byLabel = {};
    (items || []).forEach(function(item) {
        byLabel[item.label] = item.next_refresh_in_seconds;
    });
    var settingsSeconds = byLabel['설정'];
    return [
        { label: '프로젝트 설정', seconds: settingsSeconds },
        { label: '에이전트', seconds: byLabel['에이전트'] },
        { label: 'MCP 서버', seconds: byLabel['MCP 서버'] },
        { label: '스킬', seconds: byLabel['스킬'] },
        { label: '훅', seconds: settingsSeconds }
    ];
}

window.davisOnConfigReloadResult = function(message) {
    if (message && typeof showToast === 'function') { showToast(message, 3500); }
};

window.davisOnConfigStatus = function(jsonStr) {
    var popup = document.getElementById('config-status-popup');
    var container = document.getElementById('config-status-items');
    if (!popup || !container) return;
    var data;
    try {
        data = JSON.parse(jsonStr);
    } catch (e) {
        return;
    }
    var displayItems = buildConfigStatusDisplayItems(data.items);
    var html = '';
    displayItems.forEach(function(item) {
        html += '<div class="config-status-item">' +
            '<span class="config-status-label">' + escapeHtml(item.label) + '</span>' +
            '<span class="config-status-value">' + escapeHtml(formatConfigNextRefresh(item.seconds)) + '</span>' +
            '</div>';
    });
    container.innerHTML = html;
    popup.style.display = '';
};

// Show/hide history button
function setHistoryButtonVisible(visible) {
    var historyBtn = document.getElementById('history-btn');
    if (historyBtn) {
        historyBtn.style.display = visible ? '' : 'none';
        console.debug('History button visible:', visible);
    }
}

// Show/hide feedback menu button
function setFeedbackMenuButtonVisible(visible) {
    var feedbackMenuBtn = document.getElementById('feedback-menu-btn');
    if (feedbackMenuBtn) {
        feedbackMenuBtn.style.display = visible ? '' : 'none';
        console.debug('Feedback menu button visible:', visible);
    }
}


// Browser restrictions function
function disableBrowserRestrictions() {
    console.debug('Applying browser restrictions...');

    // Disable right-click context menu
    document.addEventListener('contextmenu', function(e) {
        e.preventDefault();
        return false;
    });

    // Disable keyboard shortcuts
    document.addEventListener('keydown', function(e) {
        // Block F5, Ctrl+R, Ctrl+Shift+I, Ctrl+U, F12
        if (e.key === 'F5' ||
            (e.ctrlKey && e.key === 'r') ||
            (e.ctrlKey && e.key === 'R') ||
            (e.ctrlKey && e.shiftKey && e.key === 'I') ||
            (e.ctrlKey && e.shiftKey && e.key === 'i') ||
            (e.ctrlKey && e.key === 'u') ||
            (e.ctrlKey && e.key === 'U') ||
            e.key === 'F12') {

            e.preventDefault();
            e.stopPropagation();
            return false;
        }
    });

    // Disable text selection (optional - commented out by default)
    // document.onselectstart = function() { return false; };
    // document.onmousedown = function() { return false; };

    console.info('Browser restrictions applied successfully');
}

// DC-836 서브 에이전트 인라인 타임라인 함수들(resolveMessageElement~replaceAgentTaskMarkers)은
// web/js/chatview.render.js 로 분리됨

// Chat history popup functions
function showHistoryPopup() {
    console.debug('showHistoryPopup called');
    document.getElementById('historyOverlay').style.display = 'block';
    loadChatHistory();
}

function closeHistoryPopup() {
    console.debug('closeHistoryPopup called');
    document.getElementById('historyOverlay').style.display = 'none';
}

function loadChatHistory() {
	getChatHistory();
}

function loadChatHistoryReturn(historyListJson) {
    try {
        var sessions = [];
        if (historyListJson && historyListJson !== 'undefined' && historyListJson !== '[]') {
            sessions = JSON.parse(historyListJson) || [];
        }

        renderChatHistoryList(sessions);
    } catch (error) {
        console.error('Failed to load chat history:', error);
        renderChatHistoryList([]);
    }
}

function renderChatHistoryList(sessions) {
    var listContainer = document.getElementById('historyList');

    if (!listContainer) {
        console.error('historyList element not found');
        return;
    }

    if (sessions.length === 0) {
        listContainer.innerHTML = '<div class="empty-state">저장된 채팅 세션이 없습니다.</div>';
        return;
    }

    var html = sessions.map(function(session) {
        // Support both field naming conventions: chat_id/id, updated_at/created_at
        var sessionId = session.chat_id || session.id;
        var sessionTitle = session.title || 'Untitled';
        var timestamp = session.updated_at || session.created_at;
        var date = new Date(timestamp);
        var dateStr = formatDate(date);
        var fullDateTime = formatFullDateTime(date);
        // Resume badge: runtime sends snake_case message_count/status (lowercase status).
        // origin 은 사람이 열지 않은 대화에만 온다 — 사용자가 연 대화에는 키가 없다.
        var badgeHtml = renderHistoryBadge(session.message_count, session.status, session.origin);

        return '<div class="history-item" id="history-item-' + escapeHtml(sessionId) + '">' +
            '<div class="history-icon">' + SVG.chat + '</div>' +
            '<div class="history-info" onclick="handleSessionClick(\'' + escapeHtml(sessionId) + '\')">' +
                '<div class="history-title">' + escapeHtml(sessionTitle) + '</div>' +
                '<div class="history-date" title="' + fullDateTime + '">' + dateStr + '</div>' +
                badgeHtml +
            '</div>' +
            '<button class="history-delete-btn" onclick="event.stopPropagation(); handleSessionDelete(\'' + escapeHtml(sessionId) + '\');" title="삭제">' + SVG.trash + '</button>' +
        '</div>';
    }).join('');

    listContainer.innerHTML = html;
}

// Map lowercase wire status to a Korean label. Unknown/missing -> neutral (no label).
function statusLabel(status) {
    if (status === 'completed') return '완료';
    if (status === 'interrupted') return '중단됨';
    if (status === 'error') return '오류';
    return '';
}

// Map lowercase wire status to a CSS class for color. Unknown/missing -> neutral.
function statusClass(status) {
    if (status === 'interrupted') return 'history-badge-interrupted';
    if (status === 'error') return 'history-badge-error';
    return 'history-badge-completed';
}

// 대화를 연 주체 → 목록 표식. 사용자가 연 대화(없음)와 모르는 값은 표식을 붙이지 않는다
// — 런타임이 새 출처를 보내도 목록이 깨지지 않아야 한다.
function originLabel(origin) {
    if (origin === 'schedule') return '예약 작업';
    return null;
}

// Build the resume badge sub-line: "{출처} · {n}턴 · {라벨}". Guards against null/undefined
// message_count (older runtime) and unknown status (no label, neutral color).
function renderHistoryBadge(messageCount, status, origin) {
    var parts = [];
    var origLabel = originLabel(origin);
    if (origLabel) {
        parts.push(origLabel);
    }
    var hasCount = messageCount !== null && messageCount !== undefined && messageCount !== '';
    if (hasCount) {
        parts.push(messageCount + '턴');
    }
    var label = statusLabel(status);
    if (label) {
        parts.push(label);
    }
    if (parts.length === 0) {
        return '';
    }
    return '<div class="history-badge ' + statusClass(status) + '">' + escapeHtml(parts.join(' · ')) + '</div>';
}

function formatDate(date) {
    var now = new Date();
    var diffMs = now - date;
    var diffMins = Math.floor(diffMs / 60000);
    var diffHours = Math.floor(diffMs / 3600000);
    var diffDays = Math.floor(diffMs / 86400000);

    if (diffMins < 60) {
        return diffMins + '분 전';
    } else if (diffHours < 24) {
        return diffHours + '시간 전';
    } else if (diffDays < 7) {
        return diffDays + '일 전';
    } else {
        var year = date.getFullYear();
        var month = ('0' + (date.getMonth() + 1)).slice(-2);
        var day = ('0' + date.getDate()).slice(-2);
        return year + '-' + month + '-' + day;
    }
}

function formatFullDateTime(date) {
    var year = date.getFullYear();
    var month = ('0' + (date.getMonth() + 1)).slice(-2);
    var day = ('0' + date.getDate()).slice(-2);
    var hours = ('0' + date.getHours()).slice(-2);
    var minutes = ('0' + date.getMinutes()).slice(-2);
    var seconds = ('0' + date.getSeconds()).slice(-2);
    return year + '-' + month + '-' + day + ' ' + hours + ':' + minutes + ':' + seconds;
}

function handleSessionClick(sessionId) {
    console.info('Session clicked:', sessionId);

    // Get session title from the clicked element's HTML
    var historyItem = document.getElementById('history-item-' + sessionId);
    var sessionTitle = '새 채팅';
    if (historyItem) {
        var titleElement = historyItem.querySelector('.history-title');
        if (titleElement) {
            sessionTitle = titleElement.textContent;
        }
    }

    // Update subtitle with session title
    var subtitleElement = document.getElementById('subtitle');
    if (subtitleElement) {
        subtitleElement.textContent = sessionTitle;
        console.debug('Subtitle updated to:', sessionTitle);
    }

    // Close popup first
    closeHistoryPopup();

    // Resume: switch input placeholder to the "continue previous chat" hint.
    // davisClearChatKeepSession() below routes through clearChat(); flag it so that
    // clear keeps the resume placeholder (works whether the Java->JS clearChat runs
    // synchronously or async on macOS WebKit).
    isResumeLoadInProgress = true;
    setResumedSession(true);

    // Call Java function to clear chat and reconnect with session
    if (typeof davisClearChatKeepSession === 'function') {
        try {
            setHistoryLoading(true);
            davisClearChatKeepSession(sessionId);
            console.debug('Clear chat and keep session:', sessionId);
        } catch (error) {
            console.error('Failed to clear chat and keep session:', error);
        }
    } else {
        console.error('davisClearChatKeepSession function not available');
    }
}

/**
 * Show inline confirmation buttons when delete is clicked
 */
function handleSessionDelete(sessionId) {
    console.info('Session delete clicked:', sessionId);

    var itemElement = document.getElementById('history-item-' + sessionId);
    if (!itemElement) {
        console.error('Item element not found:', sessionId);
        return;
    }

    // Check if already in deleting state
    if (itemElement.className.indexOf('deleting') !== -1) {
        console.debug('Already in deleting state, ignoring');
        return;
    }

    // Add deleting class for styling
    itemElement.className = itemElement.className + ' deleting';

    // Find and hide the delete button
    var deleteBtn = itemElement.querySelector('.history-delete-btn');
    if (deleteBtn) {
        deleteBtn.style.display = 'none';
    }

    // Create confirmation buttons container
    var actionsDiv = document.createElement('div');
    actionsDiv.className = 'history-delete-actions';
    actionsDiv.innerHTML =
        '<button class="history-confirm-btn" onclick="event.stopPropagation(); confirmSessionDelete(\'' + escapeHtml(sessionId) + '\');">확인</button>' +
        '<button class="history-cancel-btn" onclick="event.stopPropagation(); cancelSessionDelete(\'' + escapeHtml(sessionId) + '\');">취소</button>';

    // Append confirmation buttons
    itemElement.appendChild(actionsDiv);
}

/**
 * Confirm and execute deletion
 */
function confirmSessionDelete(sessionId) {
    console.info('Session delete confirmed:', sessionId);

    // Remove from UI first (IE11 compatible)
    var itemElement = document.getElementById('history-item-' + sessionId);
    if (itemElement && itemElement.parentNode) {
        itemElement.parentNode.removeChild(itemElement);
        console.debug('Removed session from UI:', sessionId);
    }

    // Call Java function to delete session
    if (typeof davisRemoveChatSession === 'function') {
        try {
            davisRemoveChatSession(sessionId);
            console.debug('Remove chat session:', sessionId);
        } catch (error) {
            console.error('Failed to remove chat session:', error);
        }
    } else {
        console.error('davisRemoveChatSession function not available');
    }
}

/**
 * Cancel deletion and restore original state
 */
function cancelSessionDelete(sessionId) {
    console.info('Session delete cancelled:', sessionId);

    var itemElement = document.getElementById('history-item-' + sessionId);
    if (!itemElement) {
        console.error('Item element not found:', sessionId);
        return;
    }

    // Remove deleting class
    itemElement.className = itemElement.className.replace(' deleting', '').replace('deleting', '');

    // Remove confirmation buttons
    var actionsDiv = itemElement.querySelector('.history-delete-actions');
    if (actionsDiv && actionsDiv.parentNode) {
        actionsDiv.parentNode.removeChild(actionsDiv);
    }

    // Show the delete button again
    var deleteBtn = itemElement.querySelector('.history-delete-btn');
    if (deleteBtn) {
        deleteBtn.style.display = '';
    }
}

// Initialize history overlay click event and ESC key handler
document.addEventListener('DOMContentLoaded', function() {
    var historyOverlay = document.getElementById('historyOverlay');
    if (historyOverlay) {
        historyOverlay.addEventListener('click', function(e) {
            // IE11 compatible: check if click is outside popup
            var target = e.target || e.srcElement;
            var historyPopup = document.querySelector('.history-popup');

            // Only close if clicked outside the popup content
            if (historyPopup && !historyPopup.contains(target)) {
                closeHistoryPopup();
            }
        });
    }

    // Add ESC key handler for history popup (updating existing ESC handler)
    var existingKeyHandler = document.querySelector('[data-esc-handler]');
    if (!existingKeyHandler) {
        document.addEventListener('keydown', function(e) {
            if (e.key === 'Escape') {
                var historyOverlay = document.getElementById('historyOverlay');
                var detailOverlay = document.getElementById('detailOverlay');
                var resourceOverlay = document.getElementById('resourceOverlay');
                var versionOverlay = document.getElementById('versionOverlay');

                if (versionOverlay && versionOverlay.style.display === 'block') {
                    closeVersionPopup();
                } else if (historyOverlay && historyOverlay.style.display === 'block') {
                    closeHistoryPopup();
                } else if (detailOverlay && detailOverlay.style.display === 'block') {
                    closeDetailPopup();
                } else if (resourceOverlay && resourceOverlay.style.display === 'block') {
                    closeResourcePopup();
                }
            }
        });
        // Mark that we've added the handler
        document.body.setAttribute('data-esc-handler', 'true');
    }
});


/**
 * Debug function to print entire DOM HTML structure
 * Logs the complete HTML content of the chat messages container
 */
function debugPrintDomHtml() {
    console.debug('========== [DEBUG] DOM HTML START ==========');

    var content = document.getElementById('content');
    if (content) {
        var htmlContent = content.innerHTML;

        console.debug('📋 [DEBUG] Content DOM:');
        console.debug('Total length:', htmlContent.length);
        console.debug('Total children:', content.children.length);
        console.debug('');
        console.debug('Full HTML:');
        console.debug(htmlContent);
        console.debug('');

        // Also log message structure
        var messages = content.querySelectorAll('.message');
        console.debug('Total messages:', messages.length);

        Array.prototype.forEach.call(messages, function(msg, idx) {
            console.debug('  Message', idx + ':', msg.id, '- role:', msg.className);
        });

        // Log text-block structure
        var textBlocks = content.querySelectorAll('.text-block');
        console.debug('');
        console.debug('Total text-blocks:', textBlocks.length);

        Array.prototype.forEach.call(textBlocks, function(block, index) {
            var status = block.classList.contains('complete') ? 'complete' : 'incomplete';
            var parentMsg = block.closest('.message');
            var msgId = parentMsg ? parentMsg.id : 'unknown';
            console.debug('  Block', index + ':', status, '- parent:', msgId, '- length:', block.innerHTML.length);
        });
    } else {
        console.error('content element not found');
    }

    console.debug('========== [DEBUG] DOM HTML END ==========');
}

/* ================================================
   Version Info Popup Functions
   ================================================ */

// Version info cache
var cachedVersionInfo = null;
var lastVersionFetchTime = 0;
var VERSION_CACHE_TTL = 60000; // 1 minute cache

// Update notification state
var pendingUpdate = null;
var updateBannerDismissed = false;

/**
 * Show the version info popup
 */
function showVersionPopup() {
    var overlay = document.getElementById('versionOverlay');
    if (overlay) {
        // IE11 호환: position 스타일을 명시적으로 설정
        overlay.style.position = 'fixed';
        overlay.style.top = '0';
        overlay.style.left = '0';
        overlay.style.width = '100%';
        overlay.style.height = '100%';
        overlay.style.zIndex = '1000';
        overlay.style.display = 'block';

        // version-popup 스타일도 명시적으로 설정
        var popup = overlay.querySelector('.version-popup');
        if (popup) {
            popup.style.position = 'absolute';
            popup.style.top = '70px';
            popup.style.right = '20px';
        }

        fetchVersionInfo();
    }
}

/**
 * Close the version info popup
 */
function closeVersionPopup() {
    var overlay = document.getElementById('versionOverlay');
    if (overlay) {
        overlay.style.display = 'none';
    }
}

/**
 * Open Runtime Preferences from version popup
 * Closes version popup first, then opens Eclipse Preferences page
 */
function openSettingsFromVersionPopup() {
    closeVersionPopup();
    // Open Eclipse Preferences
    if (typeof davisOpenRuntimePreferences === 'function') {
        davisOpenRuntimePreferences();
    } else {
        console.warn('davisOpenRuntimePreferences not available');
    }
}

/**
 * Fetch version info from Runtime API
 */
function fetchVersionInfo() {
    var content = document.getElementById('versionContent');
    if (!content) return;

    // Check if Runtime is not in a state where we can fetch version info
    var status = currentRuntimeInfo.status;
    if (status !== 'RUNNING' && status !== 'DEGRADED') {
        console.info('[Version] Runtime not running (status: ' + status + '), showing status only');
        renderVersionInfoWithoutApi();
        return;
    }

    // Show loading state
    content.innerHTML = '<div class="version-loading">' +
        '<span class="loading-spinner"></span>' +
        '<span>정보 로딩 중...</span>' +
        '</div>';

    // Get runtime URL from Eclipse
    var runtimeUrl = '';
    try {
        if (typeof getRuntimeUrl === 'function') {
            runtimeUrl = getRuntimeUrl();
            console.info('[Version] getRuntimeUrl returned: ' + runtimeUrl);
        } else {
            console.warn('[Version] getRuntimeUrl function not available');
        }
    } catch (e) {
        console.error('[Version] Failed to get runtime URL:', e);
    }

    if (!runtimeUrl) {
        runtimeUrl = 'http://localhost:8000';
        console.info('[Version] Using fallback URL: ' + runtimeUrl);
    }

    // Check cache for version info
    var now = Date.now();
    if (cachedVersionInfo && (now - lastVersionFetchTime) < VERSION_CACHE_TTL) {
        console.info('[Version] Using cached version info');
        renderVersionInfo(cachedVersionInfo);
        // Still fetch update check info even when using cache
        fetchUpdateCheckInfo(runtimeUrl);
        return;
    }

    // Fetch version info
    var xhr = new XMLHttpRequest();
    xhr.open('GET', runtimeUrl + '/info', true);
    xhr.timeout = 10000;

    xhr.onreadystatechange = function() {
        if (xhr.readyState === 4) {
            if (xhr.status === 200) {
                try {
                    var data = JSON.parse(xhr.responseText);
                    cachedVersionInfo = data;
                    lastVersionFetchTime = Date.now();
                    renderVersionInfo(data);

                    // Also fetch update check info
                    fetchUpdateCheckInfo(runtimeUrl);
                } catch (e) {
                    showVersionError('응답 파싱 실패: ' + e.message);
                }
            } else {
                showVersionError('서버 응답 오류 (HTTP ' + xhr.status + ')');
            }
        }
    };

    xhr.onerror = function() {
        // Check current status - might have changed during request
        if (currentRuntimeInfo.status !== 'RUNNING' && currentRuntimeInfo.status !== 'DEGRADED') {
            renderVersionInfoWithoutApi();
        } else {
            showVersionError('네트워크 오류가 발생했습니다');
        }
    };

    xhr.ontimeout = function() {
        showVersionError('요청 시간이 초과되었습니다');
    };

    xhr.send();
}

/**
 * Fetch update check info from Runtime API
 */
function fetchUpdateCheckInfo(runtimeUrl) {
    // Eclipse Preferences에서 stable_only 값 가져오기
    var stableOnly = true;
    if (typeof davisGetRuntimePreferences === 'function') {
        try {
            var prefs = JSON.parse(davisGetRuntimePreferences() || '{}');
            stableOnly = prefs.stable_only !== false;
        } catch (e) {
            console.warn('Failed to load stable_only setting from preferences:', e);
        }
    }

    var xhr = new XMLHttpRequest();
    var url = runtimeUrl + '/updates/check?stable_only=' + stableOnly;
    xhr.open('GET', url, true);
    xhr.timeout = 15000;

    xhr.onreadystatechange = function() {
        if (xhr.readyState === 4) {
            if (xhr.status === 200) {
                try {
                    var data = JSON.parse(xhr.responseText);
                    renderUpdateSection(data);

                    // Show update banner if update available
                    if (data.update_available && !updateBannerDismissed) {
                        pendingUpdate = data;
                        showUpdateBanner(data);
                    }
                } catch (e) {
                    console.error('Failed to parse update check response:', e);
                }
            }
        }
    };

    xhr.send();
}

/**
 * Render version info in the popup
 */
function renderVersionInfo(data) {
    var content = document.getElementById('versionContent');
    if (!content) return;

    var html = '';

    // IE11 호환: 인라인 스타일 사용
    var sectionStyle = 'margin-bottom: 16px;';
    var titleStyle = 'font-size: 11px; font-weight: 600; color: #718096; text-transform: uppercase; letter-spacing: 0.5px; margin-bottom: 8px; padding-bottom: 4px; border-bottom: 1px solid #4a5568;';
    var rowStyle = 'display: table; width: 100%; padding: 6px 0;';
    var labelStyle = 'display: table-cell; font-size: 12px; color: #a0aec0; width: 40%;';
    var valueStyle = 'display: table-cell; font-size: 12px; color: #e2e8f0; font-weight: 500; text-align: right;';
    var versionValueStyle = valueStyle + ' font-family: monospace; font-size: 13px; color: #68d391;';

    // Runtime status section
    html += '<div class="version-info-section" style="' + sectionStyle + '">';
    html += '<div class="version-section-title" style="' + titleStyle + '">Runtime 상태</div>';
    html += '<div class="version-row" style="' + rowStyle + '">';
    html += '<span class="version-label" style="' + labelStyle + '">상태</span>';
    html += '<span class="version-value" style="' + valueStyle + '">' + getRuntimeStatusLabel(currentRuntimeInfo.status) + '</span>';
    html += '</div>';

    if (currentRuntimeInfo.provider) {
        html += '<div class="version-row" style="' + rowStyle + '">';
        html += '<span class="version-label" style="' + labelStyle + '">LLM Provider</span>';
        html += '<span class="version-value" style="' + valueStyle + '">' + escapeHtml(currentRuntimeInfo.provider) + '</span>';
        html += '</div>';
    }

    if (currentRuntimeInfo.model) {
        html += '<div class="version-row" style="' + rowStyle + '">';
        html += '<span class="version-label" style="' + labelStyle + '">LLM Model</span>';
        html += '<span class="version-value" style="' + valueStyle + '">' + escapeHtml(currentRuntimeInfo.model) + '</span>';
        html += '</div>';
    }

    if (currentRuntimeInfo.error && (currentRuntimeInfo.status === 'ERROR' || currentRuntimeInfo.status === 'DEGRADED')) {
        html += '<div class="version-row" style="' + rowStyle + '">';
        html += '<span class="version-label" style="' + labelStyle + '">오류</span>';
        html += '<span class="version-value" style="' + valueStyle + ' color: #f56565;">' + escapeHtml(currentRuntimeInfo.error) + '</span>';
        html += '</div>';
    }

    // Settings button
    html += '<div class="version-row" style="margin-top: 10px;">';
    html += '<button class="version-settings-btn" onclick="openSettingsFromVersionPopup()" style="padding: 6px 12px; font-size: 12px; background: rgba(99, 102, 241, 0.2); border: 1px solid rgba(99, 102, 241, 0.4); border-radius: 4px; color: #a5b4fc; cursor: pointer; width: 100%;">Runtime 설정</button>';
    html += '</div>';
    html += '</div>';

    // Current version section
    html += '<div class="version-info-section" style="' + sectionStyle + '">';
    html += '<div class="version-section-title" style="' + titleStyle + '">AXGentic Code 버전</div>';
    html += '<div class="version-row" style="' + rowStyle + '">';
    html += '<span class="version-label" style="' + labelStyle + '">버전</span>';
    html += '<span class="version-value version-number" style="' + versionValueStyle + '">' + escapeHtml(data.version || 'Unknown') + '</span>';
    html += '</div>';

    // Parse build date from version string (e.g., 2.1.0.202601210942 -> 2026-01-21 09:42)
    var buildDate = parseBuildDateFromVersion(data.version);
    if (buildDate) {
        html += '<div class="version-row" style="' + rowStyle + '">';
        html += '<span class="version-label" style="' + labelStyle + '">빌드 날짜</span>';
        html += '<span class="version-value" style="' + valueStyle + '">' + buildDate + '</span>';
        html += '</div>';
    }
    html += '</div>';

    // Update section placeholder (will be filled by fetchUpdateCheckInfo)
    html += '<div id="updateSection"></div>';

    // Auto-update toggle (for manual installations)
    if (data.installation_type === 'manual' && data.update && data.update.enabled) {
        html += '<div class="auto-update-toggle">';
        html += '<span class="auto-update-label">자동 업데이트 활성화</span>';
        html += '<div class="toggle-switch" onclick="toggleAutoUpdate(this)" data-enabled="false"></div>';
        html += '</div>';
    }

    content.innerHTML = html;
}

/**
 * Render update section in version popup
 */
function renderUpdateSection(data) {
    var container = document.getElementById('updateSection');
    if (!container) return;

    // IE11 호환: 인라인 스타일 사용
    var sectionStyle = 'margin-bottom: 16px;';
    var titleStyle = 'font-size: 11px; font-weight: 600; color: #718096; text-transform: uppercase; letter-spacing: 0.5px; margin-bottom: 8px; padding-bottom: 4px; border-bottom: 1px solid #4a5568;';
    var rowStyle = 'display: table; width: 100%; padding: 6px 0;';
    var labelStyle = 'display: table-cell; font-size: 12px; color: #a0aec0; width: 40%;';
    var valueStyle = 'display: table-cell; font-size: 12px; color: #e2e8f0; font-weight: 500; text-align: right;';

    if (!data.update_available) {
        container.innerHTML = '<div class="version-info-section" style="' + sectionStyle + '">' +
            '<div class="version-section-title" style="' + titleStyle + '">버전 변경</div>' +
            '<div class="version-row" style="' + rowStyle + '">' +
            '<span class="version-label" style="' + labelStyle + '">상태</span>' +
            '<span class="version-value" style="' + valueStyle + ' color: #68d391;">변경할 버전 없음</span>' +
            '</div>' +
            '</div>';
        return;
    }

    var latest = data.latest || {};
    var isCritical = latest.is_critical || false;
    var bgColor = isCritical ? 'rgba(245, 101, 101, 0.1)' : 'rgba(251, 191, 36, 0.1)';
    var borderColor = isCritical ? 'rgba(245, 101, 101, 0.3)' : 'rgba(251, 191, 36, 0.3)';
    var titleColor = isCritical ? '#f56565' : '#fbbf24';

    var html = '<div class="update-section" style="background: ' + bgColor + '; border: 1px solid ' + borderColor + '; border-radius: 8px; padding: 12px; margin-top: 12px;">';
    html += '<div class="update-section-header" style="margin-bottom: 8px;">';
    html += '<span class="update-section-icon" style="margin-right: 8px;">' + (isCritical ? SVG.warn : SVG.info) + '</span>';
    html += '<span class="update-section-title" style="font-size: 13px; font-weight: 600; color: ' + titleColor + ';">' + (isCritical ? '중요 버전 변경' : '버전 변경') + '</span>';
    html += '</div>';

    html += '<div class="update-section-version" style="font-size: 12px; color: #e2e8f0; margin-bottom: 8px;">';
    html += escapeHtml(formatRuntimeVersionChange(data));
    if (latest.release_date) {
        html += ' <span style="color: #718096;">(' + formatDateStr(latest.release_date) + ')</span>';
    }
    html += '</div>';

    if (latest.release_notes) {
        html += '<div class="update-section-notes" style="font-size: 11px; color: #a0aec0; line-height: 1.5; max-height: 60px; overflow-y: auto; margin-bottom: 10px;">' + escapeHtml(latest.release_notes) + '</div>';
    }

    html += '<div class="update-actions" style="margin-top: 10px;">';
    html += '<button class="update-action-btn secondary" onclick="dismissUpdateBanner(true)" style="padding: 8px 12px; border-radius: 6px; font-size: 12px; cursor: pointer; border: 1px solid #718096; background: #4a5568; color: #e2e8f0; font-weight: 500; margin-right: 8px;">나중에</button>';
    html += '<button class="update-action-btn primary" onclick="startDownload(event)" style="padding: 8px 12px; border-radius: 6px; font-size: 12px; cursor: pointer; border: none; background: #fbbf24; color: #1a202c; font-weight: 500;">변경</button>';
    html += '</div>';
    html += '</div>';

    container.innerHTML = html;
}

/**
 * Render version info without API call (when Runtime is not running)
 */
function renderVersionInfoWithoutApi() {
    var content = document.getElementById('versionContent');
    if (!content) return;

    var html = '';

    // Runtime status section
    html += '<div class="version-info-section">';
    html += '<div class="version-section-title">Runtime 상태</div>';
    html += '<div class="version-row">';
    html += '<span class="version-label">상태</span>';
    html += '<span class="version-value">' + getRuntimeStatusLabel(currentRuntimeInfo.status) + '</span>';
    html += '</div>';

    if (currentRuntimeInfo.error) {
        html += '<div class="version-row">';
        html += '<span class="version-label">오류</span>';
        html += '<span class="version-value" style="color: #f56565;">' + escapeHtml(currentRuntimeInfo.error) + '</span>';
        html += '</div>';
    }

    // Settings button
    html += '<div class="version-row" style="margin-top: 10px;">';
    html += '<button class="version-settings-btn" onclick="openSettingsFromVersionPopup()">Runtime 설정</button>';
    html += '</div>';
    html += '</div>';

    // Message based on status
    html += '<div class="version-info-section">';
    html += '<div class="version-section-title">AXGentic Code 버전</div>';

    var statusMessage = '';
    switch (currentRuntimeInfo.status) {
        case 'STARTING':
            statusMessage = 'Runtime이 시작 중입니다. 잠시 후 다시 확인해주세요.';
            break;
        case 'RESTARTING':
            statusMessage = 'Runtime이 리로드 중입니다. 잠시 후 다시 확인해주세요.';
            break;
        case 'STOPPING':
            statusMessage = 'Runtime이 종료 중입니다.';
            break;
        case 'STOPPED':
            statusMessage = 'Runtime이 중지된 상태입니다. 시작 후 확인할 수 있습니다.';
            break;
        case 'NOT_INSTALLED':
            statusMessage = 'Runtime이 설치되지 않았습니다.';
            break;
        case 'ERROR':
            statusMessage = 'Runtime에 오류가 발생했습니다.';
            break;
        default:
            statusMessage = 'Runtime 상태를 확인할 수 없습니다.';
    }

    html += '<div class="version-row">';
    html += '<span class="version-value" style="color: #a0aec0;">' + statusMessage + '</span>';
    html += '</div>';

    // Show cached version if available
    if (cachedVersionInfo && cachedVersionInfo.version) {
        html += '<div class="version-row" style="margin-top: 8px;">';
        html += '<span class="version-label">마지막 확인 버전</span>';
        html += '<span class="version-value version-number">' + escapeHtml(cachedVersionInfo.version) + '</span>';
        html += '</div>';
    }

    html += '</div>';

    content.innerHTML = html;
}

/**
 * Show error in version popup
 */
function showVersionError(message) {
    var content = document.getElementById('versionContent');
    if (!content) return;

    // IE11 호환: 인라인 스타일 사용
    content.innerHTML = '<div class="version-error" style="padding: 20px; text-align: center; color: #f56565;">' +
        '<div class="version-error-icon" style="margin-bottom: 10px;">' + SVG.warn + '</div>' +
        '<div class="version-error-message" style="font-size: 13px; margin-bottom: 15px;">' + escapeHtml(message) + '</div>' +
        '<button class="version-retry-btn" onclick="fetchVersionInfo()" style="background: #4a5568; border: 1px solid #718096; border-radius: 6px; color: #e2e8f0; cursor: pointer; padding: 8px 16px; font-size: 12px;">다시 시도</button>' +
        '</div>';
}

/**
 * 런타임 버전 안내 문구 "현재 A → B 로 변경". 서버가 정한 목표는 현재보다 높을 수도 낮을 수도 있으므로(관리자
 * 되돌리기 등) "새 버전·최신 버전" 처럼 방향을 전제한 표현을 쓰지 않는다. 현재 버전을 모르면 "B 로 변경".
 */
function formatRuntimeVersionChange(data) {
    var current = data && data.current && data.current.version;
    var target = (data && data.latest && data.latest.version) || 'Unknown';
    return (current ? '현재 ' + current + ' → ' : '') + target + ' 로 변경';
}

/**
 * Show update banner at top of chat
 */
function showUpdateBanner(data) {
    var banner = document.getElementById('updateBanner');
    if (!banner) return;

    var latest = data.latest || {};
    var isCritical = latest.is_critical || false;

    if (isCritical) {
        banner.className = 'update-banner critical';
        banner.style.background = 'rgba(245, 101, 101, 0.15)';
        banner.style.borderColor = 'rgba(245, 101, 101, 0.3)';
    } else {
        banner.className = 'update-banner';
        banner.style.background = 'rgba(251, 191, 36, 0.15)';
        banner.style.borderColor = 'rgba(251, 191, 36, 0.3)';
    }

    var textEl = banner.querySelector('.update-text');
    if (textEl) {
        textEl.textContent = 'AXGentic Code 버전 변경 안내: ' + formatRuntimeVersionChange(data);
        textEl.style.color = isCritical ? '#f56565' : '#fbbf24';
    }

    banner.style.display = 'block';

    // Add notification badge to version button
    addVersionNotificationBadge(isCritical);
}

/**
 * Dismiss update banner and optionally close popup
 */
function dismissUpdateBanner(closePopup) {
    var banner = document.getElementById('updateBanner');
    if (banner) {
        banner.style.display = 'none';
    }
    updateBannerDismissed = true;

    // Remove notification badge
    removeVersionNotificationBadge();

    // Close popup if requested (when called from inside popup)
    if (closePopup) {
        closeVersionPopup();
    }
}

/**
 * Add notification badge to version button
 */
function addVersionNotificationBadge(isCritical) {
    var btn = document.getElementById('version-btn');
    if (!btn) return;

    // Remove existing badge
    var existing = btn.querySelector('.notification-badge');
    if (existing) {
        existing.parentNode.removeChild(existing);
    }

    var badge = document.createElement('span');
    badge.className = 'notification-badge' + (isCritical ? ' critical' : '');
    btn.appendChild(badge);
}

/**
 * Remove notification badge from version button
 */
function removeVersionNotificationBadge() {
    var btn = document.getElementById('version-btn');
    if (!btn) return;

    var badge = btn.querySelector('.notification-badge');
    if (badge) {
        badge.parentNode.removeChild(badge);
    }
}

/**
 * Toggle auto-update setting
 */
function toggleAutoUpdate(toggleEl) {
    if (!toggleEl) return;

    var isEnabled = toggleEl.getAttribute('data-enabled') === 'true';
    var newState = !isEnabled;

    // Get runtime URL
    var runtimeUrl = '';
    try {
        if (typeof getRuntimeUrl === 'function') {
            runtimeUrl = getRuntimeUrl();
        }
    } catch (e) {
        console.error('Failed to get runtime URL:', e);
    }
    if (!runtimeUrl) {
        runtimeUrl = 'http://localhost:8000';
    }

    var endpoint = newState ? '/updates/enable-auto' : '/updates/disable-auto';

    var xhr = new XMLHttpRequest();
    xhr.open('POST', runtimeUrl + endpoint, true);
    xhr.setRequestHeader('Content-Type', 'application/json');
    xhr.timeout = 10000;

    xhr.onreadystatechange = function() {
        if (xhr.readyState === 4) {
            if (xhr.status === 200) {
                toggleEl.setAttribute('data-enabled', newState ? 'true' : 'false');
                if (newState) {
                    toggleEl.classList.add('active');
                } else {
                    toggleEl.classList.remove('active');
                }
                // Invalidate cache
                cachedVersionInfo = null;
                console.info('Auto-update ' + (newState ? 'enabled' : 'disabled'));
            } else {
                console.error('Failed to toggle auto-update:', xhr.status);
                alert('자동 업데이트 설정 변경에 실패했습니다.');
            }
        }
    };

    xhr.send();
}

/**
 * Open update page (delegate to Eclipse)
 */
function openUpdatePage() {
    try {
        if (typeof davisOpenUpdatePage === 'function') {
            davisOpenUpdatePage();
        } else {
            console.warn('davisOpenUpdatePage not available');
            // Fallback: just close popup
            closeVersionPopup();
        }
    } catch (e) {
        console.error('Failed to open update page:', e);
    }
}

/**
 * Handle WebSocket system message for updates
 * Called from Eclipse when update notification received
 */
function handleUpdateNotification(data) {
    if (data && data.subtype === 'update_available') {
        var updateData = data.data || {};
        pendingUpdate = {
            update_available: true,
            latest: {
                version: updateData.latest_version,
                release_date: updateData.release_date,
                release_notes: updateData.release_notes,
                is_critical: updateData.is_critical
            }
        };

        if (!updateBannerDismissed) {
            showUpdateBanner(pendingUpdate);
        }

        // Invalidate cache
        cachedVersionInfo = null;
    }
}

function formatDateStr(dateStr) {
    if (!dateStr) return '';
    try {
        var date = new Date(dateStr);
        var year = date.getFullYear();
        var month = ('0' + (date.getMonth() + 1)).slice(-2);
        var day = ('0' + date.getDate()).slice(-2);
        return year + '-' + month + '-' + day;
    } catch (e) {
        return dateStr;
    }
}

/**
 * Parse build date from version string and convert UTC to KST
 * Version format: X.Y.Z.YYYYMMDDHHMM (e.g., 2.1.0.202601210942)
 * Timestamp is in UTC, returns KST formatted date string (e.g., 2026-01-21 18:42)
 */
function parseBuildDateFromVersion(version) {
    if (!version) return '';
    // Extract timestamp from version (last part after the last dot)
    var parts = version.split('.');
    if (parts.length < 4) return '';

    var timestamp = parts[parts.length - 1];
    // Timestamp format: YYYYMMDDHHMM (12 digits)
    if (timestamp.length !== 12) return '';

    var year = parseInt(timestamp.substring(0, 4), 10);
    var month = parseInt(timestamp.substring(4, 6), 10) - 1; // JS months are 0-indexed
    var day = parseInt(timestamp.substring(6, 8), 10);
    var hour = parseInt(timestamp.substring(8, 10), 10);
    var minute = parseInt(timestamp.substring(10, 12), 10);

    // Create UTC date and add 9 hours for KST
    var utcDate = new Date(Date.UTC(year, month, day, hour, minute));
    var kstDate = new Date(utcDate.getTime() + (9 * 60 * 60 * 1000));

    var kstYear = kstDate.getUTCFullYear();
    var kstMonth = ('0' + (kstDate.getUTCMonth() + 1)).slice(-2);
    var kstDay = ('0' + kstDate.getUTCDate()).slice(-2);
    var kstHour = ('0' + kstDate.getUTCHours()).slice(-2);
    var kstMinute = ('0' + kstDate.getUTCMinutes()).slice(-2);

    return kstYear + '-' + kstMonth + '-' + kstDay + ' ' + kstHour + ':' + kstMinute;
}

function getInstallationTypeLabel(type) {
    var labels = {
        'auto': '자동 업데이트',
        'manual': '수동 설치',
        'unknown': '알 수 없음'
    };
    return labels[type] || type || '알 수 없음';
}

function getRuntimeStatusLabel(status) {
    var labels = {
        'RUNNING': '● 연결됨',
        'STOPPED': '○ 중지됨',
        'STARTING': '◐ 시작 중...',
        'STOPPING': '◑ 종료 중...',
        'RESTARTING': '↻ 리로드 중...',
        'DEGRADED': 'LLM 설정 필요',
        'INCOMPATIBLE': '⬆ 업데이트 필요',
        'AUTH_FAILED': '⊘ 인증 실패',
        'ERROR': '✕ 오류',
        'UNKNOWN': '? 확인 중...',
        'NOT_INSTALLED': '○ 미설치'
    };
    return (labels[status] || status || '알 수 없음') + getExternalSuffix();
}

function getUpdateModeLabel(mode) {
    var labels = {
        'auto': '자동',
        'manual': '수동',
        'disabled': '비활성화'
    };
    return labels[mode] || mode || '알 수 없음';
}

// Initialize version overlay click handler and auto-update check
document.addEventListener('DOMContentLoaded', function() {
    var versionOverlay = document.getElementById('versionOverlay');
    if (versionOverlay) {
        versionOverlay.addEventListener('click', function(e) {
            var target = e.target || e.srcElement;
            var versionPopup = document.querySelector('.version-popup');
            if (versionPopup && !versionPopup.contains(target)) {
                closeVersionPopup();
            }
        });
    }

    startStartupUpdateCheck();
});

// 시작 시 런타임 버전 안내 확인.
// Eclipse 시작 직후에는 런타임이 몇 초 안에 준비되지 않는 경우가 많으므로, 요청이 실패(네트워크 오류·타임아웃·5xx)하면
// 아래 간격으로 다시 시도한다. 배열 길이가 재시도 횟수 상한이다(첫 시도 포함 최대 5회, 마지막 시도는 시작 후 약 78초).
var UPDATE_CHECK_INITIAL_DELAY_MS = 3000;
var UPDATE_CHECK_RETRY_DELAYS_MS = [5000, 10000, 20000, 40000];
var updateCheckTimer = null;
var updateCheckStopped = false;

/**
 * 시작 시 버전 안내 확인을 예약한다. 웹뷰를 떠나면(pagehide) 남은 타이머를 지운다.
 */
function startStartupUpdateCheck() {
    window.addEventListener('pagehide', stopStartupUpdateCheck);
    scheduleUpdateCheck(UPDATE_CHECK_INITIAL_DELAY_MS, 0);
}

/**
 * Java 가 Runtime 에 붙어 인증을 마칠 때마다 부른다(버전 변경·재시작·다른 IDE 의 교체 뒤 재연결 포함).
 * 버전 안내(pendingUpdate)는 그때 응답한 Runtime 기준이라 지금 Runtime 과 맞지 않을 수 있다 — 지우고 바로 다시 확인한다.
 * 다시 확인하면 "현재" 는 지금 실행 중인 Runtime 의 버전이 되고, 바꿀 버전이 없으면 배너를 띄우지 않는다.
 * 사용자가 배너를 닫았으면 다시 확인하지 않는다(scheduleUpdateCheck 가 건너뛴다).
 */
function davisOnRuntimeReady() {
    pendingUpdate = null;
    cachedVersionInfo = null;
    var banner = document.getElementById('updateBanner');
    if (banner) {
        banner.style.display = 'none';
    }
    removeVersionNotificationBadge();
    scheduleUpdateCheck(0, 0);
}

function stopStartupUpdateCheck() {
    updateCheckStopped = true;
    clearTimeout(updateCheckTimer);
    updateCheckTimer = null;
}

/**
 * delayMs 뒤 확인한다. 설정이 꺼졌거나, 배너를 이미 띄웠거나(pendingUpdate), 사용자가 닫았으면 시도하지 않는다.
 * @param {number} retryIndex - 다음 실패 시 쓸 UPDATE_CHECK_RETRY_DELAYS_MS 위치
 */
function scheduleUpdateCheck(delayMs, retryIndex) {
    if (updateCheckStopped) {
        return;
    }
    clearTimeout(updateCheckTimer);
    updateCheckTimer = setTimeout(function() {
        updateCheckTimer = null;
        if (updateCheckStopped || updateBannerDismissed || pendingUpdate) {
            return;
        }
        if (!isAutoUpdateCheckEnabled()) {
            console.info('[Version] Auto update check is disabled in preferences, skipping');
            return;
        }
        checkForUpdatesInBackground(retryIndex);
    }, delayMs);
}

/**
 * Eclipse 설정의 '시작 시 자동 업데이트 확인' 값. 읽지 못하면 켜진 것으로 본다.
 */
function isAutoUpdateCheckEnabled() {
    if (typeof davisGetRuntimePreferences !== 'function') {
        return true;
    }
    try {
        var prefs = JSON.parse(davisGetRuntimePreferences() || '{}');
        return prefs.auto_update_check !== false;
    } catch (e) {
        console.warn('[Version] Failed to get runtime preferences:', e);
        return true;
    }
}

/**
 * Check for updates in background (without opening popup)
 * Shows banner if update is available.
 * 네트워크 오류·타임아웃·5xx 면 UPDATE_CHECK_RETRY_DELAYS_MS 간격으로 다시 시도한다.
 *
 * @param {number} [retryIndex] - 다음 실패 시 쓸 재시도 간격 위치(첫 시도는 0)
 */
function checkForUpdatesInBackground(retryIndex) {
    retryIndex = retryIndex || 0;
    console.info('[Version] Background update check started');

    var runtimeUrl = '';
    try {
        if (typeof getRuntimeUrl === 'function') {
            runtimeUrl = getRuntimeUrl();
        }
    } catch (e) {
        console.error('[Version] Failed to get runtime URL:', e);
    }
    if (!runtimeUrl) {
        runtimeUrl = 'http://localhost:8000';
    }

    // Get stable_only setting from Eclipse Preferences
    var stableOnly = true;
    if (typeof davisGetRuntimePreferences === 'function') {
        try {
            var prefs = JSON.parse(davisGetRuntimePreferences() || '{}');
            stableOnly = prefs.stable_only !== false;
            console.info('[Version] stable_only setting: ' + stableOnly);
        } catch (e) {
            console.warn('[Version] Failed to get stable_only setting:', e);
        }
    }

    var xhr = new XMLHttpRequest();
    xhr.open('GET', runtimeUrl + '/updates/check?stable_only=' + stableOnly, true);
    xhr.timeout = 10000;

    // 오류·타임아웃은 readystatechange(readyState 4, status 0) 와 error/timeout 이벤트가 함께 오므로 한 번만 처리한다.
    var settled = false;
    function finish(status) {
        if (settled) {
            return;
        }
        settled = true;

        if (status === 200) {
            try {
                var data = JSON.parse(xhr.responseText);
                console.info('[Version] Background check result: update_available=' + data.update_available);

                if (data.update_available && !updateBannerDismissed) {
                    pendingUpdate = data;
                    showUpdateBanner(data);
                }
            } catch (e) {
                console.error('[Version] Background check parse error:', e);
            }
            return;
        }

        // 0: 런타임 미준비(연결 거부)·타임아웃, 5xx: 런타임 내부 오류. 4xx 는 다시 시도해도 같으므로 멈춘다.
        var isRetryable = status === 0 || status >= 500;
        if (isRetryable && retryIndex < UPDATE_CHECK_RETRY_DELAYS_MS.length) {
            console.warn('[Version] Background check failed (status ' + status + '), retry ' + (retryIndex + 1) + '/' + UPDATE_CHECK_RETRY_DELAYS_MS.length);
            scheduleUpdateCheck(UPDATE_CHECK_RETRY_DELAYS_MS[retryIndex], retryIndex + 1);
        } else {
            console.warn('[Version] Background check stopped (status ' + status + ')');
        }
    }

    xhr.onreadystatechange = function() {
        if (xhr.readyState === 4) {
            finish(xhr.status);
        }
    };
    xhr.onerror = function() {
        finish(0);
    };
    xhr.ontimeout = function() {
        finish(0);
    };

    xhr.send();
}

// =============================================================================
// Download Progress Functions
// =============================================================================

var downloadInProgress = false;
var currentDownloadVersion = null;

/**
 * Start downloading the update
 * IDE 주도 업데이트 아키텍처: Java UpdateManager를 통해 다운로드/설치 수행
 */
function startDownload(event) {
    // 이벤트 버블링 방지 (IE 호환)
    var e = event || window.event;
    if (e && e.stopPropagation) {
        e.stopPropagation();
    }

    console.info('[Download] startDownload() called - delegating to Java UpdateManager');

    // IDE 주도 업데이트: Java의 UpdateManager를 통해 다운로드/설치 수행
    if (typeof davisStartUpdate === 'function') {
        console.info('[Download] Calling davisStartUpdate()');
        davisStartUpdate();
        // 배너 닫기
        closeVersionPopup();
    } else {
        console.warn('[Download] davisStartUpdate not available, fallback to preferences');
        openUpdatePage();
    }
}

/**
 * Cancel the download
 */
function cancelDownload() {
    if (!downloadInProgress) {
        console.warn('[Download] No download in progress');
        return;
    }

    var runtimeUrl = '';
    try {
        if (typeof getRuntimeUrl === 'function') {
            runtimeUrl = getRuntimeUrl();
        }
    } catch (e) {
        console.error('[Download] Failed to get runtime URL:', e);
    }
    if (!runtimeUrl) {
        runtimeUrl = 'http://localhost:8000';
    }

    console.info('[Download] Cancelling download...');

    var xhr = new XMLHttpRequest();
    xhr.open('POST', runtimeUrl + '/updates/cancel', true);
    xhr.timeout = 10000;

    xhr.onreadystatechange = function() {
        if (xhr.readyState === 4 && xhr.status === 200) {
            console.info('[Download] Download cancel requested');
        }
    };

    xhr.send();
}

/**
 * Handle download progress WebSocket message
 * Called from Eclipse when download_progress received
 */
function handleDownloadProgress(data) {
    if (!data || !data.data) return;

    var progress = data.data;
    console.info('[Download] Progress: ' + progress.status + ' ' + progress.progress_percent + '%');

    // Update UI based on status
    switch (progress.status) {
        case 'downloading':
            downloadInProgress = true;
            updateDownloadProgressUI(progress);
            break;
        case 'verifying':
            updateDownloadStatusText('체크섬 검증 중...');
            break;
        case 'completed':
            downloadInProgress = false;
            showDownloadComplete(progress);
            break;
        case 'failed':
            downloadInProgress = false;
            showDownloadError(progress.error || '다운로드 실패');
            break;
        case 'cancelled':
            downloadInProgress = false;
            hideDownloadProgressUI();
            break;
    }
}

var downloadStatusPollInterval = null;

/**
 * Show download progress UI in update section
 */
function showDownloadProgressUI(version) {
    var container = document.getElementById('updateSection');
    if (!container) return;

    // IE11 호환: 인라인 스타일 사용
    var sectionStyle = 'margin-bottom: 16px;';
    var titleStyle = 'font-size: 11px; font-weight: 600; color: #718096; text-transform: uppercase; letter-spacing: 0.5px; margin-bottom: 8px; padding-bottom: 4px; border-bottom: 1px solid #4a5568;';
    var btnSecondaryStyle = 'padding: 10px 16px; border-radius: 6px; font-size: 13px; cursor: pointer; border: 1px solid #718096; background: #4a5568; color: #e2e8f0; font-weight: 500;';

    container.innerHTML = '<div class="version-info-section" style="' + sectionStyle + '">' +
        '<div class="version-section-title" style="' + titleStyle + '">다운로드 중</div>' +
        '<div class="download-progress-container" style="padding: 16px 0;">' +
        '<div class="download-version" style="font-size: 14px; font-weight: 500; color: #e2e8f0; margin-bottom: 12px;">버전 ' + (version || '') + '</div>' +
        '<div class="download-progress-bar-wrapper" style="width: 100%; height: 8px; background: #2d3748; border-radius: 4px; overflow: hidden; margin-bottom: 8px;">' +
        '<div class="download-progress-bar" id="downloadProgressBar" style="width: 0%; height: 100%; background: #3182ce; border-radius: 4px;"></div>' +
        '</div>' +
        '<div class="download-progress-info" style="font-size: 12px; color: #a0aec0;">' +
        '<span id="downloadProgressText" style="font-weight: 500; color: #63b3ed;">0%</span>' +
        '<span id="downloadSpeedText" style="color: #718096; margin-left: 10px;"></span>' +
        '</div>' +
        '<div class="download-eta" id="downloadEta" style="font-size: 11px; color: #718096; margin-top: 4px; text-align: right;"></div>' +
        '</div>' +
        '<div class="version-actions" style="margin-top: 12px;">' +
        '<button class="version-btn secondary" onclick="cancelDownload()" style="' + btnSecondaryStyle + '">취소</button>' +
        '</div>' +
        '</div>';

    // Start polling for download status
    startDownloadStatusPolling();
}

/**
 * Poll download status from server
 */
function startDownloadStatusPolling() {
    if (downloadStatusPollInterval) {
        clearInterval(downloadStatusPollInterval);
    }

    var runtimeUrl = '';
    try {
        if (typeof getRuntimeUrl === 'function') {
            runtimeUrl = getRuntimeUrl();
        }
    } catch (e) {}
    if (!runtimeUrl) {
        runtimeUrl = 'http://localhost:8000';
    }

    // Poll every 500ms
    downloadStatusPollInterval = setInterval(function() {
        var xhr = new XMLHttpRequest();
        xhr.open('GET', runtimeUrl + '/updates/status', true);
        xhr.timeout = 5000;

        xhr.onreadystatechange = function() {
            if (xhr.readyState === 4 && xhr.status === 200) {
                try {
                    var data = JSON.parse(xhr.responseText);
                    handleDownloadStatusPoll(data);
                } catch (e) {
                    console.error('[Download] Poll parse error:', e);
                }
            }
        };

        xhr.send();
    }, 500);

    console.info('[Download] Status polling started');
}

/**
 * Handle polled download status
 */
function handleDownloadStatusPoll(data) {
    if (!data) return;

    switch (data.status) {
        case 'downloading':
            updateDownloadProgressUI(data);
            break;
        case 'completed':
            stopDownloadStatusPolling();
            downloadInProgress = false;
            showDownloadComplete(data);
            break;
        case 'failed':
            stopDownloadStatusPolling();
            downloadInProgress = false;
            showDownloadError(data.error || '다운로드 실패');
            break;
        case 'idle':
            // Still waiting to start
            break;
    }
}

/**
 * Stop polling download status
 */
function stopDownloadStatusPolling() {
    if (downloadStatusPollInterval) {
        clearInterval(downloadStatusPollInterval);
        downloadStatusPollInterval = null;
        console.info('[Download] Status polling stopped');
    }
}

/**
 * Update download progress UI
 */
function updateDownloadProgressUI(progress) {
    var progressBar = document.getElementById('downloadProgressBar');
    var progressText = document.getElementById('downloadProgressText');
    var speedText = document.getElementById('downloadSpeedText');
    var etaText = document.getElementById('downloadEta');

    if (progressBar) {
        progressBar.style.width = progress.progress_percent + '%';
    }

    if (progressText) {
        progressText.textContent = Math.round(progress.progress_percent) + '%';
    }

    if (speedText && progress.download_speed_bps > 0) {
        speedText.textContent = formatSpeed(progress.download_speed_bps);
    }

    if (etaText && progress.eta_seconds !== null && progress.eta_seconds !== undefined) {
        etaText.textContent = '남은 시간: ' + formatEta(progress.eta_seconds);
    }
}

/**
 * Update download status text
 */
function updateDownloadStatusText(text) {
    var progressText = document.getElementById('downloadProgressText');
    if (progressText) {
        progressText.textContent = text;
    }
}

/**
 * Show download complete UI with install button
 */
function showDownloadComplete(progress) {
    var container = document.getElementById('updateSection');
    if (!container) return;

    currentDownloadVersion = progress.version;

    // IE11 호환: 인라인 스타일 사용
    var sectionStyle = 'margin-bottom: 16px;';
    var titleStyle = 'font-size: 11px; font-weight: 600; color: #718096; text-transform: uppercase; letter-spacing: 0.5px; margin-bottom: 8px; padding-bottom: 4px; border-bottom: 1px solid #4a5568;';
    var btnPrimaryStyle = 'padding: 10px 16px; border-radius: 6px; font-size: 13px; cursor: pointer; border: none; background: #3182ce; color: #ffffff; font-weight: 500;';
    var btnSecondaryStyle = 'padding: 10px 16px; border-radius: 6px; font-size: 13px; cursor: pointer; border: 1px solid #718096; background: #4a5568; color: #e2e8f0; font-weight: 500; margin-right: 8px;';

    container.innerHTML = '<div class="version-info-section" style="' + sectionStyle + '">' +
        '<div class="version-section-title" style="' + titleStyle + '">다운로드 완료</div>' +
        '<div class="download-complete-container" style="text-align: center; padding: 16px 12px;">' +
        '<div class="download-complete-icon" style="width: 48px; height: 48px; margin: 0 auto 12px; background: #48bb78; border-radius: 50%; line-height: 48px; font-size: 24px; color: #fff;">✓</div>' +
        '<div class="download-complete-text" style="font-size: 14px; font-weight: 500; color: #e2e8f0; margin-bottom: 8px;">버전 ' + (progress.version || '') + ' 다운로드 완료</div>' +
        '<div class="download-complete-hint" style="font-size: 12px; color: #718096;">설치 버튼을 클릭하여 업데이트를 적용하세요.</div>' +
        '</div>' +
        '<div class="version-actions" style="margin-top: 12px; text-align: center;">' +
        '<button class="version-btn secondary" onclick="closeVersionPopup()" style="' + btnSecondaryStyle + '">나중에</button>' +
        '<button class="version-btn primary" onclick="startInstall(event)" style="' + btnPrimaryStyle + '">설치</button>' +
        '</div>' +
        '</div>';

    // Hide update banner
    dismissUpdateBanner(false);
}

/**
 * Show download error
 */
function showDownloadError(message) {
    var container = document.getElementById('updateSection');
    if (!container) return;

    // IE11 호환: 인라인 스타일 사용
    var sectionStyle = 'margin-bottom: 16px;';
    var titleStyle = 'font-size: 11px; font-weight: 600; color: #718096; text-transform: uppercase; letter-spacing: 0.5px; margin-bottom: 8px; padding-bottom: 4px; border-bottom: 1px solid #4a5568;';
    var btnPrimaryStyle = 'padding: 10px 16px; border-radius: 6px; font-size: 13px; cursor: pointer; border: none; background: #3182ce; color: #ffffff; font-weight: 500; margin-right: 8px;';
    var btnSecondaryStyle = 'padding: 10px 16px; border-radius: 6px; font-size: 13px; cursor: pointer; border: 1px solid #718096; background: #4a5568; color: #e2e8f0; font-weight: 500;';

    container.innerHTML = '<div class="version-info-section" style="' + sectionStyle + '">' +
        '<div class="version-section-title" style="' + titleStyle + '">다운로드 오류</div>' +
        '<div class="download-error-container" style="text-align: center; padding: 24px 16px;">' +
        '<div class="download-error-icon" style="width: 48px; height: 48px; margin: 0 auto 12px; background: #f56565; border-radius: 50%; line-height: 48px; font-size: 24px; color: #fff;">✕</div>' +
        '<div class="download-error-text" style="font-size: 14px; color: #fc8181; margin-bottom: 8px;">' + escapeHtml(message) + '</div>' +
        '</div>' +
        '<div class="version-actions" style="margin-top: 12px; text-align: center;">' +
        '<button class="version-btn primary" onclick="startDownload(event)" style="' + btnPrimaryStyle + '">다시 시도</button>' +
        '<button class="version-btn secondary" onclick="closeVersionPopup()" style="' + btnSecondaryStyle + '">닫기</button>' +
        '</div>' +
        '</div>';
}

/**
 * Hide download progress UI
 */
function hideDownloadProgressUI() {
    // Re-render update section with original state
    if (pendingUpdate) {
        renderUpdateSection(pendingUpdate);
    }
}

/**
 * Format download speed
 */
function formatSpeed(bytesPerSecond) {
    if (bytesPerSecond < 1024) {
        return bytesPerSecond + ' B/s';
    } else if (bytesPerSecond < 1024 * 1024) {
        return (bytesPerSecond / 1024).toFixed(1) + ' KB/s';
    } else {
        return (bytesPerSecond / (1024 * 1024)).toFixed(1) + ' MB/s';
    }
}

/**
 * Format ETA in seconds to human readable format
 */
function formatEta(seconds) {
    if (seconds < 60) {
        return seconds + '초';
    } else if (seconds < 3600) {
        var mins = Math.floor(seconds / 60);
        var secs = seconds % 60;
        return mins + '분 ' + secs + '초';
    } else {
        var hours = Math.floor(seconds / 3600);
        var mins = Math.floor((seconds % 3600) / 60);
        return hours + '시간 ' + mins + '분';
    }
}

// =============================================================================
// Install Functions
// =============================================================================

var installInProgress = false;

/**
 * Start installing the downloaded update
 */
function startInstall(event) {
    // 이벤트 버블링 방지 (overlay 클릭 핸들러가 팝업을 닫는 것 방지)
    var e = event || window.event;
    if (e && e.stopPropagation) {
        e.stopPropagation();
    }

    if (installInProgress) {
        console.warn('[Install] Install already in progress');
        return;
    }

    var runtimeUrl = '';
    try {
        if (typeof getRuntimeUrl === 'function') {
            runtimeUrl = getRuntimeUrl();
        }
    } catch (e) {
        console.error('[Install] Failed to get runtime URL:', e);
    }
    if (!runtimeUrl) {
        runtimeUrl = 'http://localhost:8000';
    }

    console.info('[Install] Starting installation...');
    installInProgress = true;
    showInstallProgressUI('설치 준비 중...');

    var xhr = new XMLHttpRequest();
    xhr.open('POST', runtimeUrl + '/updates/install', true);
    xhr.timeout = 120000; // 2분 타임아웃

    xhr.onreadystatechange = function() {
        if (xhr.readyState === 4) {
            if (xhr.status === 200) {
                try {
                    var data = JSON.parse(xhr.responseText);
                    if (data.success) {
                        console.info('[Install] Install completed: ' + data.version);
                        showInstallComplete(data.version);
                    } else {
                        installInProgress = false;
                        showInstallError(data.message || '설치 실패');
                    }
                } catch (e) {
                    installInProgress = false;
                    console.error('[Install] Parse error:', e);
                    showInstallError('응답 파싱 오류');
                }
            } else if (xhr.status === 404) {
                // 구버전 Runtime - 설치 API 미지원
                installInProgress = false;
                console.info('[Install] API not available (404), show manual install guide');
                showManualInstallGuide();
            } else {
                installInProgress = false;
                try {
                    var error = JSON.parse(xhr.responseText);
                    showInstallError(error.detail ? error.detail.message : '설치 실패');
                } catch (e) {
                    showInstallError('설치 실패: HTTP ' + xhr.status);
                }
            }
        }
    };

    xhr.onerror = function() {
        installInProgress = false;
        showInstallError('네트워크 오류');
    };

    xhr.ontimeout = function() {
        installInProgress = false;
        showInstallError('설치 시간 초과');
    };

    xhr.send();
}

/**
 * Handle install progress WebSocket message
 */
function handleInstallProgress(data) {
    if (!data || !data.data) return;

    var progress = data.data;
    console.info('[Install] Progress: ' + progress.status + ' - ' + progress.message);

    switch (progress.status) {
        case 'preparing':
        case 'backing_up':
        case 'extracting':
        case 'installing':
        case 'updating_version':
            installInProgress = true;
            showInstallProgressUI(progress.message || progress.status);
            break;
        case 'restart_pending':
            installInProgress = false;
            showInstallComplete(progress.version);
            break;
        case 'completed':
            installInProgress = false;
            showInstallComplete(progress.version);
            break;
        case 'failed':
            installInProgress = false;
            showInstallError(progress.error || '설치 실패');
            break;
    }
}

/**
 * Show install progress UI
 */
function showInstallProgressUI(message) {
    var container = document.getElementById('updateSection');
    if (!container) return;

    // IE11 호환: 인라인 스타일 사용
    var sectionStyle = 'margin-bottom: 16px;';
    var titleStyle = 'font-size: 11px; font-weight: 600; color: #718096; text-transform: uppercase; letter-spacing: 0.5px; margin-bottom: 8px; padding-bottom: 4px; border-bottom: 1px solid #4a5568;';
    var spinnerStyle = 'width: 40px; height: 40px; margin: 0 auto 16px; border: 3px solid #2d3748; border-top-color: #63b3ed; border-radius: 50%; -webkit-animation: spin 1s linear infinite; animation: spin 1s linear infinite;';

    container.innerHTML = '<div class="version-info-section" style="' + sectionStyle + '">' +
        '<div class="version-section-title" style="' + titleStyle + '">설치 중</div>' +
        '<div class="install-progress-container" style="text-align: center; padding: 32px 16px;">' +
        '<div class="install-spinner" style="' + spinnerStyle + '"></div>' +
        '<div class="install-message" style="font-size: 14px; color: #a0aec0;">' + escapeHtml(message) + '</div>' +
        '</div>' +
        '</div>';
}

/**
 * Show install complete UI with restart button
 */
function showInstallComplete(version) {
    var container = document.getElementById('updateSection');
    if (!container) return;

    // IE11 호환: 인라인 스타일 사용
    var sectionStyle = 'margin-bottom: 16px;';
    var titleStyle = 'font-size: 11px; font-weight: 600; color: #718096; text-transform: uppercase; letter-spacing: 0.5px; margin-bottom: 8px; padding-bottom: 4px; border-bottom: 1px solid #4a5568;';
    var btnPrimaryStyle = 'padding: 10px 16px; border-radius: 6px; font-size: 13px; cursor: pointer; border: none; background: #3182ce; color: #ffffff; font-weight: 500;';
    var btnSecondaryStyle = 'padding: 10px 16px; border-radius: 6px; font-size: 13px; cursor: pointer; border: 1px solid #718096; background: #4a5568; color: #e2e8f0; font-weight: 500; margin-right: 8px;';

    container.innerHTML = '<div class="version-info-section" style="' + sectionStyle + '">' +
        '<div class="version-section-title" style="' + titleStyle + '">설치 완료</div>' +
        '<div class="install-complete-container" style="text-align: center; padding: 24px 16px;">' +
        '<div class="install-complete-icon" style="width: 48px; height: 48px; margin: 0 auto 12px; background: #48bb78; border-radius: 50%; line-height: 48px; font-size: 24px; color: #fff;">✓</div>' +
        '<div class="install-complete-text" style="font-size: 14px; font-weight: 500; color: #e2e8f0; margin-bottom: 8px;">버전 ' + (version || '') + ' 설치 완료</div>' +
        '<div class="install-complete-hint" style="font-size: 12px; color: #718096;">리로드 후 업데이트가 적용됩니다.</div>' +
        '</div>' +
        '<div class="version-actions" style="margin-top: 12px; text-align: center;">' +
        '<button class="version-btn secondary" onclick="closeVersionPopup()" style="' + btnSecondaryStyle + '">나중에</button>' +
        '<button class="version-btn primary" onclick="requestRestart(event)" style="' + btnPrimaryStyle + '">리로드</button>' +
        '</div>' +
        '</div>';
}

/**
 * Show install error
 */
function showInstallError(message) {
    var container = document.getElementById('updateSection');
    if (!container) return;

    // IE11 호환: 인라인 스타일 사용
    var sectionStyle = 'margin-bottom: 16px;';
    var titleStyle = 'font-size: 11px; font-weight: 600; color: #718096; text-transform: uppercase; letter-spacing: 0.5px; margin-bottom: 8px; padding-bottom: 4px; border-bottom: 1px solid #4a5568;';
    var btnPrimaryStyle = 'padding: 10px 16px; border-radius: 6px; font-size: 13px; cursor: pointer; border: none; background: #3182ce; color: #ffffff; font-weight: 500; margin-right: 8px;';
    var btnSecondaryStyle = 'padding: 10px 16px; border-radius: 6px; font-size: 13px; cursor: pointer; border: 1px solid #718096; background: #4a5568; color: #e2e8f0; font-weight: 500;';

    container.innerHTML = '<div class="version-info-section" style="' + sectionStyle + '">' +
        '<div class="version-section-title" style="' + titleStyle + '">설치 오류</div>' +
        '<div class="install-error-container" style="text-align: center; padding: 24px 16px;">' +
        '<div class="install-error-icon" style="width: 48px; height: 48px; margin: 0 auto 12px; background: #f56565; border-radius: 50%; line-height: 48px; font-size: 24px; color: #fff;">✕</div>' +
        '<div class="install-error-text" style="font-size: 14px; color: #fc8181; margin-bottom: 8px;">' + escapeHtml(message) + '</div>' +
        '</div>' +
        '<div class="version-actions" style="margin-top: 12px; text-align: center;">' +
        '<button class="version-btn primary" onclick="startInstall(event)" style="' + btnPrimaryStyle + '">다시 시도</button>' +
        '<button class="version-btn secondary" onclick="closeVersionPopup()" style="' + btnSecondaryStyle + '">닫기</button>' +
        '</div>' +
        '</div>';
}

/**
 * Show manual install guide (fallback for old Runtime versions)
 */
function showManualInstallGuide() {
    var container = document.getElementById('updateSection');
    if (!container) return;

    // IE11 호환: 인라인 스타일 사용
    var sectionStyle = 'margin-bottom: 16px;';
    var titleStyle = 'font-size: 11px; font-weight: 600; color: #718096; text-transform: uppercase; letter-spacing: 0.5px; margin-bottom: 8px; padding-bottom: 4px; border-bottom: 1px solid #4a5568;';
    var btnPrimaryStyle = 'padding: 10px 16px; border-radius: 6px; font-size: 13px; cursor: pointer; border: none; background: #3182ce; color: #ffffff; font-weight: 500;';

    container.innerHTML = '<div class="version-info-section" style="' + sectionStyle + '">' +
        '<div class="version-section-title" style="' + titleStyle + '">수동 설치 필요</div>' +
        '<div class="manual-install-container" style="text-align: center; padding: 24px 16px;">' +
        '<div class="manual-install-icon" style="margin-bottom: 12px;">' + SVG.info + '</div>' +
        '<div class="manual-install-text" style="font-size: 14px; color: #e2e8f0; margin-bottom: 12px;">현재 AXGentic Code 버전에서는 자동 설치를 지원하지 않습니다.</div>' +
        '<div class="manual-install-hint" style="font-size: 12px; color: #a0aec0; line-height: 1.6;">다운로드된 파일은 ~/.davis-code/downloads 폴더에 있습니다.<br>수동으로 압축을 해제하고 Runtime을 교체해주세요.</div>' +
        '</div>' +
        '<div class="version-actions" style="margin-top: 12px; text-align: center;">' +
        '<button class="version-btn primary" onclick="closeVersionPopup()" style="' + btnPrimaryStyle + '">확인</button>' +
        '</div>' +
        '</div>';
}

/**
 * Request runtime restart
 */
function requestRestart(event) {
    // 이벤트 버블링 방지 (IE 호환)
    var e = event || window.event;
    if (e && e.stopPropagation) {
        e.stopPropagation();
    }

    var runtimeUrl = '';
    try {
        if (typeof getRuntimeUrl === 'function') {
            runtimeUrl = getRuntimeUrl();
        }
    } catch (e) {
        console.error('[Restart] Failed to get runtime URL:', e);
    }
    if (!runtimeUrl) {
        runtimeUrl = 'http://localhost:8000';
    }

    console.info('[Restart] Requesting restart...');
    showRestartingUI();

    var xhr = new XMLHttpRequest();
    xhr.open('POST', runtimeUrl + '/updates/restart', true);
    xhr.timeout = 10000;

    xhr.onreadystatechange = function() {
        if (xhr.readyState === 4) {
            if (xhr.status === 200) {
                console.info('[Restart] Restart initiated');
                // Runtime will restart, connection will be lost
            } else {
                console.error('[Restart] Restart failed: HTTP ' + xhr.status);
                showInstallError('리로드 요청 실패');
            }
        }
    };

    xhr.onerror = function() {
        // Connection lost is expected during restart
        console.info('[Restart] Connection lost (expected during restart)');
    };

    xhr.send();
}

/**
 * Show restarting UI
 */
function showRestartingUI() {
    var container = document.getElementById('updateSection');
    if (!container) return;

    // IE11 호환: 인라인 스타일 사용
    var sectionStyle = 'margin-bottom: 16px;';
    var titleStyle = 'font-size: 11px; font-weight: 600; color: #718096; text-transform: uppercase; letter-spacing: 0.5px; margin-bottom: 8px; padding-bottom: 4px; border-bottom: 1px solid #4a5568;';
    var spinnerStyle = 'width: 40px; height: 40px; margin: 0 auto 16px; border: 3px solid #2d3748; border-top-color: #fbbf24; border-radius: 50%; -webkit-animation: spin 1s linear infinite; animation: spin 1s linear infinite;';

    container.innerHTML = '<div class="version-info-section" style="' + sectionStyle + '">' +
        '<div class="version-section-title" style="' + titleStyle + '">리로드 중</div>' +
        '<div class="restart-container" style="text-align: center; padding: 32px 16px;">' +
        '<div class="restart-spinner" style="' + spinnerStyle + '"></div>' +
        '<div class="restart-message" id="restartMessage" style="font-size: 14px; color: #fbbf24; margin-bottom: 8px;">Runtime을 리로드하고 있습니다...</div>' +
        '<div class="restart-hint" id="restartHint" style="font-size: 12px; color: #718096;">잠시 후 자동으로 재연결됩니다.</div>' +
        '</div>' +
        '</div>';

    // Start polling for server availability after a short delay
    setTimeout(function() {
        pollServerAndReconnect();
    }, 2000);
}

/**
 * Poll server health and automatically reconnect when available
 */
function pollServerAndReconnect() {
    var runtimeUrl = '';
    try {
        if (typeof getRuntimeUrl === 'function') {
            runtimeUrl = getRuntimeUrl();
        }
    } catch (e) {
        console.error('[Reconnect] Failed to get runtime URL:', e);
    }
    if (!runtimeUrl) {
        runtimeUrl = 'http://localhost:8000';
    }

    var maxAttempts = 30;
    var attemptCount = 0;
    var pollInterval = 1000;

    function checkServer() {
        attemptCount++;
        console.info('[Reconnect] Checking server availability (attempt ' + attemptCount + '/' + maxAttempts + ')');

        var hintEl = document.getElementById('restartHint');
        if (hintEl) {
            hintEl.textContent = '재연결 시도 중... (' + attemptCount + '/' + maxAttempts + ')';
        }

        var xhr = new XMLHttpRequest();
        xhr.open('GET', runtimeUrl + '/health', true);
        xhr.timeout = 3000;

        xhr.onreadystatechange = function() {
            if (xhr.readyState === 4) {
                if (xhr.status === 200) {
                    console.info('[Reconnect] Server is back online');
                    onServerAvailable();
                } else if (attemptCount < maxAttempts) {
                    setTimeout(checkServer, pollInterval);
                } else {
                    onReconnectFailed();
                }
            }
        };

        xhr.onerror = function() {
            if (attemptCount < maxAttempts) {
                setTimeout(checkServer, pollInterval);
            } else {
                onReconnectFailed();
            }
        };

        xhr.ontimeout = function() {
            if (attemptCount < maxAttempts) {
                setTimeout(checkServer, pollInterval);
            } else {
                onReconnectFailed();
            }
        };

        xhr.send();
    }

    function onServerAvailable() {
        var msgEl = document.getElementById('restartMessage');
        var hintEl = document.getElementById('restartHint');
        if (msgEl) msgEl.textContent = '서버가 다시 시작되었습니다!';
        if (hintEl) hintEl.textContent = '재연결 중...';

        // Close popup and call Java to reconnect
        setTimeout(function() {
            closeVersionPopup();
            if (typeof davisRetryConnection === 'function') {
                console.info('[Reconnect] Calling davisRetryConnection()');
                davisRetryConnection();
            }
        }, 500);
    }

    function onReconnectFailed() {
        console.error('[Reconnect] Server did not come back after ' + maxAttempts + ' attempts');
        var container = document.getElementById('updateSection');
        if (container) {
            // IE11 호환: 인라인 스타일 사용
            var sectionStyle = 'margin-bottom: 16px;';
            var titleStyle = 'font-size: 11px; font-weight: 600; color: #718096; text-transform: uppercase; letter-spacing: 0.5px; margin-bottom: 8px; padding-bottom: 4px; border-bottom: 1px solid #4a5568;';
            var btnPrimaryStyle = 'padding: 10px 16px; border-radius: 6px; font-size: 13px; cursor: pointer; border: none; background: #3182ce; color: #ffffff; font-weight: 500; margin-right: 8px;';
            var btnSecondaryStyle = 'padding: 10px 16px; border-radius: 6px; font-size: 13px; cursor: pointer; border: 1px solid #718096; background: #4a5568; color: #e2e8f0; font-weight: 500;';

            container.innerHTML = '<div class="version-info-section" style="' + sectionStyle + '">' +
                '<div class="version-section-title" style="' + titleStyle + '">재연결 실패</div>' +
                '<div class="restart-container" style="text-align: center; padding: 32px 16px;">' +
                '<div class="restart-message" style="font-size: 14px; color: #f56565; margin-bottom: 8px;">서버에 연결할 수 없습니다.</div>' +
                '<div class="restart-hint" style="font-size: 12px; color: #718096;">수동으로 다시 연결하거나 채팅 뷰를 다시 열어주세요.</div>' +
                '</div>' +
                '<div class="version-actions" style="margin-top: 12px; text-align: center;">' +
                '<button class="version-btn primary" onclick="retryReconnect()" style="' + btnPrimaryStyle + '">다시 시도</button>' +
                '<button class="version-btn" onclick="closeVersionPopup()" style="' + btnSecondaryStyle + '">닫기</button>' +
                '</div>' +
                '</div>';
        }
    }

    // Start polling
    checkServer();
}

/**
 * Retry reconnection manually
 */
function retryReconnect() {
    var container = document.getElementById('updateSection');
    if (container) {
        // IE11 호환: 인라인 스타일 사용
        var sectionStyle = 'margin-bottom: 16px;';
        var titleStyle = 'font-size: 11px; font-weight: 600; color: #718096; text-transform: uppercase; letter-spacing: 0.5px; margin-bottom: 8px; padding-bottom: 4px; border-bottom: 1px solid #4a5568;';
        var spinnerStyle = 'width: 40px; height: 40px; margin: 0 auto 16px; border: 3px solid #2d3748; border-top-color: #63b3ed; border-radius: 50%; -webkit-animation: spin 1s linear infinite; animation: spin 1s linear infinite;';

        container.innerHTML = '<div class="version-info-section" style="' + sectionStyle + '">' +
            '<div class="version-section-title" style="' + titleStyle + '">재연결 중</div>' +
            '<div class="restart-container" style="text-align: center; padding: 32px 16px;">' +
            '<div class="restart-spinner" style="' + spinnerStyle + '"></div>' +
            '<div class="restart-message" id="restartMessage" style="font-size: 14px; color: #a0aec0; margin-bottom: 8px;">서버 연결을 확인하고 있습니다...</div>' +
            '<div class="restart-hint" id="restartHint" style="font-size: 12px; color: #718096;">잠시만 기다려주세요.</div>' +
            '</div>' +
            '</div>';
    }
    pollServerAndReconnect();
}

// ========== Davis Progress Indicator (davis-progress 인라인 마운트) ==========
// 메시지마다 새 davis-progress 인스턴스를 만들어 .taz-thinking 컨테이너 안에 마운트한다.
// .taz-thinking 클래스명은 기존 selector 호환을 위해 유지.

function createDavisingContainer() {
    var el = document.createElement('div');
    el.className = 'taz-thinking';
    return el;
}

function attachDavisProgress(container) {
    var instance = mountDavisProgress(container, {
        initialMode: __davisStreamingMode === 'idle' ? 'requesting' : __davisStreamingMode,
        initialHint: __davisStreamingHint
    });
    container.__davisInstance = instance;
    __davisStreamingInstance = instance;
    __davisStreamingContainer = container;
    return instance;
}

function detachDavisProgress(container) {
    if (!container) return;
    var instance = container.__davisInstance;
    if (instance && typeof instance.destroy === 'function') {
        try { instance.destroy(); } catch (e) { /* swallow */ }
    }
    container.__davisInstance = null;
    if (__davisStreamingContainer === container) {
        __davisStreamingInstance = null;
        __davisStreamingContainer = null;
    }
}

function showDavisingIndicator(messageElement) {
    removeDavisingIndicator(messageElement);
    var container = createDavisingContainer();
    messageElement.appendChild(container);
    // HIL 취소 후 재개 스트림: interrupted 라벨은 항상 턴 맨 끝 유지.
    // 인디케이터를 끝에 붙였으므로 라벨을 그 뒤로 되돌린다 — appendTurnNode가
    // 인디케이터 앞에 콘텐츠를 삽입하므로 재개 콘텐츠는 라벨 위에 쌓인다.
    var interruptedLabel = messageElement.querySelector(':scope > .cc-interrupted-label');
    if (interruptedLabel) {
        messageElement.appendChild(interruptedLabel);
    }
    attachDavisProgress(container);
    scheduleAssistantRailRefresh(messageElement);
}

function removeDavisingIndicator(messageElement) {
    if (!messageElement) return;
    var existing = messageElement.querySelector('.taz-thinking');
    if (!existing) return;
    detachDavisProgress(existing);
    existing.remove();
    scheduleAssistantRailRefresh(messageElement);
}

// ========== Permission Mode (DC-654: default / plan / acceptEdits) ==========

var PERMISSION_MODE_META = {
    'default':     { icon: '⚡', label: 'default',     desc: '편집 전 승인을 요청' },
    'plan':        { icon: '🔒', label: 'plan',        desc: '코드를 탐색하고 편집 전 계획을 수립' },
    'acceptEdits': { icon: '</>', label: 'acceptEdits', desc: '파일 편집 도구를 자동으로 승인' },
    'bypassPermissions': { icon: '⚠', label: 'bypass', desc: '승인 창 없이 진행 (관리자 경계는 그대로)' }
};
var currentPermissionMode = 'default';
// Runtime 이 workspace_sync 응답으로 알린다. 모르는 동안은 쓸 수 없는 것으로 본다.
// 진입 확인(첫 켜기 시 책임 확인)은 Java 쪽(SetPermissionModeFunction)이 네이티브
// 다이얼로그로 프로세스(IDE 세션)당 한 번 받는다. 웹뷰는 Java·Runtime 이 거절하면
// 되돌리는 역할만 한다.
var bypassAllowed = false;
// Runtime 이 확정한 마지막 모드 — 전환이 거부되면 이 값으로 되돌린다.
var confirmedPermissionMode = 'default';
// 지금 보낸 bypass 전환이 순환(Shift+Tab)에서 왔는지 — 확인 거절 시 bypass 자리를
// 건너뛰고 다음 모드로 넘어가야 하는지를 가른다.
var bypassTransitionFromCycle = false;

function permissionModeOrder() {
    return bypassAllowed
        ? ['default', 'plan', 'acceptEdits', 'bypassPermissions']
        : ['default', 'plan', 'acceptEdits'];
}

/**
 * 입력창 바로 위에 끼워 넣는다 — `#input-container` 안이 아니라 그 앞이다.
 *
 * 입력창은 textarea 위에 `.chat-input-highlight` 미러를 absolute top:0 으로 겹친 2겹
 * 구조라, 컨테이너 안에 요소를 넣으면 textarea 만 밀려 글자와 커서가 어긋난다.
 */
function insertAboveInputContainer(el) {
    var container = document.getElementById('input-container');
    if (!container || !container.parentNode) return false;
    container.parentNode.insertBefore(el, container);
    return true;
}

function setBypassBanner(show) {
    var banner = document.getElementById('bypass-banner');
    if (show && !banner) {
        banner = document.createElement('div');
        banner.id = 'bypass-banner';
        banner.className = 'bypass-banner';
        banner.setAttribute('role', 'status');
        banner.innerHTML = '<span aria-hidden="true">⚠</span><span>bypass 모드 — 승인 창 없이 실행합니다</span>';
        insertAboveInputContainer(banner);
    } else if (!show && banner && banner.parentNode) {
        banner.parentNode.removeChild(banner);
    }
}

function setModeNotice(text) {
    var notice = document.getElementById('mode-notice');
    if (text && !notice) {
        notice = document.createElement('div');
        notice.id = 'mode-notice';
        notice.className = 'mode-notice';
        notice.setAttribute('role', 'alert');
        // 띠와 같은 이유로 입력창 밖에 둔다(2겹 구조를 건드리지 않는다).
        insertAboveInputContainer(notice);
    }
    if (text && notice) {
        notice.textContent = text;
    } else if (!text && notice && notice.parentNode) {
        notice.parentNode.removeChild(notice);
    }
}

// Called from Java (ChatContentView) when runtime reports whether bypass is allowed
window.davisOnBypassAllowedChanged = function(allowed) {
    bypassAllowed = allowed === true;
    var option = document.getElementById('permission-mode-option-bypass');
    if (option) option.style.display = bypassAllowed ? '' : 'none';
    if (bypassAllowed) return;
    bypassTransitionFromCycle = false;
    // 표시만 되돌리지 않는다 — Runtime 세션은 아직 bypass 라, 화면만 기본 모드로 바꾸면
    // 승인 없이 실행되는데 기본 모드로 보이는 상태가 된다. 전환을 실제로 요청하고
    // 표시는 Runtime 이 확정한 permission_mode_changed 를 따른다.
    if (confirmedPermissionMode === 'bypassPermissions' && typeof davisSetPermissionMode === 'function') {
        davisSetPermissionMode('default');
    }
};

// Called from Java — Runtime 이 거부했을 때, 또는 Java 쪽 게이트(화이트리스트·관리자
// 허용·진입 확인)가 거부했을 때
window.davisOnPermissionModeRejected = function(reason, message) {
    // 진입 확인을 거절했다: 순환으로 왔으면 bypass 자리를 건너뛰어 다음 모드로 넘긴다.
    // 제자리에 두면 Shift+Tab 이 매번 bypass 에 걸려 같은 거절만 반복된다.
    if (reason === 'bypass_confirm_declined' && bypassTransitionFromCycle) {
        bypassTransitionFromCycle = false;
        var order = permissionModeOrder();
        var idx = order.indexOf('bypassPermissions');
        selectPermissionModeFromMenu(idx < 0 ? order[0] : order[(idx + 1) % order.length]);
        return;
    }
    bypassTransitionFromCycle = false;
    setModeNotice(message || '권한 모드를 바꾸지 못했습니다.');
    if (reason === 'bypass_not_allowed') {
        bypassAllowed = false;
        var option = document.getElementById('permission-mode-option-bypass');
        if (option) option.style.display = 'none';
    }
    // 되돌리면서 안내를 지우지 않는다 — 사용자가 사유를 읽기 전에 사라진다.
    window.davisOnPermissionModeChanged(confirmedPermissionMode, true);
};

function togglePermissionModePopup() {
    var popup = document.getElementById('permissionModePopup');
    if (!popup) return;
    var opening = popup.style.display === 'none';
    popup.style.display = opening ? '' : 'none';
}

/**
 * 메뉴에서 모드를 골랐다. 순환으로 보냈던 bypass 전환의 기록은 그 경로가 끝난 것으로
 * 본다 — 메뉴 선택이 마지막 의사 표시다.
 */
function selectPermissionModeFromMenu(mode) {
    bypassTransitionFromCycle = false;
    selectPermissionMode(mode);
}

function selectPermissionMode(mode) {
    if (!PERMISSION_MODE_META[mode]) return;
    // Runtime 이 허용한다고 말한 경우만 선택 가능 — 최종 권한은 Java 쪽 게이트다.
    if (mode === 'bypassPermissions' && !bypassAllowed) return;
    if (mode !== 'bypassPermissions') {
        // 다른 모드를 고르면 보냈던 bypass 전환의 기록은 끝난 것이다. 남아 있으면
        // 늦게 도착한 거절을 순환 거절로 읽혀 방금 고른 모드가 되돌려진다.
        bypassTransitionFromCycle = false;
    }
    setModeNotice(null);
    currentPermissionMode = mode;

    // Update button label and icon
    var meta = PERMISSION_MODE_META[mode];
    var iconEl = document.getElementById('permission-mode-icon');
    var labelEl = document.getElementById('permission-mode-label');
    if (iconEl) iconEl.textContent = meta.icon;
    if (labelEl) labelEl.textContent = meta.label;

    // Update button active state
    var btn = document.getElementById('permission-mode-btn');
    if (btn) {
        btn.classList.remove('permission-mode-active', 'permission-mode-active-plan',
            'permission-mode-active-acceptEdits', 'permission-mode-active-bypassPermissions');
        if (mode !== 'default') {
            btn.classList.add('permission-mode-active', 'permission-mode-active-' + mode);
        }
    }

    // Update input-container class for border/send-btn color
    var container = document.getElementById('input-container');
    if (container) {
        container.classList.remove('permission-mode-plan', 'permission-mode-acceptEdits',
            'permission-mode-bypassPermissions');
        if (mode !== 'default') {
            container.classList.add('permission-mode-' + mode);
        }
        setBypassBanner(mode === 'bypassPermissions');
    }

    // Update checkmarks in popup
    var options = document.querySelectorAll('#permissionModePopup .permission-mode-option');
    Array.prototype.slice.call(options).forEach(function(opt) {
        var check = opt.querySelector('.permission-mode-check');
        if (opt.getAttribute('data-mode') === mode) {
            opt.classList.add('permission-mode-selected');
            if (check) check.style.visibility = 'visible';
        } else {
            opt.classList.remove('permission-mode-selected');
            if (check) check.style.visibility = 'hidden';
        }
    });

    // Close popup
    var popup = document.getElementById('permissionModePopup');
    if (popup) popup.style.display = 'none';

    updateCodeActionButtonState();

    // Java 쪽(SetPermissionModeFunction)이 화이트리스트·관리자 허용·진입 확인을 거쳐
    // Runtime 으로 workspace/set_permission_mode 를 보낸다. 거부되면
    // davisOnPermissionModeRejected 로 와 화면을 되돌린다.
    if (typeof davisSetPermissionMode === 'function') {
        davisSetPermissionMode(mode);
    }
}

function cyclePermissionMode() {
    var order = permissionModeOrder();
    var idx = order.indexOf(currentPermissionMode);
    // 선택지에 없는 모드(허용이 꺼진 뒤의 bypass)에서는 맨 앞으로 돌아간다.
    var next = idx < 0 ? order[0] : order[(idx + 1) % order.length];
    // 보낸 전환이 거절(진입 확인 거절)되면 bypass 자리를 건너뛰어야 하므로
    // 들어온 경로를 남긴다.
    bypassTransitionFromCycle = (next === 'bypassPermissions');
    selectPermissionMode(next);
}

// Called from Java (ChatContentView) when runtime confirms permission_mode_changed
/**
 * Runtime 이 확정한 모드를 반영한다.
 *
 * `keepNotice` 는 거부 처리가 이전 모드로 되돌릴 때 쓴다 — 되돌리면서 안내를 지우면
 * 방금 보여 준 거부 사유가 그대로 사라진다.
 */
window.davisOnPermissionModeChanged = function(mode, keepNotice) {
    if (!PERMISSION_MODE_META[mode]) return;
    // Delegate to selectPermissionMode but skip the davisSetPermissionMode call
    // to avoid echo loop (runtime already confirmed the change).
    currentPermissionMode = mode;
    confirmedPermissionMode = mode;
    if (mode !== 'bypassPermissions' && !keepNotice) {
        setModeNotice(null);
    }
    var meta = PERMISSION_MODE_META[mode];

    var iconEl = document.getElementById('permission-mode-icon');
    var labelEl = document.getElementById('permission-mode-label');
    if (iconEl) iconEl.textContent = meta.icon;
    if (labelEl) labelEl.textContent = meta.label;

    var btn = document.getElementById('permission-mode-btn');
    if (btn) {
        btn.classList.remove('permission-mode-active', 'permission-mode-active-plan',
            'permission-mode-active-acceptEdits', 'permission-mode-active-bypassPermissions');
        if (mode !== 'default') {
            btn.classList.add('permission-mode-active', 'permission-mode-active-' + mode);
        }
    }

    var container = document.getElementById('input-container');
    if (container) {
        container.classList.remove('permission-mode-plan', 'permission-mode-acceptEdits',
            'permission-mode-bypassPermissions');
        if (mode !== 'default') {
            container.classList.add('permission-mode-' + mode);
        }
        setBypassBanner(mode === 'bypassPermissions');
    }

    var options = document.querySelectorAll('#permissionModePopup .permission-mode-option');
    Array.prototype.slice.call(options).forEach(function(opt) {
        var check = opt.querySelector('.permission-mode-check');
        if (opt.getAttribute('data-mode') === mode) {
            opt.classList.add('permission-mode-selected');
            if (check) check.style.visibility = 'visible';
        } else {
            opt.classList.remove('permission-mode-selected');
            if (check) check.style.visibility = 'hidden';
        }
    });

    updateCodeActionButtonState();
};

/** 팝업을 닫는다 — Esc·바깥 클릭 모두 같은 규칙이다. */
function dismissPermissionModePopup() {
    var popup = document.getElementById('permissionModePopup');
    if (!popup || popup.style.display === 'none') return;
    popup.style.display = 'none';
}

// Close permission mode popup on outside click
document.addEventListener('click', function(e) {
    var popup = document.getElementById('permissionModePopup');
    if (!popup || popup.style.display === 'none') return;
    var btn = document.getElementById('permission-mode-btn');
    if (!popup.contains(e.target) && !(btn && btn.contains(e.target))) {
        dismissPermissionModePopup();
    }
});

// Esc 로도 닫는다
document.addEventListener('keydown', function(e) {
    if (e.key !== 'Escape') return;
    dismissPermissionModePopup();
});

// ========== 이미지 미지원 모델 학습 ==========
// Java(ChatContentView)가 지금 LLM(provider, base_url)에서 이미지 미지원으로 학습된 모델 → 만료 시각
// (epoch ms)을 내려 준다. 선택 모델(오버라이드 또는 설정 모델)이 목록에 있으면 첨부 버튼을 막고
// 사유를 툴팁으로 보인다. 모델 선택은 이 웹뷰 상태라 판정도 여기서 한다.

var imageUnsupportedModels = {};       // 모델명 → 만료 시각(epoch ms)
var _imageAttachBlockedReason = '';    // '' = 첨부 허용. 클릭·붙여넣기 가드가 본다
var _imageAttachExpiryTimer = null;
var IMAGE_ATTACH_DEFAULT_TITLE = '이미지 첨부';

// 다음 요청에 실제로 쓰일 모델 — 버튼 라벨(updateModelSelectorButtonLabel)과 같은 기준.
function effectiveModelForImage() {
    var onlyOption = llmModelOptions.length === 1 ? llmModelOptions[0] : '';
    return currentSelectedModel || llmCurrentModelForSwitcher || onlyOption || '';
}

function imageUnsupportedReasonFor(model, now) {
    if (!model) return '';
    var expiresAt = imageUnsupportedModels[model];
    if (typeof expiresAt !== 'number' || expiresAt <= now) return '';
    return '현재 모델(' + model + ')은 이미지를 지원하지 않습니다.\n이미지를 보내려면 모델을 바꿔 주세요.';
}

function refreshImageAttachState() {
    var now = Date.now();
    _imageAttachBlockedReason = imageUnsupportedReasonFor(effectiveModelForImage(), now);
    var btn = document.getElementById('image-btn');
    if (btn) {
        if (_imageAttachBlockedReason) {
            btn.classList.add('image-btn-disabled');
            // disabled 대신 aria-disabled — disabled 버튼은 hover 툴팁(사유)이 뜨지 않는 환경이 있다
            btn.setAttribute('aria-disabled', 'true');
            btn.title = _imageAttachBlockedReason;
        } else {
            btn.classList.remove('image-btn-disabled');
            btn.removeAttribute('aria-disabled');
            btn.title = IMAGE_ATTACH_DEFAULT_TITLE;
        }
    }
    // TTL 만료 시각에 다시 계산해 첨부를 풀어 준다
    if (_imageAttachExpiryTimer) {
        clearTimeout(_imageAttachExpiryTimer);
        _imageAttachExpiryTimer = null;
    }
    var next = null;
    for (var m in imageUnsupportedModels) {
        var expiresAt = imageUnsupportedModels[m];
        if (typeof expiresAt === 'number' && expiresAt > now && (next === null || expiresAt < next)) {
            next = expiresAt;
        }
    }
    if (next !== null) {
        _imageAttachExpiryTimer = setTimeout(refreshImageAttachState, next - now + 50);
    }
}

// Java(ChatContentView) → JS: 학습·초기화·LLM 변경 때마다 push
window.davisSetImageUnsupportedModels = function(models) {
    imageUnsupportedModels = (models && typeof models === 'object') ? models : {};
    refreshImageAttachState();
};

// ========== DC-1322: Chat Model Selector ==========
// 채팅 요청별 모델 오버라이드. 개인/프로젝트 LLM 경계는 넘지 않는다(ADR-045 §3-4) —
// source=='personal'이면 제한 없이 개인 LLM 모델, source=='project'면 관리자가 정한
// allowed_models(csv) 안에서만 선택 가능. 허용 목록이 비면(fail-closed) 버튼 자체를 숨긴다.

var currentSelectedModel = null;    // null = 기본값("설정된 모델 사용")
var llmSourceForModelSwitcher = null; // 'personal' | 'project' | null(응답 전)
var llmAllowedModels = [];            // project 모드 허용 목록 (llm_config_status 응답)
var llmCurrentModelForSwitcher = '';  // personal 모드일 때 실제 적용 중인 모델명
var llmModelOptions = [];             // 팝업에 실제 표시할 목록 (source에 따라 결정)

function modelSwitcherEligible() {
    return llmSourceForModelSwitcher === 'personal' ||
        (llmSourceForModelSwitcher === 'project' && llmAllowedModels.length > 0);
}

// 팝업(툴바/슬래시) 공용 목록 구성. "설정된 모델 사용" 같은 안내 문구 항목은 두지 않고,
// 지금 실제로 적용 중인 모델을 목록 맨 앞의 실제 이름으로 노출한다. 그 항목의 내부 값은
// null(= 오버라이드 해제)이라 선택하면 기본값으로 돌아가지만, 화면엔 다른 모델과 똑같이
// 이름 그대로 보이고 체크 표시만으로 "지금 쓰는 모델"임을 구분한다.
function buildModelMenuOptions(query) {
    // 프로젝트 모드는 Runtime이 현재 적용 모델명을 안 주므로(허용 목록만 옴), 선택지가
    // 하나뿐이면 그게 곧 실제 사용 모델 — 버튼 라벨(updateModelSelectorButtonLabel)과 동일 기준.
    var current = llmCurrentModelForSwitcher || (llmModelOptions.length === 1 ? llmModelOptions[0] : '');
    var models = current
        ? [current].concat(llmModelOptions.filter(function(m) { return m !== current; }))
        : llmModelOptions.slice();
    if (query) {
        models = models.filter(function(m) { return m.toLowerCase().indexOf(query) !== -1; });
    }
    return models.map(function(m) {
        return { model: m === current ? null : m, label: m };
    });
}

function updateModelSelectorButtonVisibility() {
    var btn = document.getElementById('model-selector-btn');
    if (!btn) return;
    var eligible = modelSwitcherEligible();
    btn.style.display = eligible ? '' : 'none';
    if (!eligible && currentSelectedModel !== null) {
        // 더 이상 유효하지 않은 소스/허용목록 상태로 바뀌면 오버라이드 해제
        selectModel(null);
    }
}

// 버튼 라벨은 아이콘이 아니라 "지금 실제로 적용되는 모델명"을 항상 보여준다.
// 오버라이드 중이면 그 모델, 아니면 llmCurrentModelForSwitcher(설정된 실제 모델명).
// 프로젝트 모드는 Runtime이 현재 적용 모델명을 안 보내주므로(허용 목록만 옴), 선택지가
// 단 하나뿐이면 그게 곧 실제 사용 모델이라 그 이름을 그대로 보여준다.
function updateModelSelectorButtonLabel() {
    var labelEl = document.getElementById('model-selector-label');
    if (!labelEl) return;
    var onlyOption = llmModelOptions.length === 1 ? llmModelOptions[0] : '';
    labelEl.textContent = currentSelectedModel || llmCurrentModelForSwitcher || onlyOption || '모델 선택';
}

// Runtime → Java(ChatContentView) → JS: llm_config_status 응답 push
window.davisOnLlmConfigStatus = function(source, currentModel, allowedModelsArr) {
    var previousSource = llmSourceForModelSwitcher;
    llmSourceForModelSwitcher = source || null;
    llmCurrentModelForSwitcher = currentModel || '';
    llmAllowedModels = Array.isArray(allowedModelsArr) ? allowedModelsArr : [];

    if (llmSourceForModelSwitcher === 'project') {
        llmModelOptions = llmAllowedModels;
        if (previousSource === 'personal' ||
                (currentSelectedModel && llmModelOptions.indexOf(currentSelectedModel) === -1)) {
            selectModel(null);
        }
    } else if (llmSourceForModelSwitcher !== 'personal') {
        llmModelOptions = [];
        if (currentSelectedModel) selectModel(null);
    }
    // personal 모드 실제 모델 목록은 davisOnPersonalLlmModels 로 별도 도착(비동기 조회)

    updateModelSelectorButtonVisibility();
    updateModelSelectorButtonLabel();
    renderModelSelectorPopup();
    refreshImageAttachState();
};

// Runtime → Java(ChatContentView) → JS: llm_config_models 응답 push (personal 모드 전용)
window.davisOnPersonalLlmModels = function(modelsArr) {
    if (llmSourceForModelSwitcher !== 'personal') return;
    llmModelOptions = Array.isArray(modelsArr) ? modelsArr : [];
    if (currentSelectedModel && llmModelOptions.indexOf(currentSelectedModel) === -1) {
        selectModel(null);
    }
    updateModelSelectorButtonLabel();
    renderModelSelectorPopup();
    refreshImageAttachState();
};

function buildModelOptionRow(model, label, icon, desc, isDefault) {
    var row = document.createElement('div');
    row.className = 'model-selector-option' + (model === currentSelectedModel ? ' model-selector-selected' : '');
    row.onclick = function() { selectModel(model); };

    var iconEl = document.createElement('span');
    iconEl.className = 'model-selector-option-icon';
    iconEl.textContent = icon;
    row.appendChild(iconEl);

    var textEl = document.createElement('span');
    textEl.className = 'model-selector-option-text';
    var titleEl = document.createElement('span');
    titleEl.className = 'model-selector-option-title' + (isDefault ? ' model-selector-option-title-plain' : '');
    titleEl.textContent = label;
    textEl.appendChild(titleEl);
    if (desc) {
        var descEl = document.createElement('span');
        descEl.className = 'model-selector-option-desc';
        descEl.textContent = desc;
        textEl.appendChild(descEl);
    }
    row.appendChild(textEl);

    var checkEl = document.createElement('span');
    checkEl.className = 'model-selector-check';
    checkEl.textContent = model === currentSelectedModel ? '✓' : '';
    row.appendChild(checkEl);

    return row;
}

function renderModelSelectorPopup() {
    var list = document.getElementById('modelSelectorList');
    if (!list) return;
    list.innerHTML = '';

    var options = buildModelMenuOptions('');
    if (options.length === 0) {
        var empty = document.createElement('div');
        empty.className = 'model-selector-empty';
        empty.textContent = llmSourceForModelSwitcher === 'personal'
            ? '모델 목록을 불러오는 중…'
            : '사용 가능한 모델이 없습니다';
        list.appendChild(empty);
        return;
    }

    options.forEach(function(opt) {
        list.appendChild(buildModelOptionRow(opt.model, opt.label, '◆', '', false));
    });
}

function toggleModelSelectorPopup() {
    var popup = document.getElementById('modelSelectorPopup');
    if (!popup) return;
    popup.style.display = popup.style.display === 'none' ? '' : 'none';
}

function selectModel(model) {
    currentSelectedModel = model || null;
    // 모델을 따로 고르면 Java 가 생각 강도 선택 UI 를 숨기고 요청에서 뺀다(해제하면 다시 보임).
    if (typeof davisSelectModelOverride === 'function') {
        davisSelectModelOverride(currentSelectedModel);
    }

    var btn = document.getElementById('model-selector-btn');
    updateModelSelectorButtonLabel();
    if (btn) {
        if (currentSelectedModel) {
            btn.classList.add('model-selector-active');
            btn.title = currentSelectedModel + '로 계속 대화 중 — 다시 바꿀 때까지 유지\n\n/model 로도 전환 가능';
        } else {
            btn.classList.remove('model-selector-active');
            btn.title = '다른 모델로 계속 대화하기 — 다시 바꿀 때까지 유지';
        }
    }

    renderModelSelectorPopup();
    // 모델을 바꾸면 이미지 첨부 가능 여부를 즉시 다시 계산한다
    refreshImageAttachState();

    var popup = document.getElementById('modelSelectorPopup');
    if (popup) popup.style.display = 'none';
}

// Close model selector popup on outside click
document.addEventListener('click', function(e) {
    var popup = document.getElementById('modelSelectorPopup');
    if (!popup || popup.style.display === 'none') return;
    var btn = document.getElementById('model-selector-btn');
    if (!popup.contains(e.target) && !(btn && btn.contains(e.target))) {
        popup.style.display = 'none';
    }
});

// DC-1322: 제출 직전 `/model[ 인자]` 가로채기 — 자동완성 팝업을 거치지 않고 바로 Enter/전송
// 버튼을 눌러도(예: "/model gpt-4-turbo" 직접 타이핑 + Enter) Runtime으로 전송되지 않게 한다.
// true 반환 시 호출측은 전송을 생략해야 한다.
function tryHandleModelSlashSubmit(wire) {
    var m = /^\/model(?:\s+([\s\S]*))?$/i.exec(wire);
    if (!m) return false;
    if (!modelSwitcherEligible()) return true; // 스위처 사용 불가 상태 — 조용히 무시(전송은 막음)

    var arg = (m[1] || '').trim();
    if (!arg) {
        toggleModelSelectorPopup();
        return true;
    }
    if (/^(설정된 모델 사용|default)$/i.test(arg)) {
        selectModel(null);
        return true;
    }
    var matched = null;
    for (var i = 0; i < llmModelOptions.length; i++) {
        if (llmModelOptions[i].toLowerCase() === arg.toLowerCase()) { matched = llmModelOptions[i]; break; }
    }
    selectModel(matched); // 매칭 실패 시 null(기본값)로 — silent 무시 대신 명확한 상태로 수렴
    return true;
}

// ========== Reasoning Effort (생각 강도) ==========
// 런타임이 workspace_state 로 공식 값 목록(그대로의 문자열)을 알려 준다 — 클라이언트는
// 값 집합을 갖고 있지 않다. 받은 값을 그대로 표시하고, 선택은 Java 가 대화별로 기억한다.
// JS 는 push 된 값만 렌더할 뿐 상태의 주인은 아니다.
var reasoningEffortOptions = [];   // 공식 값 목록 (비어 있으면 버튼 숨김)
var reasoningEffortSelected = null; // 현재 대화의 선택 (Java 의 echo, null = 미선택)
var reasoningEffortHidden = false;  // 대화에서 모델을 따로 골랐으면 true (Java 의 판정, 버튼 숨김)

/** Java → JS: 생각 강도 상태 (JSON 문자열) — {efforts: [...], default: ..., selected: ..., hidden: ...} */
window.davisOnReasoningEffortState = function(stateJson) {
    var state = null;
    try { state = JSON.parse(stateJson); } catch (e) { return; }
    if (!state || typeof state !== 'object') state = {};
    var next = [];
    if (Array.isArray(state.efforts)) {
        for (var i = 0; i < state.efforts.length; i++) {
            if (typeof state.efforts[i] === 'string' && state.efforts[i]) next.push(state.efforts[i]);
        }
    }
    reasoningEffortOptions = next;
    reasoningEffortSelected = (typeof state.selected === 'string' && state.selected) ? state.selected : null;
    reasoningEffortHidden = state.hidden === true;
    updateReasoningEffortButton();
    renderReasoningEffortPopup();
};

function updateReasoningEffortButton() {
    var btn = document.getElementById('reasoning-effort-btn');
    if (!btn) return;
    var visible = reasoningEffortOptions.length > 0 && !reasoningEffortHidden;
    btn.style.display = visible ? '' : 'none';
    if (!visible) {
        // 버튼과 함께 열려 있던 팝업도 닫는다 — 숨겨진 버튼의 팝업만 남지 않게.
        var popup = document.getElementById('reasoningEffortPopup');
        if (popup) popup.style.display = 'none';
    }
    var labelEl = document.getElementById('reasoning-effort-label');
    if (labelEl) {
        // 미선택은 중립 문구('생각'), 선택이 있으면 공식 값을 그대로(라벨 매핑 없음).
        labelEl.textContent = reasoningEffortSelected || '생각';
    }
    if (reasoningEffortSelected) {
        btn.classList.add('reasoning-effort-active');
        btn.title = reasoningEffortSelected + ' 으로 대화 진행 중 — 다시 바꿀 때까지 유지';
    } else {
        btn.classList.remove('reasoning-effort-active');
        btn.title = '생각 강도 전환 — 다시 바꿀 때까지 유지';
    }
}

function renderReasoningEffortPopup() {
    var list = document.getElementById('reasoningEffortList');
    if (!list) return;
    list.innerHTML = '';
    reasoningEffortOptions.forEach(function(value) {
        var row = document.createElement('div');
        row.className = 'reasoning-effort-option' + (value === reasoningEffortSelected ? ' reasoning-effort-selected' : '');
        row.onclick = function() { selectReasoningEffort(value); };
        var textEl = document.createElement('span');
        textEl.className = 'reasoning-effort-option-title';
        textEl.textContent = value; // 공식 값 그대로 — 라벨 매핑 없음.
        row.appendChild(textEl);
        var checkEl = document.createElement('span');
        checkEl.className = 'reasoning-effort-check';
        checkEl.textContent = value === reasoningEffortSelected ? '✓' : '';
        row.appendChild(checkEl);
        list.appendChild(row);
    });
}

function toggleReasoningEffortPopup() {
    var popup = document.getElementById('reasoningEffortPopup');
    if (!popup) return;
    popup.style.display = popup.style.display === 'none' ? '' : 'none';
}

/** 사용자가 옵션을 클릭하면 Java 가 현재 대화로 기억하고 상태를 push 로 되돌려 준다. */
function selectReasoningEffort(value) {
    var popup = document.getElementById('reasoningEffortPopup');
    if (popup) popup.style.display = 'none';
    if (typeof davisSelectReasoningEffort === 'function') {
        davisSelectReasoningEffort(value);
    }
}

// Close reasoning effort popup on outside click
document.addEventListener('click', function(e) {
    var popup = document.getElementById('reasoningEffortPopup');
    if (!popup || popup.style.display === 'none') return;
    var btn = document.getElementById('reasoning-effort-btn');
    if (!popup.contains(e.target) && !(btn && btn.contains(e.target))) {
        popup.style.display = 'none';
    }
});

// ========== Unified Modes Popup (Edit / Quick / Agent) ==========

var UNIFIED_MODES = {
    'edit':   { base: 'edit',  edit: 'plan',  label: 'Edit' },
    'quick':  { base: 'quick', edit: 'plan',  label: 'Quick' },
    'auto':   { base: 'auto',  edit: 'ask',   label: 'Auto' },
    'agent':  { base: 'agent', edit: 'auto',  label: 'Agent' }
};
var currentUnifiedMode = 'edit';

function toggleModesPopup() {
    var popup = document.getElementById('modesPopup');
    if (!popup) return;
    popup.style.display = popup.style.display === 'none' ? '' : 'none';
}

function selectUnifiedMode(modeKey) {
    currentUnifiedMode = modeKey;
    var mode = UNIFIED_MODES[modeKey];
    if (!mode) return;

    // Update base mode (Quick/Edit/Agent)
    setMode(mode.base);

    // Update the mode button label
    var label = document.getElementById('edit-mode-label');
    if (label) {
        label.textContent = mode.label;
    }

    // Update checkmarks in popup
    var options = document.querySelectorAll('#modesPopup .edit-mode-option');
    Array.prototype.slice.call(options).forEach(function(opt) {
        var check = opt.querySelector('.edit-mode-check');
        if (opt.getAttribute('data-mode') === modeKey) {
            opt.classList.add('edit-mode-selected');
            if (check) check.style.visibility = 'visible';
        } else {
            opt.classList.remove('edit-mode-selected');
            if (check) check.style.visibility = 'hidden';
        }
    });

    // Close popup
    var popup = document.getElementById('modesPopup');
    if (popup) popup.style.display = 'none';

    // Notify Java side of edit mode
    if (typeof davisSetEditMode === 'function') {
        davisSetEditMode(mode.edit);
    }

    // Mode switch toast
    var modeDescs = {
        'quick': 'Quick 모드: 간단한 질문/답변',
        'edit':  'Edit 모드: 변경 계획만 설명합니다',
        'auto':  'Auto 모드: 코드 변경을 Diff로 리뷰합니다',
        'agent': 'Agent 모드: 코드 변경이 자동 적용됩니다'
    };
    if (modeDescs[modeKey]) {
        showToast(modeDescs[modeKey], 2000);
    }
}

function getEditMode() {
    var mode = UNIFIED_MODES[currentUnifiedMode];
    return mode ? mode.edit : 'ask';
}

function showModeSwitchPrompt() {
    // Don't show duplicate prompts
    if (document.querySelector('.mode-switch-prompt')) return;

    // Remove "Davising..." indicator from current streaming message
    if (_currentStreamingMessageId) {
        var msgEl = document.getElementById('message-' + _currentStreamingMessageId) || document.getElementById(_currentStreamingMessageId);
        if (msgEl) {
            removeDavisingIndicator(msgEl);
        }
    }

    var promptDiv = document.createElement('div');
    promptDiv.className = 'mode-switch-prompt';
    promptDiv.innerHTML =
        '<div class="mode-switch-prompt-content">' +
        '<span class="mode-switch-prompt-icon">&#x1F4A1;</span>' +
        '<div class="mode-switch-prompt-text">' +
        '<strong>코드 변경이 제안되었습니다.</strong><br>' +
        '<span class="mode-switch-prompt-sub">Auto 모드로 전환하면 Diff를 확인할 수 있습니다.</span>' +
        '</div>' +
        '</div>' +
        '<div class="mode-switch-prompt-actions">' +
        '<button class="mode-switch-btn-primary" onclick="acceptModeSwitchToAuto()">Auto 모드로 전환</button>' +
        '<button class="mode-switch-btn-secondary" onclick="dismissModeSwitchPrompt()">무시</button>' +
        '</div>';

    var content = document.getElementById('content');
    if (content) {
        content.appendChild(promptDiv);
        debouncedScroll();
    }
}

function acceptModeSwitchToAuto() {
    dismissModeSwitchPrompt();
    selectUnifiedMode('auto');
}

function dismissModeSwitchPrompt() {
    var prompts = document.querySelectorAll('.mode-switch-prompt');
    for (var i = 0; i < prompts.length; i++) {
        prompts[i].remove();
    }
}

// Close modes popup on outside click
document.addEventListener('click', function(e) {
    var popup = document.getElementById('modesPopup');
    if (!popup || popup.style.display === 'none') return;
    var editBtn = document.getElementById('edit-mode-btn');
    if (!popup.contains(e.target) &&
        !(editBtn && editBtn.contains(e.target))) {
        popup.style.display = 'none';
    }
});

// ========== Bug Report ==========

// ========== Feedback Overlay (DC-650) ==========

var _feedbackTriggerSource = 'menu';
var _feedbackErrorCode = null;
var _feedbackAttachments = [];
var _feedbackSelectedType = '';
var _feedbackSubmitting = false;

/** VSCode-aligned: errorCode → code; blank → null (DC-1009) */
function extractFeedbackErrorCode(data) {
    if (!data) return null;
    var code = data.errorCode || data.code;
    if (code == null || String(code).trim() === '') return null;
    return String(code).trim();
}

/** VSCode-aligned: rawMessage → additionalErrorMessage → title (DC-1009) */
function buildFeedbackErrorMessage(data) {
    if (!data) return '';
    var raw = data.rawMessage || '';
    var additional = data.additionalErrorMessage || '';
    var title = data.title || '';
    return raw || additional || title || data.message || '';
}

/**
 * 피드백 창의 환경 정보 한 줄. 런타임은 사용자에게 AXGentic Code 이고, 플러그인은 따로 버전을 가진다.
 */
function formatFeedbackEnvInfo(env) {
    var parts = [env.ideVersion || ''];
    if (env.pluginVersion) parts.push('Eclipse 플러그인 ' + env.pluginVersion);
    if (env.runtimeVersion) parts.push('AXGentic Code ' + env.runtimeVersion);
    if (env.os) parts.push(env.os);
    if (env.hostname) parts.push(env.hostname);
    return parts.filter(Boolean).join(' / ');
}

function openFeedbackOverlay(source, opts) {
    _feedbackTriggerSource = source || 'menu';
    _feedbackErrorCode = (opts && extractFeedbackErrorCode(opts)) || null;
    _feedbackAttachments = [];
    _feedbackSelectedType = '';
    _feedbackSubmitting = false;

    // 폼 초기화
    var desc = document.getElementById('feedbackDesc');
    if (desc) {
        desc.value = (source === 'error' && opts && opts.errorMessage)
            ? ('오류: ' + opts.errorMessage) : '';
    }
    _renderFeedbackFileList();
    _setFeedbackTypeActive('');
    _showFeedbackForm();
    _hideFeedbackError();
    updateFeedbackSubmitBtn();

    // 오버레이 표시
    var overlay = document.getElementById('feedbackOverlay');
    if (overlay) overlay.style.display = 'flex';

    // 환경 정보 요청
    document.getElementById('feedbackEnvInfo').textContent = '환경 정보 수집 중...';
    if (typeof davisGetFeedbackEnvInfo === 'function') {
        try {
            var envJson = davisGetFeedbackEnvInfo();
            document.getElementById('feedbackEnvInfo').textContent = formatFeedbackEnvInfo(JSON.parse(envJson));
        } catch (e) {
            document.getElementById('feedbackEnvInfo').textContent = '환경 정보 수집 실패';
        }
    }

    // Escape 키 닫기
    document._feedbackEscHandler = function(e) { if (e.key === 'Escape') closeFeedbackOverlay(); };
    document.addEventListener('keydown', document._feedbackEscHandler);

    // 백드롭 클릭 닫기
    overlay.onclick = function(e) { if (e.target === overlay) closeFeedbackOverlay(); };

    // 전송 결과 콜백 등록
    window.__onFeedbackSubmitResult = function(result) {
        _feedbackSubmitting = false;
        if (result.ok) {
            _showFeedbackSuccess();
            setTimeout(function() { closeFeedbackOverlay(); }, 1800);
        } else {
            _showFeedbackError(result.error || '전송 실패');
            updateFeedbackSubmitBtn();
        }
    };
}

function closeFeedbackOverlay() {
    var overlay = document.getElementById('feedbackOverlay');
    if (overlay) overlay.style.display = 'none';
    if (document._feedbackEscHandler) {
        document.removeEventListener('keydown', document._feedbackEscHandler);
        document._feedbackEscHandler = null;
    }
    window.__onFeedbackSubmitResult = null;
}

function selectFeedbackType(type) {
    _feedbackSelectedType = type;
    _setFeedbackTypeActive(type);
    updateFeedbackSubmitBtn();
}

function _setFeedbackTypeActive(type) {
    var btns = document.querySelectorAll('.feedback-type-btn');
    btns.forEach(function(btn) {
        if (btn.getAttribute('data-type') === type) {
            btn.classList.add('-active');
        } else {
            btn.classList.remove('-active');
        }
    });
}

function updateFeedbackSubmitBtn() {
    var btn = document.getElementById('feedbackSubmitBtn');
    if (!btn) return;
    var desc = document.getElementById('feedbackDesc');
    var hasDesc = desc && desc.value.trim().length > 0;
    btn.disabled = !(_feedbackSelectedType && hasDesc && !_feedbackSubmitting);
}

function handleFeedbackFileChange(input) {
    var files = Array.from(input.files || []);
    input.value = '';
    if (files.length === 0) return;
    var MAX_PER_FILE = 10 * 1024 * 1024;
    var MAX_TOTAL = 30 * 1024 * 1024;
    files.forEach(function(file) {
        if (file.size > MAX_PER_FILE) {
            showToast(file.name + ': 파일 크기가 10MB를 초과합니다.');
            return;
        }
        if (_feedbackAttachments.some(function(a) { return a.name === file.name; })) return;
        var currentTotal = _feedbackAttachments.reduce(function(sum, a) { return sum + (a._size || 0); }, 0);
        if (currentTotal + file.size > MAX_TOTAL) {
            showToast('첨부파일 전체 크기가 30MB를 초과합니다.');
            return;
        }
        var reader = new FileReader();
        reader.onload = function(ev) {
            _feedbackAttachments.push({ name: file.name, data: ev.target.result, _size: file.size });
            _renderFeedbackFileList();
        };
        reader.onerror = function() {
            showToast(file.name + ': 파일을 읽는 중 오류가 발생했습니다.');
        };
        reader.readAsDataURL(file);
    });
}

function _renderFeedbackFileList() {
    var list = document.getElementById('feedbackFileList');
    if (!list) return;
    if (_feedbackAttachments.length === 0) {
        list.style.display = 'none';
        list.innerHTML = '';
        return;
    }
    list.style.display = 'flex';
    list.innerHTML = _feedbackAttachments.map(function(f) {
        return '<span class="feedback-file-tag">' +
            '<span class="feedback-file-tag-name">' + escapeHtml(f.name) + '</span>' +
            '<button class="feedback-file-remove" onclick="_removeFeedbackFile(\'' + escapeHtml(f.name) + '\')" title="' + escapeHtml(f.name) + ' 제거">&times;</button>' +
            '</span>';
    }).join('');
}

function _removeFeedbackFile(name) {
    _feedbackAttachments = _feedbackAttachments.filter(function(a) { return a.name !== name; });
    _renderFeedbackFileList();
}

function submitFeedback() {
    var desc = document.getElementById('feedbackDesc');
    if (!desc || !desc.value.trim() || !_feedbackSelectedType) return;
    _feedbackSubmitting = true;
    _hideFeedbackError();
    updateFeedbackSubmitBtn();

    var attachments = _feedbackAttachments.length > 0
        ? _feedbackAttachments.map(function(a) { return { name: a.name, data: a.data }; })
        : null;
    var payload = {
        feedbackType: _feedbackSelectedType,
        description: desc.value.trim(),
        attachLogs: true,
        attachments: attachments,
        source: _feedbackTriggerSource,
        submitted_at: new Date().toISOString()
    };
    if (_feedbackErrorCode) payload.errorCode = _feedbackErrorCode;

    if (typeof davisSubmitFeedback === 'function') {
        davisSubmitFeedback(JSON.stringify(payload));
    } else {
        _feedbackSubmitting = false;
        _showFeedbackError('Admin 연결이 필요합니다.');
        updateFeedbackSubmitBtn();
    }
}

function _showFeedbackSuccess() {
    document.getElementById('feedbackSuccess').style.display = 'flex';
    document.getElementById('feedbackForm').style.display = 'none';
}

function _showFeedbackForm() {
    document.getElementById('feedbackSuccess').style.display = 'none';
    document.getElementById('feedbackForm').style.display = 'block';
}

function _showFeedbackError(msg) {
    var el = document.getElementById('feedbackSubmitError');
    if (!el) return;
    el.textContent = msg;
    el.style.display = 'inline';
}

function _hideFeedbackError() {
    var el = document.getElementById('feedbackSubmitError');
    if (el) { el.textContent = ''; el.style.display = 'none'; }
}

// ========== Shortcut Help Popup ==========

function toggleShortcutPopup() {
    var overlay = document.getElementById('shortcutOverlay');
    if (!overlay) return;
    overlay.style.display = overlay.style.display === 'flex' ? 'none' : 'flex';
}

function closeShortcutPopup() {
    var overlay = document.getElementById('shortcutOverlay');
    if (overlay) overlay.style.display = 'none';
}

// Global Ctrl+/ handler (works even when input not focused)
document.addEventListener('keydown', function(e) {
    if (e.key === '/' && e.ctrlKey) {
        e.preventDefault();
        toggleShortcutPopup();
    }
    // Esc closes shortcut popup
    if (e.key === 'Escape') {
        var overlay = document.getElementById('shortcutOverlay');
        if (overlay && overlay.style.display === 'flex') {
            closeShortcutPopup();
            e.stopPropagation();
        }
    }
});

// ========== Toast Notification ==========

function showToast(message, duration) {
    duration = duration || 1500;
    var toast = document.getElementById('toast');
    if (!toast) return;
    toast.textContent = message;
    toast.classList.add('toast-visible');
    clearTimeout(toast._timer);
    toast._timer = setTimeout(function() {
        toast.classList.remove('toast-visible');
    }, duration);
}

// ========== Confirm Modal (DC-532) ==========
// 채팅뷰 테마와 일치하는 커스텀 confirm 다이얼로그.
// native confirm() 대체용. ann-modal-* 스타일 재활용 + secondary/danger 버튼.
//
// opts: { title, message, confirmText, cancelText, danger }
// onConfirm: 확인 시 호출되는 콜백 (취소는 그냥 닫힘)
function showConfirmModal(opts, onConfirm) {
    opts = opts || {};
    var title = opts.title || '확인';
    var message = opts.message || '';
    var confirmText = opts.confirmText || '확인';
    var cancelText = opts.cancelText || '취소';
    var danger = !!opts.danger;

    var overlay = document.createElement('div');
    overlay.className = 'ann-modal-overlay';

    var card = document.createElement('div');
    card.className = 'ann-modal-card';

    var titleEl = document.createElement('div');
    titleEl.className = 'ann-modal-title';
    titleEl.textContent = title;
    card.appendChild(titleEl);

    if (message) {
        var msgEl = document.createElement('div');
        msgEl.className = 'ann-modal-message';
        msgEl.textContent = message;
        card.appendChild(msgEl);
    }

    var actions = document.createElement('div');
    actions.className = 'ann-modal-action-row';

    var cancelBtn = document.createElement('button');
    cancelBtn.className = 'ann-modal-btn ann-modal-btn-secondary';
    cancelBtn.textContent = cancelText;

    var confirmBtn = document.createElement('button');
    confirmBtn.className = 'ann-modal-btn' + (danger ? ' ann-modal-btn-danger' : '');
    confirmBtn.textContent = confirmText;

    actions.appendChild(cancelBtn);
    actions.appendChild(confirmBtn);
    card.appendChild(actions);
    overlay.appendChild(card);
    document.body.appendChild(overlay);

    function cleanup() {
        if (overlay && overlay.parentNode) {
            overlay.parentNode.removeChild(overlay);
        }
        document.removeEventListener('keydown', onKey);
    }

    function onKey(e) {
        if (e.keyCode === 27) {        // ESC → 취소
            cleanup();
        } else if (e.keyCode === 13) { // Enter → 확인
            cleanup();
            if (typeof onConfirm === 'function') onConfirm();
        }
    }

    cancelBtn.onclick = function() { cleanup(); };
    confirmBtn.onclick = function() {
        cleanup();
        if (typeof onConfirm === 'function') onConfirm();
    };
    overlay.onclick = function(e) {
        if (e.target === overlay) cleanup();   // 배경 클릭으로 취소
    };
    document.addEventListener('keydown', onKey);

    setTimeout(function() { confirmBtn.focus(); }, 0);
}

// ========== Placeholder Hint Rotation ==========

// Resume placeholder coordination: when a history session is loaded the input
// placeholder must read RESUME_PLACEHOLDER and take priority over the three
// other writers (mode / connection-state / rotation). isResumedSession is the
// single source of truth; setResumedSession() flips it and applies the text.
var RESUME_PLACEHOLDER = '이전 대화에 이어서 질의합니다...';
var isResumedSession = false;
// true only while a keep-session(resume) clear is in flight, so the clearChat()
// triggered by that load skips its resume reset. Consumed by the next clearChat().
var isResumeLoadInProgress = false;

function setResumedSession(resumed) {
    isResumedSession = !!resumed;
    var input = document.getElementById('chat-input');
    if (!input) return;
    if (isResumedSession) {
        stopPlaceholderRotation();
        input.placeholder = RESUME_PLACEHOLDER;
    } else {
        startPlaceholderRotation();
    }
}

var placeholderRotation = {
    timer: null,
    index: 0,
    hints: [
        '메시지를 입력하세요...',
        '@ 파일 검색  /  / 명령어'
    ]
};

function startPlaceholderRotation() {
    var input = document.getElementById('chat-input');
    if (!input) return;

    // Resume placeholder takes priority over rotation.
    if (isResumedSession) {
        stopPlaceholderRotation();
        input.placeholder = RESUME_PLACEHOLDER;
        return;
    }

    stopPlaceholderRotation();
    placeholderRotation.index = 0;
    input.placeholder = placeholderRotation.hints[0];

    placeholderRotation.timer = setInterval(function() {
        if (isResumedSession) return;
        if (document.activeElement === input || input.value.length > 0) return;
        placeholderRotation.index = (placeholderRotation.index + 1) % placeholderRotation.hints.length;
        input.style.transition = 'opacity 0.2s ease';
        input.style.opacity = '0.4';
        setTimeout(function() {
            input.placeholder = placeholderRotation.hints[placeholderRotation.index];
            input.style.opacity = '1';
        }, 200);
    }, 4000);

    // Attach focus/blur listeners exactly once per input element.
    //
    // The blur handler calls startPlaceholderRotation() again. Without a
    // guard, each call appends a fresh anonymous listener — distinct
    // function objects, so the duplicate-suppression in addEventListener
    // doesn't apply. Every blur then fires N listeners, each scheduling
    // N more, producing 2^N growth. After ~10 history switches we passed
    // 1k listeners; subsequent blur events spent all CPU in WebCore's
    // JSEventListener::operator== duplicate check (verified via macOS
    // `sample`) and locked the UI thread on macOS and Windows alike.
    if (!input.__dciPlaceholderListenersAttached) {
        input.__dciPlaceholderListenersAttached = true;
        input.addEventListener('focus', function() { stopPlaceholderRotation(); });
        input.addEventListener('blur', function() {
            if (!this.value) startPlaceholderRotation();
        });
    }
}

function stopPlaceholderRotation() {
    if (placeholderRotation.timer) {
        clearInterval(placeholderRotation.timer);
        placeholderRotation.timer = null;
    }
}

// Start placeholder rotation on load
if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', startPlaceholderRotation);
} else {
    startPlaceholderRotation();
}

// ===== Image Attachment Preview Functions =====

/**
 * Updates the image preview area with attached images.
 * Called from Java (ChatContentView) when images are added/removed.
 *
 * @param {Array} images - Array of {name: string, dataUri: string}
 */
function updateImagePreviews(images) {
    var area = document.getElementById('image-preview-area');
    if (!area) return;

    if (!images || images.length === 0) {
        clearImagePreviews();
        return;
    }

    area.style.display = 'flex';
    var html = '';
    for (var i = 0; i < images.length; i++) {
        var img = images[i];
        html += '<div class="image-preview-item" style="' +
            'position: relative; display: inline-block; margin: 4px; ' +
            'border: 1px solid #4a5568; border-radius: 6px; overflow: hidden; ' +
            'background: #2d3748;">' +
            '<img src="' + img.dataUri + '" alt="' + escapeHtml(img.name) + '" style="' +
            'width: 60px; height: 60px; object-fit: cover; display: block; cursor: pointer;" ' +
            'onclick="showImageLightbox(\'' + img.dataUri.replace(/'/g, "\\'") + '\')">' +
            '<div style="' +
            'position: absolute; top: 0; right: 0; width: 18px; height: 18px; ' +
            'background: rgba(0,0,0,0.7); color: #fff; font-size: 12px; ' +
            'cursor: pointer; display: flex; align-items: center; justify-content: center; ' +
            'border-bottom-left-radius: 4px;" ' +
            'onclick="removeAttachedImage(' + i + ')" title="제거">&times;</div>' +
            '<div style="' +
            'font-size: 9px; color: #a0aec0; padding: 2px 4px; ' +
            'white-space: nowrap; overflow: hidden; text-overflow: ellipsis; max-width: 60px;" ' +
            'title="' + escapeHtml(img.name) + '">' + escapeHtml(img.name) + '</div>' +
            '</div>';
    }
    area.innerHTML = html;
}

/**
 * Clears the image preview area.
 */
function clearImagePreviews() {
    var area = document.getElementById('image-preview-area');
    if (area) {
        area.innerHTML = '';
        area.style.display = 'none';
    }
}

/**
 * Removes an attached image by index. Calls Java BrowserFunction.
 */
function removeAttachedImage(index) {
    if (typeof davisRemoveImage === 'function') {
        davisRemoveImage(index);
    } else {
        console.warn('davisRemoveImage not available');
    }
}

/**
 * Shows a lightbox overlay with the full-size image.
 * Supports closing via ESC key or clicking on the overlay background.
 */
function showImageLightbox(dataUri) {
    // 기존 라이트박스 있으면 먼저 닫기 (중복 방지)
    if (window._davisLightboxOverlay) {
        closeImageLightbox();
    }

    var overlay = document.createElement('div');
    overlay.style.cssText = 'position:fixed;top:0;left:0;width:100%;height:100%;' +
        'background:rgba(0,0,0,0.85);display:flex;align-items:center;justify-content:center;' +
        'z-index:9999;cursor:pointer;';
    
    var img = document.createElement('img');
    img.src = dataUri;
    img.style.cssText = 'max-width:90%;max-height:90%;object-fit:contain;border-radius:4px;cursor:default;';
    
    // 이미지 클릭 시 이벤트 전파 차단 (오버레이 클릭 방지)
    img.onclick = function(e) { 
        e.stopPropagation(); 
    };
    
    // 오버레이 배경 클릭 시 닫기
    overlay.onclick = function(e) { 
        // 이미지 클릭은 제외
        if (e.target === overlay) {
            closeImageLightbox();
        }
    };
    
    // ESC 키 핸들러 등록
    var escHandler = function(e) {
        if (e.key === 'Escape' || e.keyCode === 27) {
            e.preventDefault();
            e.stopPropagation();
            closeImageLightbox();
        }
    };
    document.addEventListener('keydown', escHandler);
    
    // 전역 참조 저장 (닫기용)
    overlay._escHandler = escHandler;
    window._davisLightboxOverlay = overlay;
    
    overlay.appendChild(img);
    document.body.appendChild(overlay);
}

/**
 * Closes the image lightbox overlay and cleans up event handlers.
 */
function closeImageLightbox() {
    var overlay = window._davisLightboxOverlay;
    if (!overlay) return;
    
    // ESC 키 핸들러 제거
    if (overlay._escHandler) {
        document.removeEventListener('keydown', overlay._escHandler);
        overlay._escHandler = null;
    }
    
    // 오버레이 제거
    if (overlay.parentNode) {
        overlay.parentNode.removeChild(overlay);
    }
    
    // 전역 참조 초기화
    window._davisLightboxOverlay = null;
}

/**
 * DC-949: user 메시지 버블 안에 첨부 이미지 썸네일을 렌더한다.
 * 전송 직후(전송 버블) / 히스토리 복원 양쪽에서 Java가 호출한다.
 * images: [{ name, dataUri }]
 * updateImagePreviews 의 썸네일 마크업/스타일 + showImageLightbox(클릭 확대)를 재활용.
 */
function appendUserMessageImages(messageId, images) {
    if (!images || images.length === 0) return;
    var messageElement = document.getElementById('message-' + resolveBubbleMessageId(messageId));
    if (!messageElement) return;

    // 동일 버블에 중복 삽입 방지 (재호출 안전)
    var existing = messageElement.querySelector('.user-message-images');
    if (existing) {
        existing.parentNode.removeChild(existing);
    }

    var container = document.createElement('div');
    container.className = 'user-message-images';
    container.style.cssText = 'display: flex; flex-wrap: wrap; gap: 4px; margin-top: 6px;';

    var html = '';
    for (var i = 0; i < images.length; i++) {
        var img = images[i];
        var name = (img && img.name) || 'image';
        var inner;
        if (img && img.dataUri) {
            inner = '<img src="' + img.dataUri + '" alt="' + escapeHtml(name) + '" style="' +
                'width: 60px; height: 60px; object-fit: cover; display: block; cursor: pointer;" ' +
                'onerror="markUserImageBroken(this)" ' +
                'onclick="showImageLightbox(\'' + img.dataUri.replace(/'/g, "\\'") + '\')">';
        } else {
            // 이미지가 어떤 이유로든 없으면 X 표기
            inner = '<div class="user-message-image-broken" title="이미지를 불러올 수 없음" style="' +
                'width: 60px; height: 60px; display: flex; align-items: center; justify-content: center; ' +
                'color: #a0aec0; font-size: 20px;">✕</div>';
        }
        html += '<div class="user-message-image-item" style="' +
            'position: relative; display: inline-block; ' +
            'border: 1px solid #4a5568; border-radius: 6px; overflow: hidden; ' +
            'background: #2d3748;">' + inner + '</div>';
    }
    if (!html) return;
    container.innerHTML = html;
    messageElement.appendChild(container);
    smoothScrollToBottom();
}

/**
 * DC-949: 썸네일 로드 실패 시 X 표기로 대체 (크래시/빈 칸 방지).
 */
function markUserImageBroken(imgEl) {
    if (!imgEl) return;
    imgEl.onerror = null;
    var box = document.createElement('div');
    box.className = 'user-message-image-broken';
    box.title = '이미지를 불러올 수 없음';
    box.textContent = '✕';
    box.style.cssText = 'width: 60px; height: 60px; display: flex; align-items: center; ' +
        'justify-content: center; color: #a0aec0; font-size: 20px;';
    if (imgEl.parentNode) imgEl.parentNode.replaceChild(box, imgEl);
}

// ========== External Runtime Mode ==========
var _externalMode = false;

/**
 * Set external Runtime mode (called from Java).
 * When enabled, status texts show (외부) suffix and
 * the action button for STOPPED shows '연결' instead of '시작'.
 */
function setExternalMode(enabled) {
    _externalMode = (enabled === true || enabled === 'true');
    console.debug('External mode set to: ' + _externalMode);
    updateExternalModeTexts();
}

/**
 * Get external mode suffix for display texts.
 */
function getExternalSuffix() {
    return _externalMode ? '(외부)' : '';
}

/**
 * Update UI elements to reflect external mode.
 */
function updateExternalModeTexts() {
    var statusEl = document.getElementById('runtime-status');
    if (statusEl && typeof currentRuntimeInfo !== 'undefined' && currentRuntimeInfo.status) {
        updateRuntimeStatus(
            currentRuntimeInfo.status,
            null,
            currentRuntimeInfo.provider,
            currentRuntimeInfo.model,
            currentRuntimeInfo.error
        );
    }
}









// =============================================================================
// DC-631: HIL (Human-In-the-Loop) user_question widget
// =============================================================================

/** DC-723: 병렬 user_question FIFO 큐 */
var _userQuestionQueue = [];

/** HIL 카드는 kind 무관 한 번에 하나만 표시한다 (Claude Code 동일). */
function _isAnyHilCardOpen() {
    return !!(document.getElementById('hil-question-widget')
        || document.getElementById('tool-approval-widget')
        || document.getElementById('plan-approval-widget'));
}

/** 활성 카드가 없을 때 남은 큐를 kind 순(질문 → 도구 승인 → 계획)으로 하나만 표시. */
function _drainAnyHilQueue() {
    if (_isAnyHilCardOpen()) return;
    _drainUserQuestionQueue();
    if (_isAnyHilCardOpen()) return;
    _drainToolApprovalQueue();
    if (_isAnyHilCardOpen()) return;
    _drainPlanApprovalQueue();
    if (_isAnyHilCardOpen()) return;
    // 카드·큐 모두 소진 — HIL 대기 해제. 응답 제출(submit*) 경로는 여기로만 오므로
    // 이 호출이 없으면 __davisHilActive 가 남아, 카드 대기 중 끝난 다른 턴(루프 취소
    // 요약 등)의 보류 idle(davisHilLeave)이 영영 적용되지 않는다 (스피너 잔존).
    _maybeHilLeave();
}

/** 남은 카드·큐가 없을 때만 HIL 대기 해제. */
function _maybeHilLeave() {
    if (_isAnyHilCardOpen()) return;
    if (_userQuestionQueue.length > 0 || _toolApprovalQueue.length > 0 || _planApprovalQueue.length > 0) return;
    window.__davisHilActive = false;
    if (typeof window.davisHilLeave === 'function') {
        window.davisHilLeave();
    }
}

function showUserQuestion(questionId, question, options, chatId, turnReqId) {
    if (window.__davisHistoryLoading) {
        return;
    }
    _userQuestionQueue.push({
        questionId: questionId,
        question: question,
        options: options,
        chatId: chatId,
        turnReqId: turnReqId
    });
    _drainUserQuestionQueue();
}

function _drainUserQuestionQueue() {
    if (_isAnyHilCardOpen()) {
        return;
    }
    if (_userQuestionQueue.length === 0) {
        return;
    }
    var next = _userQuestionQueue.shift();
    _renderUserQuestion(
        next.questionId, next.question, next.options, next.chatId, next.turnReqId
    );
}

/**
 * Show a HIL question widget at the bottom of the chat area.
 * Design: header(확인 필요) + question + options or textarea + footer
 * 자동 취소 카운트다운 없음 — 사용자가 답하거나 취소할 때까지 위젯 유지.
 */
function _renderUserQuestion(questionId, question, options, chatId, turnReqId) {
    if (typeof window.davisHilEnter === 'function') window.davisHilEnter();
    window.__davisHilActive = true;

    var content = document.getElementById('content');
    if (!content) return;

    var widget = document.createElement('div');
    widget.id = 'hil-question-widget';
    widget.className = 'hil-question-widget';
    widget.setAttribute('data-question-id', questionId);
    widget.setAttribute('data-chat-id', chatId || '');
    widget.setAttribute('data-turn-req-id', turnReqId || '');

    // ── 헤더: 확인 필요 ──────────────────────────────────────
    var header = document.createElement('div');
    header.className = 'hil-header';

    var headerTitle = document.createElement('span');
    headerTitle.className = 'hil-header-title';
    headerTitle.textContent = '확인 필요';

    header.appendChild(headerTitle);
    widget.appendChild(header);

    // ── 질문 텍스트 ──────────────────────────────────────────
    var qText = document.createElement('div');
    qText.className = 'hil-question-text';
    qText.textContent = question;
    widget.appendChild(qText);

    // ── 응답 영역 ─────────────────────────────────────────────
    if (options && options.length > 0) {
        // 선택지: 풀 너비 세로 버튼
        var optList = document.createElement('div');
        optList.className = 'hil-option-list';
        for (var i = 0; i < options.length; i++) {
            (function(opt) {
                var btn = document.createElement('button');
                btn.className = 'hil-option-button';
                btn.textContent = opt;
                btn.onclick = function() { submitUserAnswer(questionId, opt); };
                optList.appendChild(btn);
            })(options[i]);
        }

        // 상시 노출되는 "기타" 자유 입력 박스 — 모델이 끄거나 생략할 수 없다
        // (Claude Code·OpenCode 동일 정책, 3사 공통).
        var customBox = document.createElement('div');
        customBox.className = 'hil-custom-box';
        var customLabel = document.createElement('div');
        customLabel.className = 'hil-custom-label';
        customLabel.textContent = '기타';
        customBox.appendChild(customLabel);
        var customInput = document.createElement('textarea');
        customInput.className = 'hil-custom-input';
        customInput.rows = 2;
        customInput.placeholder = '여기에 답변을 입력하세요';
        customBox.appendChild(customInput);
        optList.appendChild(customBox);
        widget.appendChild(optList);

        var footer = document.createElement('div');
        footer.className = 'hil-footer';
        footer.appendChild(_makeHilCancelButton(questionId));

        var customSubmitBtn = document.createElement('button');
        customSubmitBtn.className = 'hil-submit-button';
        customSubmitBtn.textContent = '제출';
        customSubmitBtn.onclick = function() {
            var val = customInput.value;
            // 빈 제출은 무시 — 답 없이 넘기려면 명시적 취소 버튼 사용 (3사 공통 규약).
            if (!val || !val.trim()) {
                return;
            }
            submitUserAnswer(questionId, val);
        };
        footer.appendChild(customSubmitBtn);
        widget.appendChild(footer);
    } else {
        // 자유 입력: textarea
        var textarea = document.createElement('textarea');
        textarea.className = 'hil-textarea';
        textarea.id = 'hil-free-input';
        textarea.placeholder = '답변을 입력하세요';
        widget.appendChild(textarea);

        var footer = document.createElement('div');
        footer.className = 'hil-footer';
        footer.appendChild(_makeHilCancelButton(questionId));

        var submitBtn = document.createElement('button');
        submitBtn.className = 'hil-submit-button';
        submitBtn.textContent = '제출';
        submitBtn.onclick = function() {
            var el = document.getElementById('hil-free-input');
            var val = el ? el.value : '';
            // 빈 제출은 무시 — 빈 답("")이 모델에 전달되지 않게 한다.
            // 답 없이 넘기려면 명시적 취소 버튼 사용 (3사 공통 규약).
            if (!val || !val.trim()) {
                return;
            }
            submitUserAnswer(questionId, val);
        };
        footer.appendChild(submitBtn);
        widget.appendChild(footer);
    }

    content.appendChild(widget);
    content.scrollTop = content.scrollHeight;

    // 표시 알림 (Java 측은 자동 취소 안전망을 등록하지 않음 — 로그·호환용)
    if (typeof davisUserQuestionDisplayed === 'function') {
        davisUserQuestionDisplayed(questionId, chatId || '', turnReqId || '');
    }

    var fi = document.getElementById('hil-free-input');
    if (fi) fi.focus();
}

/**
 * 채팅 중단 시 표시 중·큐 대기 중인 HIL 전부 정리 — 질문은 취소(answer=null),
 * 승인류는 거부(approved=false)를 보내고 카드를 닫는다. 중단은 "이 턴을 그만두겠다"는
 * 명시적 행위이므로 대기 중인 카드도 전부 대상이다 (VSCode 정본 포팅). 승인 카드는
 * 자동 거절 타이머가 없으므로 여기서 정리하지 않으면 영구 잔존한다.
 * Java CancelStreamFunction 이 호출한다.
 */
window.davisCancelPendingHilForStop = function() {
    // 큐 대기분을 먼저 정리·비운다 — 열린 카드 응답이 큐 drain으로 다음 카드를 띄우지
    // 않게 순서 보장.
    while (_userQuestionQueue.length > 0) {
        var q = _userQuestionQueue.shift();
        if (typeof davisUserAnswer === 'function') {
            davisUserAnswer(q.questionId, null, q.chatId || '', q.turnReqId || '');
        }
    }
    while (_toolApprovalQueue.length > 0) {
        var t = _toolApprovalQueue.shift();
        if (typeof davisToolApprovalResponse === 'function') {
            davisToolApprovalResponse(t.requestId, 'false', t.chatId || '', t.toolName || '', 'none', t.turnReqId || '');
        }
    }
    while (_planApprovalQueue.length > 0) {
        var p = _planApprovalQueue.shift();
        if (typeof dPlanApprovalResponse === 'function') {
            dPlanApprovalResponse(p.planId, 'false', '', p.chatId || '', p.turnReqId || '');
        }
    }
    var widget = document.getElementById('hil-question-widget');
    if (widget) {
        submitUserAnswer(widget.getAttribute('data-question-id'), null);
    }
    var toolWidget = document.getElementById('tool-approval-widget');
    if (toolWidget) {
        submitToolApproval(toolWidget.getAttribute('data-request-id'), false);
    }
    var planWidget = document.getElementById('plan-approval-widget');
    if (planWidget) {
        submitPlanApproval(planWidget.getAttribute('data-plan-id'), false);
    }
};
// 구 이름 호환 (Java 구버전 경로)
window.davisCancelPendingUserQuestionsForStop = window.davisCancelPendingHilForStop;

/**
 * Runtime 이 끝낸 확인 요청(chat/interrupt_expired 의 interruptIds, INTERRUPT_NOT_PENDING 의
 * data.interruptId)과 일치하는 카드·대기열 항목만 응답 없이 닫는다. Runtime 은 이미 그 요청을
 * 끝냈으므로 거부·취소를 보내지 않는다. 다른 id 의 카드(병렬 확인 중 남은 것)는 그대로 두고,
 * 열린 카드가 닫혔으면 다음 대기열 카드를 띄운다 — 모두 비면 _maybeHilLeave 가 HIL 대기를 푼다.
 * chatId 가 주어지면 카드의 chatId 와 다른 항목은 닫지 않는다. Java 가 호출한다.
 */
window.davisDismissExpiredHil = function(ids, chatId) {
    if (!ids || ids.length === 0) return;
    function expired(id, itemChatId) {
        return ids.indexOf(id) >= 0 && (!chatId || !itemChatId || itemChatId === chatId);
    }
    var before = _userQuestionQueue.length + _toolApprovalQueue.length + _planApprovalQueue.length;
    _userQuestionQueue = _userQuestionQueue.filter(function(q) { return !expired(q.questionId, q.chatId); });
    _toolApprovalQueue = _toolApprovalQueue.filter(function(t) { return !expired(t.requestId, t.chatId); });
    _planApprovalQueue = _planApprovalQueue.filter(function(p) { return !expired(p.planId, p.chatId); });
    var changed = before !== _userQuestionQueue.length + _toolApprovalQueue.length + _planApprovalQueue.length;
    var cards = [['hil-question-widget', 'data-question-id'], ['tool-approval-widget', 'data-request-id'],
        ['plan-approval-widget', 'data-plan-id']];
    for (var i = 0; i < cards.length; i++) {
        var widget = document.getElementById(cards[i][0]);
        if (widget && expired(widget.getAttribute(cards[i][1]), widget.getAttribute('data-chat-id'))) {
            widget.parentNode.removeChild(widget);
            changed = true;
        }
    }
    if (changed) _drainAnyHilQueue();
};

function _makeHilCancelButton(questionId) {
    var btn = document.createElement('button');
    btn.className = 'hil-cancel-button';
    btn.textContent = '취소';
    // null = 명시적 취소 신호 — ''(빈 제출)와 구분되어 Runtime이 취소로 정규화한다
    btn.onclick = function() { submitUserAnswer(questionId, null); };
    return btn;
}

/**
 * Remove the HIL question widget.
 */
function dismissUserQuestion() {
    var existing = document.getElementById('hil-question-widget');
    if (existing) existing.parentNode.removeChild(existing);
    _maybeHilLeave();
}

/**
 * Send answer via davisUserAnswer BrowserFunction.
 */
function submitUserAnswer(questionId, answer) {
    var widget = document.getElementById('hil-question-widget');
    var chatId = widget ? widget.getAttribute('data-chat-id') : '';
    var turnReqId = widget ? widget.getAttribute('data-turn-req-id') : '';
    dismissUserQuestion();
    if (typeof davisUserAnswer === 'function') {
        // null(취소)은 그대로 전달 — || '' 로 뭉개면 취소·빈 제출 구분이 사라진다
        davisUserAnswer(questionId, answer === null ? null : (answer || ''), chatId || '', turnReqId || '');
    }
    _drainAnyHilQueue();
}

// =============================================================================
// DC-631: Tool Approval Widget (tool_approval_request)
// =============================================================================

/** DC-723: 병렬 tool_approval_request FIFO 큐 */
var _toolApprovalQueue = [];

/** DC-660: 같은 tool_name 으로 이미 큐에 대기 중이던 항목을 session_allow followUp 으로 일괄 승인.
 *  (신규 도착 요청에 대한 fast-path 아님 — Runtime이 session_allow 룰을 chat_id 단위로 직접
 *  억제하므로 새 요청은 애초에 여기로 오지 않는다. 같은 turn에 병렬로 이미 큐잉된 요청만 대상.) */
function _autoApproveQueuedItem(item) {
    if (typeof davisToolApprovalResponse === 'function') {
        davisToolApprovalResponse(
            item.requestId, 'true', item.chatId || '', item.toolName || '', 'session', item.turnReqId || ''
        );
    }
}

function _drainQueuedSessionAutoApprovals(toolName) {
    if (!toolName) return;
    var remaining = [];
    for (var qi = 0; qi < _toolApprovalQueue.length; qi++) {
        var queued = _toolApprovalQueue[qi];
        if (!queued.externalRead && !queued.writeAccess && queued.toolName === toolName) {
            _autoApproveQueuedItem(queued);
        } else {
            remaining.push(queued);
        }
    }
    _toolApprovalQueue = remaining;
}

function showToolApproval(requestId, toolName, args, reason, chatId, turnReqId, displayName, primaryText, externalRead, persistRead, writeAccess) {
    if (window.__davisHistoryLoading) {
        return;
    }
    var item = {
        requestId: requestId,
        toolName: toolName,
        args: args,
        reason: reason,
        chatId: chatId,
        turnReqId: turnReqId,
        displayName: displayName,
        primaryText: primaryText,
        externalRead: externalRead,
        persistRead: persistRead,
        writeAccess: writeAccess
    };
    _toolApprovalQueue.push(item);
    _drainToolApprovalQueue();
}

function _drainToolApprovalQueue() {
    if (_isAnyHilCardOpen()) {
        return;
    }
    if (_toolApprovalQueue.length === 0) {
        _maybeHilLeave();
        return;
    }
    var next = _toolApprovalQueue.shift();
    _renderToolApproval(
        next.requestId, next.toolName, next.args, next.reason, next.chatId, next.turnReqId,
        next.displayName, next.primaryText, next.externalRead, next.persistRead, next.writeAccess
    );
}

function _renderToolApproval(requestId, toolName, args, reason, chatId, turnReqId, displayName, primaryText, externalRead, persistRead, writeAccess) {
    if (typeof window.davisHilEnter === 'function') window.davisHilEnter();
    window.__davisHilActive = true;
    // DC-723: Java 31s 안전망은 모달 표시 시점에만 등록 (큐 대기 중 타이머 시작 방지)
    if (typeof davisToolApprovalDisplayed === 'function') {
        davisToolApprovalDisplayed(requestId, chatId || '', turnReqId || '');
    }

    // 인라인 카드 — 질문 카드와 같은 비차단 스타일로 #content 에 표시 (오버레이 없음)
    var widget = document.createElement('div');
    widget.id = 'tool-approval-widget';
    widget.className = 'hil-question-widget';
    widget.setAttribute('data-request-id', requestId);
    widget.setAttribute('data-chat-id', chatId || '');
    widget.setAttribute('data-tool-name', toolName || '');
    widget.setAttribute('data-turn-req-id', turnReqId || '');
    if (writeAccess) widget.__writeAccess = writeAccess;

    // 헤더
    var header = document.createElement('div');
    header.className = 'hil-header';
    var title = document.createElement('span');
    title.className = 'hil-header-title';
    title.textContent = '도구 실행 승인';
    header.appendChild(title);
    widget.appendChild(header);

    // 도구명 — ADR-026: 친화 displayName 우선, 없으면 toolName(MCP 는 'server › tool', chatview.render.js)
    widget.appendChild(_makeApprovalRow('도구', displayName || formatToolName(toolName) || 'unknown', true));

    if (writeAccess) {
        title.textContent = '외부 파일 변경 승인';
        widget.appendChild(_makeApprovalRow(writeAccess.operation === 'create' ? '파일 생성' : '파일 수정', writeAccess.path, false));
        var preview = document.createElement('pre');
        preview.className = 'tool-approval-args';
        preview.textContent = writeAccess.preview;
        widget.appendChild(preview);
        widget.appendChild(_makeApprovalRow('만료', new Date(writeAccess.expiresAt * 1000).toLocaleString(), false));
        widget.appendChild(_makeApprovalRow('승인 범위', '표시된 변경만 한 번 허용합니다. 위치를 바꾸려면 거부 후 새 경로를 요청하세요.', false));
    }
    // 사유
    if (reason) widget.appendChild(_makeApprovalRow('사유', reason, false));

    // 작업 대상 — ADR-026: primaryText(핵심 본문), 줄바꿈 보존
    if (primaryText) {
        var primRow = document.createElement('div');
        primRow.className = 'tool-approval-row';
        var primLabel = document.createElement('div');
        primLabel.className = 'tool-approval-label';
        primLabel.textContent = '작업 대상';
        // 높이로 잘라 숨기지 않는다 — 넘치면 "… 외 N줄(자) · 펼치기" 로 나머지가 있음을 알린다(승인 전에 명령 전체를 볼 수 있게)
        var primPre = document.createElement('pre');
        primPre.className = 'tool-approval-args tool-approval-primary';
        var primPreview = approvalPrimaryPreview(primaryText);
        primPre.textContent = primPreview.text;
        primRow.appendChild(primLabel);
        primRow.appendChild(primPre);
        if (primPreview.more) {
            var collapsedLabel = primPreview.more;
            var primExpand = document.createElement('button');
            primExpand.type = 'button';
            primExpand.className = 'tool-approval-expand';
            primExpand.textContent = collapsedLabel;
            var primExpanded = false;
            primExpand.onclick = function () {
                primExpanded = !primExpanded;
                primPre.textContent = primExpanded ? primaryText : primPreview.text;
                primExpand.textContent = primExpanded ? '접기' : collapsedLabel;
            };
            primRow.appendChild(primExpand);
        }
        widget.appendChild(primRow);
    }

    // 인자 — primaryText 있으면 원본 JSON 은 접어서(details) 보존
    if (args !== null && args !== undefined) {
        var argsStr = (typeof args === 'string') ? args : JSON.stringify(args, null, 2);
        if (argsStr && argsStr.length > 400) argsStr = argsStr.substring(0, 400) + '\n…';
        if (primaryText) {
            var argsDetails = document.createElement('details');
            argsDetails.className = 'tool-approval-row';
            var argsSummary = document.createElement('summary');
            argsSummary.className = 'tool-approval-label';
            argsSummary.style.cursor = 'pointer';
            argsSummary.textContent = '원본 인자(JSON)';
            var dPre = document.createElement('pre');
            dPre.className = 'tool-approval-args';
            dPre.textContent = argsStr || '';
            argsDetails.appendChild(argsSummary);
            argsDetails.appendChild(dPre);
            widget.appendChild(argsDetails);
        } else {
            var argsRow = document.createElement('div');
            argsRow.className = 'tool-approval-row';
            var argsLabel = document.createElement('div');
            argsLabel.className = 'tool-approval-label';
            argsLabel.textContent = '인자';
            var argsPre = document.createElement('pre');
            argsPre.className = 'tool-approval-args';
            argsPre.textContent = argsStr || '';
            argsRow.appendChild(argsLabel);
            argsRow.appendChild(argsPre);
            widget.appendChild(argsRow);
        }
    }

    // 푸터
    var footer = document.createElement('div');
    // DC-660: 후속 처리 선택 — 이번만(기본) / 이 세션 동안 / 이 PC에서 항상
    // DC-2013: run_command 에 한해 "이 대화의 모든 명령 허용"을 추가하고, 고르면 범위 안내 문구를 보인다.
    var followUpGroup = document.createElement('div');
    followUpGroup.className = 'tool-approval-followup-group';
    var followUpOptions = [
        ['none', '이번만 허용', true],
        ['session', '이 세션 동안 자동 승인', false]
    ];
    if (toolName === 'run_command') {
        followUpOptions.push(['allCommands', '이 대화의 모든 명령 허용', false]);
    }
    followUpOptions.push(['local', '이 PC에서 항상 허용', false]);
    if (externalRead) {
        followUpOptions = [['none', '이번 작업만 허용', true]];
        if (persistRead === true) followUpOptions.push(['local', '이 프로젝트에서 계속 허용', false]);
    }
    if (writeAccess) followUpOptions = [['none', '이번 변경만 승인', true]];
    var allCommandsNotice = document.createElement('div');
    allCommandsNotice.className = 'tool-approval-followup-notice';
    allCommandsNotice.textContent = '이 대화에서 실행하는 명령을 종류와 관계없이 묻지 않고 실행합니다. 강제 push 같은 위험 명령은 계속 확인합니다.';
    allCommandsNotice.style.display = 'none';
    var onFollowUpChange = function() {
        var checked = followUpGroup.querySelector('input[name="tool-approval-followup"]:checked');
        allCommandsNotice.style.display = (checked && checked.value === 'allCommands') ? '' : 'none';
    };
    for (var fi = 0; fi < followUpOptions.length; fi++) {
        var optValue = followUpOptions[fi][0];
        var optText = followUpOptions[fi][1];
        var optChecked = followUpOptions[fi][2];
        var optRow = document.createElement('div');
        optRow.className = 'tool-approval-followup-row';
        var optRadio = document.createElement('input');
        optRadio.type = 'radio';
        optRadio.name = 'tool-approval-followup';
        optRadio.id = 'tool-approval-followup-' + optValue;
        optRadio.value = optValue;
        optRadio.className = 'tool-approval-followup-radio';
        optRadio.checked = optChecked;
        optRadio.onchange = onFollowUpChange;
        var optLabel = document.createElement('label');
        optLabel.htmlFor = optRadio.id;
        optLabel.className = 'tool-approval-followup-label';
        optLabel.textContent = optText;
        optRow.appendChild(optRadio);
        optRow.appendChild(optLabel);
        followUpGroup.appendChild(optRow);
    }
    followUpGroup.appendChild(allCommandsNotice);
    widget.appendChild(followUpGroup);

    footer.className = 'hil-footer';
    var denyBtn = document.createElement('button');
    denyBtn.className = 'hil-cancel-button';
    denyBtn.textContent = '거부';
    denyBtn.onclick = function() { submitToolApproval(requestId, false); };
    var approveBtn = document.createElement('button');
    approveBtn.className = 'hil-submit-button';
    approveBtn.textContent = '승인';
    approveBtn.onclick = function() { submitToolApproval(requestId, true); };
    footer.appendChild(denyBtn);
    footer.appendChild(approveBtn);
    widget.appendChild(footer);

    var contentEl = document.getElementById('content');
    if (contentEl) {
        contentEl.appendChild(widget);
        contentEl.scrollTop = contentEl.scrollHeight;
    }
    // 비차단 카드 — 입력창 포커스를 훔치지 않는다(대기 중 타이핑·큐잉이 정상 동작).
}

function _makeApprovalRow(labelText, valueText, bold) {
    var row = document.createElement('div');
    row.className = 'tool-approval-row';
    var label = document.createElement('div');
    label.className = 'tool-approval-label';
    label.textContent = labelText;
    var value = document.createElement('div');
    value.className = bold ? 'tool-approval-value tool-approval-toolname' : 'tool-approval-value';
    value.textContent = valueText;
    row.appendChild(label);
    row.appendChild(value);
    return row;
}

function dismissToolApproval() {
    var widget = document.getElementById('tool-approval-widget');
    if (widget) widget.parentNode.removeChild(widget);
    _maybeHilLeave();
}

function submitToolApproval(requestId, approved) {
    var widget = document.getElementById('tool-approval-widget');
    var chatId   = widget ? widget.getAttribute('data-chat-id')   : '';
    var toolName = widget ? widget.getAttribute('data-tool-name') : '';
    var turnReqId = widget ? widget.getAttribute('data-turn-req-id') : '';
    var checkedRadio = document.querySelector('input[name="tool-approval-followup"]:checked');
    var writeAccess = widget && widget.__writeAccess;
    if (writeAccess && (writeAccess.version !== 1 || !(writeAccess.expiresAt > Date.now() / 1000))) approved = false;
    var followUp = (!writeAccess && approved && checkedRadio) ? checkedRadio.value : 'none';
    if (followUp === 'session') {
        _drainQueuedSessionAutoApprovals(toolName);
    }
    if (widget) widget.parentNode.removeChild(widget);
    if (typeof davisToolApprovalResponse === 'function') {
        davisToolApprovalResponse(requestId, String(approved), chatId || '', toolName || '', followUp, turnReqId || '', writeAccess ? '1' : '');
    }
    _drainAnyHilQueue();
}

// =============================================================================
/**
 * 승인 카드 "작업 대상" 미리보기 — 앞 8줄·800자 중 먼저 걸리는 쪽에서 자르고 숨긴 양을 표식으로 돌려준다.
 * 줄바꿈 없는 아주 긴 한 줄도 글자 수로 자른다. 다 보이면 표식은 빈 문자열이다.
 */
function approvalPrimaryPreview(text) {
    var maxLines = 8;
    var maxChars = 800;
    var full = String(text);
    var lines = full.split('\n');
    var byLines = lines.length > maxLines ? lines.slice(0, maxLines).join('\n') : full;
    if (byLines.length > maxChars) {
        return { text: full.slice(0, maxChars), more: '… 외 ' + (full.length - maxChars) + '자 · 펼치기' };
    }
    if (byLines !== full) {
        return { text: byLines, more: '… 외 ' + (lines.length - maxLines) + '줄 · 펼치기' };
    }
    return { text: full, more: '' };
}

// DC-776: Plan Approval Modal (propose_plan HIL interrupt)
// =============================================================================

/** 병렬 plan_approval FIFO 큐 — 다른 kind 와 같은 단일 표시 정책. */
var _planApprovalQueue = [];

function showPlanApproval(planId, summary, chatId, turnReqId) {
    if (window.__davisHistoryLoading) return;
    _planApprovalQueue.push({ planId: planId, summary: summary, chatId: chatId, turnReqId: turnReqId });
    _drainPlanApprovalQueue();
}

function _drainPlanApprovalQueue() {
    if (_isAnyHilCardOpen()) {
        return;
    }
    if (_planApprovalQueue.length === 0) {
        _maybeHilLeave();
        return;
    }
    var next = _planApprovalQueue.shift();
    _renderPlanApproval(next.planId, next.summary, next.chatId, next.turnReqId);
}

function dismissPlanApproval() {
    var widget = document.getElementById('plan-approval-widget');
    if (widget) widget.parentNode.removeChild(widget);
    _maybeHilLeave();
}

function _renderPlanApproval(planId, summary, chatId, turnReqId) {
    if (typeof window.davisHilEnter === 'function') window.davisHilEnter();
    window.__davisHilActive = true;
    if (typeof dPlanApprovalDisplayed === 'function') {
        dPlanApprovalDisplayed(planId, chatId || '', turnReqId || '');
    }

    // 인라인 카드 — 질문 카드와 같은 비차단 스타일로 #content 에 표시 (오버레이 없음)
    var widget = document.createElement('div');
    widget.id = 'plan-approval-widget';
    widget.className = 'hil-question-widget';
    widget.setAttribute('data-plan-id', planId);
    widget.setAttribute('data-chat-id', chatId || '');
    widget.setAttribute('data-turn-req-id', turnReqId || '');

    // 헤더
    var header = document.createElement('div');
    header.className = 'hil-header';
    var title = document.createElement('span');
    title.className = 'hil-header-title';
    title.textContent = '실행 계획 검토';
    header.appendChild(title);
    widget.appendChild(header);

    // 계획 본문
    var bodyWrap = document.createElement('div');
    bodyWrap.style.padding = '12px';

    var summaryLabel = document.createElement('div');
    summaryLabel.className = 'tool-approval-label';
    summaryLabel.textContent = '계획 요약';
    // summary는 Java FlexmarkParser가 변환한 HTML — innerHTML로 렌더링
    var summaryDiv = document.createElement('div');
    summaryDiv.className = 'ai-message-content';
    summaryDiv.style.maxHeight = '40vh';
    summaryDiv.style.overflowY = 'auto';
    summaryDiv.style.padding = '8px 10px';
    summaryDiv.style.borderRadius = '4px';
    summaryDiv.style.background = 'rgba(127,127,127,0.06)';
    summaryDiv.innerHTML = summary || '';
    bodyWrap.appendChild(summaryLabel);
    bodyWrap.appendChild(summaryDiv);

    // 코멘트 입력
    var commentLabel = document.createElement('div');
    commentLabel.className = 'tool-approval-label';
    commentLabel.style.marginTop = '10px';
    commentLabel.textContent = '코멘트 (선택)';
    var commentArea = document.createElement('textarea');
    commentArea.id = 'plan-approval-comment';
    commentArea.rows = 2;
    commentArea.placeholder = '거부 사유 또는 수정 방향을 입력하세요...';
    commentArea.style.width = '100%';
    commentArea.style.boxSizing = 'border-box';
    commentArea.style.resize = 'vertical';
    commentArea.style.fontSize = '12px';
    bodyWrap.appendChild(commentLabel);
    bodyWrap.appendChild(commentArea);

    widget.appendChild(bodyWrap);

    // 푸터
    var footer = document.createElement('div');
    footer.className = 'hil-footer';
    var denyBtn = document.createElement('button');
    denyBtn.className = 'hil-cancel-button';
    denyBtn.textContent = '거부';
    denyBtn.onclick = function() { submitPlanApproval(planId, false); };
    var approveBtn = document.createElement('button');
    approveBtn.className = 'hil-submit-button';
    approveBtn.textContent = '승인 후 실행';
    approveBtn.onclick = function() { submitPlanApproval(planId, true); };
    footer.appendChild(denyBtn);
    footer.appendChild(approveBtn);
    widget.appendChild(footer);

    var contentEl = document.getElementById('content');
    if (contentEl) {
        contentEl.appendChild(widget);
        contentEl.scrollTop = contentEl.scrollHeight;
    }
    // 비차단 카드 — 입력창 포커스를 훔치지 않는다(대기 중 타이핑·큐잉이 정상 동작).
}

function submitPlanApproval(planId, approved) {
    var widget = document.getElementById('plan-approval-widget');
    var chatId    = widget ? widget.getAttribute('data-chat-id')    : '';
    var turnReqId = widget ? widget.getAttribute('data-turn-req-id') : '';
    var commentEl = document.getElementById('plan-approval-comment');
    var comment   = commentEl ? commentEl.value.trim() : '';

    if (widget) widget.parentNode.removeChild(widget);

    if (typeof dPlanApprovalResponse === 'function') {
        dPlanApprovalResponse(planId, String(approved), comment, chatId || '', turnReqId || '');
    }
    _drainAnyHilQueue();
}


// ========== Turn Review Panel (ADR-038) ==========
//
// turn_changes / turn_status 페이로드 도착 시 사용하는 패널. turnId 기반 DOM.
//
// IDE는 Turn Review Surface 역할만 한다:
// - 파일/hunk 단위 결정 UI 없음 (footer turn-level 버튼만)
// - IDE가 디스크 write 하지 않음 (Runtime이 직접 write 완료 상태)
// - 변경 파일 목록 + diff text preview + 턴 단위 Accept/Reject 만 제공

/**
 * Render Turn Review Panel into the chat area.
 * Called from Java: browser.execute("renderTurnReview('...')").
 */
function renderTurnReview(reviewJson) {
    try {
        var review = JSON.parse(reviewJson);
        var turnId = review.turnId || '';
        var panelId = 'turn-review-panel-' + turnId;

        // 동일 turnId 패널이 이미 있으면 footer/상태만 갱신 (status 전이 시).
        var existing = document.getElementById(panelId);
        var html = buildTurnReviewHtml(review);

        if (existing) {
            existing.innerHTML = html;
            existing.setAttribute('data-status', review.status || '');
            debouncedScroll();
            return;
        }

        // post-ack-reject-flip: 새 turn panel 이 생기면 기존 turn-review-panel 들은
        // 더 이상 마지막 turn 이 아니므로 footer 의 적용/거부 버튼을 비활성화한다.
        // backend 의 finalize_pending 후 notification 도착 전이라도 즉시 다운그레이드.
        deactivatePriorTurnReviewPanels(panelId);

        var container = document.createElement('div');
        container.id = panelId;
        container.className = 'diff-engine-panel turn-review-panel';
        container.setAttribute('data-turn-id', turnId);
        container.setAttribute('data-status', review.status || '');
        container.innerHTML = html;

        // 박스를 발생한 턴 메시지 아래에 앵커.
        // DC-1072 1순위: chatTurnId 로 턴 컨테이너의 data-turn-id 를 찾는다. 이 값은 채팅 턴 uuid 라
        //   HIL interrupt/resume 으로 한 턴이 여러 streamId 로 쪼개져도 불변이므로 가장 정확하다.
        // DC-1062 2순위: chatTurnId 를 못 싣는 구버전 runtime/history 호환 — envelope streamId 로
        //   data-stream-id 를 찾는다.
        // 3순위: 둘 다 없을 때만 현재 스트리밍 메시지로 폴백(도착 시점 추측) — 하단 추락 방지.
        var targetMsg = null;
        if (review.chatTurnId) {
            targetMsg = document.querySelector('[data-turn-id="' + review.chatTurnId + '"]');
        }
        if (!targetMsg && review.streamId) {
            targetMsg = document.querySelector('[data-stream-id="' + review.streamId + '"]');
        }
        if (!targetMsg && _currentStreamingMessageId) {
            targetMsg = document.getElementById('message-' + _currentStreamingMessageId) || document.getElementById(_currentStreamingMessageId);
        }

        if (targetMsg) {
            var thinkingEl = targetMsg.querySelector('.taz-thinking');
            if (thinkingEl) {
                targetMsg.insertBefore(container, thinkingEl);
            } else {
                targetMsg.appendChild(container);
                // 스트림 진행 중일 때만 재부착 — 종료 후 도착한 turn_status/turn_changes 의
                // 패널 렌더가 스피너를 되살리면 제거 주체가 없어 영구 잔존한다 (renderDiffPanel 동일)
                if (window.__davisStreamActive) {
                    showDavisingIndicator(targetMsg);
                }
            }
        } else {
            var chatMessages = document.getElementById('content');
            if (!chatMessages) {
                console.error('content element not found');
                return;
            }
            chatMessages.appendChild(container);
        }

        renderRollbackButtons();
        debouncedScroll();
    } catch (e) {
        console.error('renderTurnReview error:', e);
    }
}

/**
 * 새 turn panel 이 추가될 때 기존 turn-review-panel 들의 footer 를
 * 결과 라벨만 남기도록 다운그레이드한다. 마지막 turn 한정 적용/거부 버튼 활성.
 */
function deactivatePriorTurnReviewPanels(newPanelId) {
    var panels = document.querySelectorAll('.turn-review-panel');
    for (var i = 0; i < panels.length; i++) {
        var p = panels[i];
        if (p.id === newPanelId) continue;
        p.setAttribute('data-finalized', '1');
        var footer = p.querySelector('.diff-panel-footer');
        if (footer) {
            var statusAttr = p.getAttribute('data-status') || '';
            var label = turnReviewStatusLabel(statusAttr);
            footer.innerHTML = '<span class="turn-review-result">' + label + '</span>';
        }
        var hint = p.querySelector('.turn-review-provisional-hint');
        if (hint) {
            hint.parentNode.removeChild(hint);
        }
        // 이전(비활성) turn 의 파일단위 되돌리기 버튼 제거 — 되돌리기 창구는 현재 활성
        // turn(마지막 대화)에서만 열린다 (ADR-025 §2 비차단 undo). 파일 경로 링크(diff
        // 열기)는 유지되어 이전 turn 변경 확인에는 영향이 없다.
        var undoButtons = p.querySelectorAll('.turn-review-file-undo');
        for (var j = 0; j < undoButtons.length; j++) {
            if (undoButtons[j].parentNode) {
                undoButtons[j].parentNode.removeChild(undoButtons[j]);
            }
        }
    }
}

/**
 * 기존 turn review panel의 상태/footer를 갱신한다 (turn_status notification 처리용).
 * 패널 자체가 없으면 renderTurnReview를 호출.
 */
function updateTurnReviewStatus(reviewJson) {
    try {
        var review = JSON.parse(reviewJson);
        var turnId = review.turnId || '';
        var panelId = 'turn-review-panel-' + turnId;
        var existing = document.getElementById(panelId);
        if (!existing) {
            // 아직 panel이 없으면 전체 렌더 (file 정보가 없을 수 있어도 status는 표시)
            renderTurnReview(reviewJson);
            return;
        }
        // 기존 file 목록을 보존하기 위해 footer + status badge만 갱신.
        existing.setAttribute('data-status', review.status || '');
        existing.setAttribute('data-finalized', review.isFinalized ? '1' : '0');
        var statusBadge = existing.querySelector('.turn-review-status');
        if (statusBadge) {
            var badgeText = turnReviewBadgeText(review);
            statusBadge.textContent = badgeText;
            statusBadge.className = turnReviewStatusClass(review);
            statusBadge.style.display = badgeText ? '' : 'none';
        }
        var footer = existing.querySelector('.diff-panel-footer');
        if (footer) {
            footer.innerHTML = buildTurnReviewFooterInner(review);
        }
        // 기존 provisional hint 가 DOM 에 남아 있으면 제거 (이전 빌드 호환).
        var hint = existing.querySelector('.turn-review-provisional-hint');
        if (hint) {
            hint.parentNode.removeChild(hint);
        }
        renderRollbackButtons();
    } catch (e) {
        console.error('updateTurnReviewStatus error:', e);
    }
}

function buildTurnReviewHtml(review) {
    var files = review.files || [];
    var totalFiles = (review.summary && review.summary.files) || review.totalFiles || files.length;
    var totalAdditions = (review.summary && review.summary.additions) || review.totalAdditions || 0;
    var totalDeletions = (review.summary && review.summary.deletions) || review.totalDeletions || 0;

    var html = '<div class="diff-panel-header">';
    html += '<span class="diff-panel-title">변경 사항</span>';

    // 배지 그룹 span 은 배지가 없어도 남긴다 — diff-panel-header 가 flex space-between 이라
    // 그룹이 빠지면 통계가 제목 옆으로 붙는다. 항상 3칸(제목|배지그룹|통계) 배치가 유지된다.
    // 상태 배지는 알릴 상태일 때만 보인다. 상태 갱신(updateTurnReviewStatus)이 같은 span 을 다시 쓰므로
    // 비어 있어도 span 은 두고 숨긴다.
    var badgeText = turnReviewBadgeText(review);
    html += '<span class="turn-review-badge-group">';
    html += '<span class="' + turnReviewStatusClass(review) + '"' + (badgeText ? '' : ' style="display:none"') + '>' + badgeText + '</span>';
    html += '</span>';
    // 검증은 배지가 아니라 요약 뒤 문구다 — 사유가 있는 미검증만 " · 사유" 로 붙는다.
    var verificationNote = turnReviewVerificationNote(review.verification);
    html += '<span class="diff-panel-info">' + totalFiles + '개 파일, +' + totalAdditions + ' -' + totalDeletions;
    if (verificationNote) {
        html += '<span title="' + escapeHtml(review.verification.reason) + '"> · ' + verificationNote + '</span>';
    }
    html += '</span>';
    html += '</div>';

    for (var i = 0; i < files.length; i++) {
        html += buildTurnReviewFileSection(files[i], review.turnId);
    }

    if (review.backupError) {
        html += '<div role="status">변경은 유지됐지만 복구 백업을 저장하지 못했습니다. 다음 연결에서 재시도합니다.</div>';
    }

    html += '<div class="diff-panel-footer">';
    html += buildTurnReviewFooterInner(review);
    html += '</div>';

    return html;
}

function buildTurnReviewFooterInner(review) {
    var turnId = review.turnId || '';
    if (review.isReplay) {
        return '<span class="turn-review-result">과거 턴 기록 (읽기 전용)</span>';
    }
    if (review.status === 'REJECTED' || review.status === 'REJECTING' || review.status === 'IN_PROGRESS' || !(review.files || []).length) {
        return '<span class="turn-review-result">' + turnReviewStatusLabel(review.status) + '</span>';
    }
    return '<button class="diff-btn diff-btn-cancel" data-turn-id="' + escapeHtml(turnId)
        + '" title="파일 변경만 되돌립니다. 대화는 유지됩니다."'
        + ' onclick="davisDiffTurnDecide(this.dataset.turnId, \'reject\')">전체 변경 되돌리기</button>';

}

/**
 * DC-976 — 파일 단위 undo (turn/reject with filePaths).
 * 사용자가 turn review panel의 파일 행 [되돌리기] 버튼을 클릭할 때 호출.
 * 확인 없이 즉시 Java 측 DiffController.rejectTurnFile로 위임.
 */
function davisDiffRejectTurnFile(turnId, filePath) {
    if (!turnId || !filePath) return;
    try {
        // Java: DiffController.rejectTurnFile(turnId, filePath)
        if (typeof davisRejectTurnFile === 'function') {
            davisRejectTurnFile(turnId, filePath);
        } else {
            console.error('davisRejectTurnFile not available');
        }
    } catch (e) {
        console.error('davisDiffRejectTurnFile error:', e);
    }
}

/**
 * DC-976 — Java에서 호출: turn/reject 응답 후 해당 파일 행을 패널에서 제거.
 * turnFinalized=false인 경우만 호출됨 (파일 단위 undo).
 */
function davisRemoveTurnReviewFileRow(turnId, filePath) {
    if (!turnId || !filePath) return;
    try {
        var panelId = 'turn-review-panel-' + turnId;
        var panel = document.getElementById(panelId);
        if (!panel) return;

        // 해당 파일의 diff-file-section 찾아서 제거
        var sections = panel.querySelectorAll('.diff-file-section');
        for (var i = 0; i < sections.length; i++) {
            var section = sections[i];
            var pathEl = section.querySelector('.diff-file-path');
            if (pathEl && pathEl.getAttribute('data-path') === filePath) {
                section.parentNode && section.parentNode.removeChild(section);
                logger.info('[DC-976] turn review file row removed: turn={} path={}', turnId, filePath);
                break;
            }
        }
    } catch (e) {
        console.error('davisRemoveTurnReviewFileRow error:', e);
    }
}

var _davisRollbackCheckpointIds = {};
var _davisRollbackDisabled = false;

function updateRollbackCheckpoints(checkpointsJson, inProgress) {
    try {
        var checkpoints = typeof checkpointsJson === 'string'
            ? JSON.parse(checkpointsJson || '[]')
            : (checkpointsJson || []);
        _davisRollbackCheckpointIds = {};
        _davisRollbackDisabled = !!inProgress;

        for (var i = 0; i < checkpoints.length; i++) {
            var turnId = checkpoints[i] && checkpoints[i].turnId;
            if (turnId) {
                _davisRollbackCheckpointIds[turnId] = true;
            }
        }
        renderRollbackButtons();
    } catch (e) {
        console.error('updateRollbackCheckpoints error:', e);
    }
}

function renderRollbackButtons() {
    var container = document.getElementById('content') || document.querySelector('.chat-messages') || document.body;
    if (!container) return;

    var oldButtons = container.querySelectorAll('.turn-rollback-button');
    for (var i = 0; i < oldButtons.length; i++) {
        oldButtons[i].parentNode && oldButtons[i].parentNode.removeChild(oldButtons[i]);
    }
    var oldHosts = container.querySelectorAll('.has-turn-rollback');
    for (var h = 0; h < oldHosts.length; h++) {
        oldHosts[h].classList.remove('has-turn-rollback');
    }

    var candidates = container.querySelectorAll('.chat-bubble[data-stream-id], .turn-review-panel[data-turn-id]');
    var attached = {};
    for (var c = 0; c < candidates.length; c++) {
        var node = candidates[c];
        var turnId = node.getAttribute('data-stream-id') || node.getAttribute('data-turn-id');
        if (!turnId || !_davisRollbackCheckpointIds[turnId] || attached[turnId]) continue;

        var status = node.getAttribute('data-status') || '';
        var finalized = node.getAttribute('data-finalized') === '1';
        if (!finalized && (status === 'IN_PROGRESS' || status === 'PENDING_USER_ACK' || status === 'PENDING_DECISION')) {
            continue;
        }

        attachRollbackButton(node, turnId, _davisRollbackDisabled);
        attached[turnId] = true;
    }
}

function attachRollbackButton(host, turnId, disabled) {
    if (!host || !turnId) return;
    host.classList.add('has-turn-rollback');
    var btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'turn-rollback-button';
    btn.setAttribute('data-turn-id', turnId);
    btn.title = disabled ? '응답 진행 중에는 되돌릴 수 없습니다' : '이 턴 이전 상태로 되돌리기';
    btn.innerHTML = '&#8630;';
    if (disabled) {
        btn.disabled = true;
    }
    btn.onclick = function(e) {
        e.preventDefault();
        e.stopPropagation();
        if (btn.disabled) return false;
        davisDiffRollbackConfirm(turnId);
        return false;
    };
    host.appendChild(btn);
}

function davisDiffRollbackConfirm(turnId) {
    var msg = '이 턴의 변경 직전 상태로 되돌립니다.\n이후 어시스턴트 응답도 대화에서 제거됩니다.\n계속하시겠습니까?';
    try {
        if (window.confirm(msg)) {
            davisDiffRewindToTurn(turnId);
        }
    } catch (e) {
        console.error('davisDiffRollbackConfirm error:', e);
        davisDiffRewindToTurn(turnId);
    }
}

/**
 * ADR-0002 — chat/rewound broadcast 수신 시 Java가 호출하는 JS 콜백.
 * targetTurnId 이후 chat history DOM 요소를 제거한다. 동일 chat이 아니면 무시.
 */
function davisChatRewound(chatId, targetTurnId) {
    if (!targetTurnId) return;
    try {
        // 현재 활성 chat이 아니면 무시.
        if (typeof getCurrentChatId === 'function') {
            var currentChat = getCurrentChatId();
            if (chatId && currentChat && currentChat !== chatId) {
                return;
            }
        }

        // data-stream-id 또는 data-turn-id로 마킹된 메시지 노드들을 찾는다.
        // target 이후 (DOM 순서상 뒤쪽) 노드 모두 제거.
        var container = document.getElementById('content') || document.querySelector('.chat-messages') || document.getElementById('chatMessages') || document.body;
        if (!container) return;

        var nodes = container.querySelectorAll('.chat-bubble[data-stream-id], .turn-review-panel[data-turn-id]');
        var found = false;
        var toRemove = [];
        for (var i = 0; i < nodes.length; i++) {
            var node = nodes[i];
            var id = node.getAttribute('data-stream-id') || node.getAttribute('data-turn-id');
            var removeNode = node.classList && node.classList.contains('turn-review-panel')
                ? (node.closest ? (node.closest('.chat-bubble') || node) : node)
                : node;
            if (found) {
                if (toRemove.indexOf(removeNode) < 0) toRemove.push(removeNode);
            } else if (id === targetTurnId) {
                found = true;
                if (toRemove.indexOf(removeNode) < 0) toRemove.push(removeNode);
            }
        }
        for (var r = 0; r < toRemove.length; r++) {
            toRemove[r].parentNode && toRemove[r].parentNode.removeChild(toRemove[r]);
        }

        // active turn review 패널이 rewind 대상 turn이면 닫는다.
        var panels = container.querySelectorAll('.turn-review-panel[data-turn-id]');
        for (var p = 0; p < panels.length; p++) {
            if (panels[p].getAttribute('data-turn-id') === targetTurnId) {
                panels[p].parentNode && panels[p].parentNode.removeChild(panels[p]);
            }
        }
        renderRollbackButtons();

        console.log('[ADR-0002] davisChatRewound applied: target=', targetTurnId);
    } catch (e) {
        console.error('davisChatRewound error:', e);
    }
}


function turnReviewStatusClass(review) {
    // 클래스 속성에 그대로 들어가므로 상태 값의 영문 소문자·밑줄만 남긴다.
    var statusLower = (review && review.status || '').toLowerCase().replace(/[^a-z_]/g, '');
    var cls = 'turn-review-status turn-review-status-' + statusLower;
    return cls;
}

/**
 * 긴 경로를 앞에서 줄인다. 파일명은 반드시 남기고 그 앞 디렉터리를 들어가는 만큼만 붙인다.
 * 뒤를 자르면(text-overflow) 정작 알아야 할 파일명이 사라지므로 앞을 줄인다.
 * 전체 경로는 호출부에서 title 로 유지한다.
 */
function truncatePathForDisplay(path, maxLen) {
    maxLen = maxLen || 60;
    if (!path) return '';
    var norm = path.replace(/\\/g, '/');
    if (norm.length <= maxLen) return norm;

    var segs = norm.split('/');
    var name = segs[segs.length - 1];
    // 파일명 자체가 한도를 넘으면 파일명 뒷부분만 남긴다.
    if (name.length + 2 >= maxLen) {
        return '…' + name.slice(name.length - (maxLen - 1));
    }
    var out = name;
    for (var i = segs.length - 2; i >= 0; i--) {
        var next = segs[i] + '/' + out;
        if (next.length + 2 > maxLen) break;
        out = next;
    }
    return '…/' + out;
}

function buildTurnReviewFileSection(file, turnId) {
    var path = file.path || '';
    var operation = file.operation || 'modify';
    var additions = file.additions || 0;
    var deletions = file.deletions || 0;

    var iconText = 'M';
    var iconClass = 'diff-file-icon diff-file-icon-modify';
    if (operation === 'create') { iconText = 'C'; iconClass = 'diff-file-icon diff-file-icon-create'; }
    else if (operation === 'delete') { iconText = 'D'; iconClass = 'diff-file-icon diff-file-icon-delete'; }

    var statsText = '+' + additions + ' -' + deletions;
    if (operation === 'create') statsText = '+' + additions;
    if (operation === 'delete') statsText = '-' + deletions;
    var opLabel = operation === 'create' ? '새 파일' : operation === 'delete' ? '삭제' : '수정';

    // V2 후속: 패널에서는 diff 텍스트를 노출하지 않는다 (에디터 inline diff로 표시).
    // 파일 경로 클릭 시 에디터가 열리고 inline diff 마커가 부착된다.
    // DC-976: 파일 단위 [되돌리기] 버튼 추가
    var html = '<div class="diff-file-section">';
    html += '<div class="diff-file-header">';
    html += '<span class="' + iconClass + '" title="' + opLabel + '">' + iconText + '</span> ';
    html += '<span class="diff-file-path diff-file-clickable turn-review-open-file"'
          + ' title="파일 열기 (에디터에서 inline diff 확인): ' + escapeHtml(path) + '"'
          + ' data-turn-id="' + escapeHtml(turnId || '') + '"'
          + ' data-path="' + escapeHtml(path) + '">'
          + escapeHtml(truncatePathForDisplay(path)) + '</span> ';
    html += '<span class="diff-file-stats" title="추가: ' + additions + '줄, 삭제: ' + deletions + '줄">' + statsText + '</span>';
    // DC-1542: 파일 단위 undo 버튼 — Windows 절대경로(백슬래시 포함)를 onclick 인라인 JS
    // 문자열 리터럴에 직접 넣으면 인식 못 하는 이스케이프(\U, \A 등)로 백슬래시가 사라져
    // filePath가 깨진다. turn-review-open-file과 동일하게 data-* 속성 + 이벤트 위임으로 전달한다.
    html += '<button class="turn-review-file-undo" title="이 파일의 변경만 되돌리기"'
          + ' data-turn-id="' + escapeHtml(turnId || '') + '"'
          + ' data-path="' + escapeHtml(path) + '">되돌리기</button>';
    if (file.conflictReason) {
        html += '<span class="turn-review-conflict-reason" title="conflict reason">' + escapeHtml(file.conflictReason) + '</span>';
    }
    html += '</div>';
    html += '</div>';
    return html;
}

document.addEventListener('click', function(e) {
    var el = e.target;
    while (el && el !== document) {
        if (el.classList && el.classList.contains('turn-review-open-file')) {
            e.preventDefault();
            e.stopPropagation();
            var turnId = el.getAttribute('data-turn-id') || '';
            var path = el.getAttribute('data-path') || '';
            try {
                davisTurnReviewOpenFile(turnId, path);
            } catch (err) {
                console.error('turn review open file failed:', err);
            }
            return;
        }
        // DC-1542: 파일 단위 되돌리기 버튼 — data-* 속성에서 원본 경로를 그대로 읽어
        // JS 문자열 리터럴 이스케이프 손상 없이 Java로 전달한다.
        if (el.classList && el.classList.contains('turn-review-file-undo')) {
            e.preventDefault();
            e.stopPropagation();
            var undoTurnId = el.getAttribute('data-turn-id') || '';
            var undoPath = el.getAttribute('data-path') || '';
            davisDiffRejectTurnFile(undoTurnId, undoPath);
            return;
        }
        el = el.parentNode;
    }
});

/**
 * 상태 라벨. 변경이 이미 적용된 정상 상태(PENDING_DECISION·PENDING_USER_ACK·ACCEPTED·USER_ACKED)는
 * 알릴 것이 없으므로 빈 문자열이다. 진행 중·되돌림·실패처럼 사용자가 알아야 하는 상태만 라벨을 낸다.
 */
function turnReviewStatusLabel(status) {
    switch (status) {
        case 'PENDING_DECISION':
        case 'PENDING_USER_ACK':
        case 'USER_ACKED':
        case 'ACCEPTED': return '';
        case 'IN_PROGRESS': return '진행 중';
        case 'ACCEPTING': return '적용 중...';
        case 'REJECTING': return '되돌리는 중...';
        case 'REJECTED': return '되돌림';
        case 'FAILED': return '실패';
        default: return escapeHtml(status || '');
    }
}

/**
 * 머리 상태 배지 글자. 다시 불러온 과거 턴도 같은 규칙이고, status 를 당시 값 그대로 싣고 오므로
 * 진행형 상태만 추가로 숨긴다(되돌림·실패는 남긴다). 읽기 전용임은 footer 가 알린다.
 */
function turnReviewBadgeText(review) {
    var status = review.status;
    if (review.isReplay && (status === 'IN_PROGRESS' || status === 'ACCEPTING' || status === 'REJECTING')) return '';
    return turnReviewStatusLabel(status);
}

/**
 * 검증 사유를 머리 요약 뒤에 붙일 짧은 문구로 바꾼다. 붙일 것이 없으면 빈 문자열.
 * 분류는 런타임 문구의 접두어·부분 문자열에 묶여 있다 — 런타임 문구(edit_turn_verification.py 의 사유,
 * diff_engine/rpc/handlers.py 의 VERIFICATION_UNJUDGED_REASON, "검증 기회가 없었습니다" 로 끝나는 강제 종료
 * 사유 7곳)가 바뀌면 함께 고친다. VS Code·IntelliJ·Desktop 의 같은 함수도 같이 고친다.
 * 런타임 사유 사례(protocol 픽스처 checkpoint.verification_reasons.cases.json)로 시험한다 —
 * 런타임 문구가 바뀌면 동기화 PR 에서 tests/turn-review-verification-reasons.test.cjs 가 깨진다.
 * 사유 문자열은 런타임 편집 턴 검증(edit_turn_verification·강제 종료 가드·turn_changes 발행)이 만든다.
 * "사유 미상"과 판정 전 발행("판정 미완료 …")은 사용자가 할 일이 없으므로 표시하지 않는다.
 */
function turnReviewVerificationNote(verification) {
    if (!verification || verification.status !== 'unverified') return '';
    var reason = String(verification.reason || '').trim();
    if (!reason || reason === '사유 미상' || reason.indexOf('판정 미완료') === 0) return '';
    if (reason.indexOf('동일 검증 커맨드 반복 실패') === 0) return '검증 반복 실패';
    if (reason.indexOf('검증 커맨드 실패') === 0) return '검증 실패';
    if (reason.indexOf('검증 기회가 없었습니다') >= 0) return '검증 전 중단';
    // 나머지는 모델이 선언한 검증 생략 사유다. 원문은 툴팁으로 남긴다.
    return '검증 생략';
}

// Retry status affects rendering only; lifecycle and activity still belong to the existing spinner.
(function installRetryStatus() {
    var owner = null;
    var stream = null;
    var calls = Object.create(null);
    var displayedCall = null;
    var suspended = false;
    function canonical(id) {
        return typeof resolveBubbleMessageId === 'function' ? resolveBubbleMessageId(id) : id;
    }
    function instance() {
        if (!owner) return null;
        var el = document.getElementById(owner) || document.getElementById('message-' + owner);
        var container = el && el.querySelector('.taz-thinking');
        return container && container.__davisInstance;
    }
    function clear() {
        var inst = instance();
        if (inst && typeof inst.setStatusOverride === 'function') inst.setStatusOverride(null);
        displayedCall = null;
    }
    function reset() { clear(); stream = null; calls = Object.create(null); }
    window.davisClearRetryStatus = function() { reset(); suspended = true; };
    function wrap(name, before) {
        var original = window[name];
        if (typeof original !== 'function') return;
        window[name] = function() { before.apply(null, arguments); return original.apply(this, arguments); };
    }
    wrap('davisOnStreamStart', function(messageId) {
        reset(); owner = canonical(messageId); suspended = false;
    });
    wrap('davisOnStreamEnd', function() { reset(); suspended = true; });
    wrap('davisHilEnter', function() { reset(); suspended = true; });
    wrap('davisSetMode', function(mode) { if (mode === 'idle') { reset(); suspended = true; } });
    wrap('davisSetProgressForMessage', function(messageId, mode) {
        if (canonical(messageId) === owner && mode === 'idle') { reset(); suspended = true; }
    });
    // Real main-lane activity can remove the visual override, without rewriting hint or mode.
    wrap('davisNoteActivity', clear);
    window.davisApplyRetryStatus = function(messageId, streamId, data) {
        if (suspended || !window.__davisStreamActive || window.__davisHilActive
                || window.__davisHistoryLoading || canonical(messageId) !== owner
                || typeof streamId !== 'string' || !streamId || !data
                || data.isReplay === true || data.streamRole === 'sub' || data.taskId) return;
        var status = data.retryStatus;
        if (!status || typeof status !== 'object' || Array.isArray(status)
                || status.version !== 1 || !Number.isSafeInteger(status.sequence) || status.sequence < 1
                || !Number.isSafeInteger(status.attempt) || status.attempt < 1
                || typeof status.callId !== 'string' || !status.callId
                || ['waiting', 'retrying', 'recovered', 'exhausted'].indexOf(status.phase) < 0
                || ['rate_limit', 'timeout', 'connection', 'server_error', 'transient_http'].indexOf(status.reason) < 0
                || (status.statusCode != null && (!Number.isInteger(status.statusCode)
                    || status.statusCode < 100 || status.statusCode > 599))
                || (status.phase === 'waiting' && (typeof status.waitSeconds !== 'number'
                    || !Number.isFinite(status.waitSeconds) || status.waitSeconds < 0))) return;
        if (stream !== null && stream !== streamId) return;
        var previous = calls[status.callId];
        if (previous && (previous.closed || status.sequence <= previous.sequence)) return;
        var inst = instance();
        if (!inst || typeof inst.setStatusOverride !== 'function') return;
        stream = streamId;
        var closed = status.phase === 'recovered' || status.phase === 'exhausted';
        calls[status.callId] = { sequence: status.sequence, closed: closed };
        if (closed) {
            if (displayedCall === status.callId) clear();
            return;
        }
        var reason = { rate_limit: '요청 제한', timeout: '응답 시간 초과', connection: '연결 오류',
            server_error: '서버 오류', transient_http: '요청 오류' }[status.reason];
        if (status.statusCode != null) reason += '(' + status.statusCode + ')';
        var text = reason + ' · ' + (status.phase === 'waiting'
            ? status.waitSeconds + '초 대기 중' : '요청 ' + status.attempt + '회차 재시도 중');
        displayedCall = status.callId;
        inst.setStatusOverride(text);
    };
})();
