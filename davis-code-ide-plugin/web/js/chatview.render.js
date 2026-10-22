/* ChatView - DC-822 턴 인터리빙 렌더링 (텍스트 segment + 도구 그룹)
 * --------------------------------------------------------------------------
 * 이 파일은 chatview.js 에서 분리한 DC-822 렌더링 묶음이다.
 * 한 턴 안에서 텍스트 segment 노드와 도구 그룹(taz)을 도착 순서대로 인터리빙해 그린다.
 * ChatViewHtmlLoader 가 chatview.js 와 함께 하나의 <script> 로 이어붙여 주입하므로
 * 여기 함수들은 chatview.js 와 동일한 전역 스코프에서 동작한다(상호 호출/전역 var 공유).
 * 외부 의존: collapseOpenTazGroups, scheduleAssistantRailRefresh, renderCodeForElement,
 *           debouncedScroll, morphdom (모두 chatview.js / 라이브러리의 전역).
 */

// ============================================================================
// DC-822: semantic segment 노드 (턴 컨테이너 안 인터리빙)
// ----------------------------------------------------------------------------
// 한 턴(=메시지 컨테이너 {reqId}_ai) 안에서 텍스트 segment 노드와 도구 그룹(taz)을
// 도착 순서대로 자식으로 둔다. segment 노드는 cc-assistant-message--{semanticType}
// 클래스를 달고, type_revision 으로 클래스만 교체된다(내용 유지).
// 아래 함수들은 segmentId 가 있는 신경로에서만 Java가 호출한다. (구버전 → 미호출)
// ============================================================================

/** 턴 컨테이너(.chat-bubble.you, 어시스턴트 버블) element 반환. messageId = reqId_ai. */
function getTurnContainer(messageId) {
    return document.getElementById('message-' + resolveBubbleMessageId(messageId)) || document.getElementById(messageId);
}

/**
 * 노드를 컨테이너 끝(단, diff 패널·davising 인디케이터 앞)에 도착 순서로 삽입.
 * 이미 컨테이너 자식이면 위치를 보존(재정렬하지 않음) — 먼저 들어온 노드가 위에 남는다.
 * .diff-engine-panel(.turn-review-panel 포함)이 있으면 그 앞이 앵커 — diff가 항상 맨 아래 유지.
 */
function appendTurnNode(container, node) {
    if (!container || !node) return;
    if (node.parentNode === container) return; // 이미 배치됨 → 순서 보존
    // DC-822: 새 노드(텍스트 래퍼/새 도구 그룹)가 붙기 직전 = 직전 도구 그룹이 닫힘 → 다중이면 접는다.
    collapseOpenTazGroups(container);
    // 새 노드가 붙는다 = 추론 구간이 끝났다. 별도 종료 프레임 없이 여기서 라벨을 확정한다.
    closeOpenThinkingBlock(container);
    var anchor = container.querySelector(':scope > .diff-engine-panel') ||
                 container.querySelector(':scope > .taz-thinking') ||
                 container.querySelector(':scope > .cc-interrupted-label');
    if (anchor) {
        container.insertBefore(node, anchor);
    } else {
        container.appendChild(node);
    }
    updateTurnHeaderMeta(container);
}

/** segment 노드에서 cc-assistant-message--* 클래스만 교체(나머지 클래스는 유지). */
function setSegmentSemanticType(node, semanticType) {
    if (!node) return;
    var kept = (node.className || '').split(/\s+/).filter(function (c) {
        return c && c.indexOf('cc-assistant-message--') !== 0;
    });
    if (semanticType) {
        kept.push('cc-assistant-message--' + semanticType);
    }
    node.className = kept.join(' ');
}

/**
 * DC-822: segmentId 에 해당하는 텍스트 segment 래퍼(.cc-assistant-message[data-seg])를
 * 컨테이너 안에서 찾거나 새로 만든다. 래퍼 안에 incremental .text-block 단락들이 들어가
 * 기존 morphdom 렌더(코드 하이라이트 보존)를 그대로 유지하면서 semanticType 스타일만 입힌다.
 * semanticType 이 오면 클래스 갱신(정정 전 임시 type 변동 반영).
 */
function getOrCreateSegmentWrapper(container, segmentId, semanticType) {
    if (!container) return null;
    // 첫 콘텐츠 노드가 생기는 즉시 빈 상태 해제 → 도트/rail이 텍스트와 함께 등장.
    container.classList.remove('ai-message-empty');
    var segId = String(segmentId);
    // "열린" 텍스트 래퍼 = diff 패널·davising(.taz-thinking) 앞 마지막 의미 노드.
    // 같은 segment면 재사용. 도구 등 다른 노드가 끼면 같은 segmentId여도 새 래퍼를 만든다
    // (segmentId가 도구 전후로 재사용되어도 옛 래퍼(중간)에 텍스트가 끼는 것을 방지).
    var anchor = container.querySelector(':scope > .diff-engine-panel') ||
                 container.querySelector(':scope > .taz-thinking') ||
                 container.querySelector(':scope > .cc-interrupted-label');
    var last = anchor ? anchor.previousElementSibling : container.lastElementChild;
    if (last && last.classList && last.classList.contains('cc-assistant-message') &&
        last.getAttribute('data-seg') === segId) {
        if (semanticType) setSegmentSemanticType(last, semanticType);
        return last;
    }
    var wrapper = document.createElement('div');
    wrapper.className = 'cc-assistant-message';
    wrapper.setAttribute('data-seg', segId);
    // DC-3038: 래퍼를 만든 스트림 표식 — segmentId 는 스트림마다 1부터 다시 매겨지므로(HIL 재개 스트림은
    // 같은 턴 컨테이너를 이어 쓴다) 철회가 재개 전 스트림의 같은 번호 래퍼를 지우지 않게 한다.
    var segStream = container.getAttribute('data-stream-id');
    if (segStream) {
        wrapper.setAttribute('data-seg-stream', segStream);
    }
    if (semanticType) {
        wrapper.classList.add('cc-assistant-message--' + semanticType);
    }
    var railDot = document.createElement('span');
    railDot.className = 'cc-rail-dot';
    wrapper.appendChild(railDot);
    appendTurnNode(container, wrapper);
    return wrapper;
}

/**
 * DC-822: type_revision — 대상 segment 노드의 semanticType 클래스만 swap(내용/노드 유지).
 * 대상이 없거나 이미 같은 type이면 no-op.
 */
function reviseSegmentType(messageId, segmentId, semanticType) {
    var container = getTurnContainer(messageId);
    if (!container) return;
    // 같은 segmentId 래퍼가 여러 개일 수 있으니 뒤에서부터 매칭(가장 최근 = 정정 대상).
    var nodes = container.querySelectorAll(':scope > .cc-assistant-message[data-seg="' + String(segmentId) + '"]');
    var node = nodes.length ? nodes[nodes.length - 1] : null;
    if (!node) return;
    if (node.classList.contains('cc-assistant-message--' + semanticType)) return;
    setSegmentSemanticType(node, semanticType);    scheduleAssistantRailRefresh(container);
}

/**
 * DC-3038: text_retract — 대상 segment 래퍼(말풍선)를 지운다. 런타임이 같은 턴 안에서 모델을 다시 불러
 * 그 segment 를 대체했다(대체 텍스트는 뒤이어 새 segmentId 로 와서 새 래퍼가 된다).
 * 대상 규칙은 reviseSegmentType 과 같다 — 같은 segmentId 래퍼 중 가장 최근. 대상이 없으면 no-op.
 * 단 현재 스트림(컨테이너 data-stream-id)이 만든 래퍼만 본다 — HIL 재개 스트림은 번호를 1부터 다시 매긴다.
 * Java 는 호출 전에 미확정 꼬리를 확정 렌더해 두므로 아직 그려지지 않은 텍스트가 뒤늦게 붙지 않는다.
 */
function retractSegment(messageId, segmentId) {
    var container = getTurnContainer(messageId);
    if (!container) return;
    // 현재 스트림이 만든 래퍼만 대상이다 (재개 전 스트림의 같은 번호 래퍼 보호). 스트림 표식이 없는
    // 컨테이너(구버전 경로)는 표식 없이 찾는다.
    var stream = container.getAttribute('data-stream-id');
    var selector = ':scope > .cc-assistant-message[data-seg="' + String(segmentId) + '"]' +
        (stream ? '[data-seg-stream="' + stream + '"]' : '');
    var nodes = container.querySelectorAll(selector);
    var node = nodes.length ? nodes[nodes.length - 1] : null;
    if (!node) return;
    node.parentNode.removeChild(node);
    // 지운 말풍선이 유일한 본문이었으면 빈 상태로 되돌린다 — rail 은 대체 텍스트와 함께 다시 나타난다.
    var hasBody = container.querySelector(
        '.text-block, .diff-engine-panel, .tool-container, .agent-task-container, .message-content, .taz-area'
    ) || (typeof findTazAreaForMessage === 'function' && findTazAreaForMessage(container));
    if (!hasBody) {
        container.classList.add('ai-message-empty');
    }
    updateTurnHeaderMeta(container);
    scheduleAssistantRailRefresh(container);
}

/**
 * DC-822: 스트림 종료 시 마지막 segment 의 텍스트를 풀 마크다운으로 확정 렌더.
 * throttle 로 누락된 마지막 청크를 flush 하고, 스트리밍 파서가 남긴 미완성 마크다운을 마감한다.
 *
 * 기존 블록은 in-place 로만 갱신한다. segmentId 가 있는데 그 래퍼가 아직 없으면(세그먼트의 모든
 * 청크가 throttle 에 걸려 updateLastParagraph 가 한 번도 렌더하지 않은 경우) 래퍼와 블록을 만들어
 * 넣는다 — Java 는 이 호출 뒤 확정 커서를 전진시켜 같은 텍스트를 다시 보내지 않으므로, 여기서
 * 버리면 답변이 화면에 영영 나오지 않는다. 내용 없는 finalHtml 과 segmentId 없는 구버전 경로에서는
 * 만들지 않는다 — STREAM_END 가 updateLastParagraph(...,null) 로 빈 래퍼를 만들어 도트없음/도트
 * 두 벌이 렌더되던 중복 버블을 막는 조건이다.
 *
 * @param {string} messageId  턴 컨테이너 id (reqId_ai)
 * @param {string|number|null} segmentId  대상 segment. null 이면 버블 직속 블록을 대상으로.
 * @param {string} finalHtml  parseToHtml 로 마감한 segment 전체 꼬리 HTML
 */
function finalizeLastSegment(messageId, segmentId, finalHtml) {
    var container = getTurnContainer(messageId);
    if (!container) return;

    var hasContent = typeof finalHtml === 'string' && finalHtml.trim() !== '';
    var host = container;
    if (segmentId !== undefined && segmentId !== null && segmentId !== '') {
        var nodes = container.querySelectorAll(':scope > .cc-assistant-message[data-seg="' + String(segmentId) + '"]');
        if (nodes.length) {
            host = nodes[nodes.length - 1];
        } else if (hasContent) {
            host = getOrCreateSegmentWrapper(container, segmentId, null);
        } else {
            return;
        }
    }

    // 대상 블록 — 진행 중 incomplete 우선, 없으면 host 의 마지막 text-block.
    var block = host.querySelector('.text-block.incomplete');
    if (!block) {
        var all = host.querySelectorAll('.text-block');
        block = all.length ? all[all.length - 1] : null;
    }
    if (!block) {
        // 래퍼는 있는데 블록이 없다(위에서 새로 만든 래퍼가 보통이다) — 내용이 있으면 블록을 만든다.
        // 구버전 경로(host 가 버블)는 만들지 않는다.
        if (host === container || !hasContent) return;
        block = document.createElement('div');
        block.className = 'text-block incomplete';
        host.appendChild(block);
    }

    // morphdom 으로 in-place 갱신(하이라이트된 코드 보존), 그 뒤 complete 마킹.
    if (typeof morphdom !== 'undefined') {
        var tempDiv = document.createElement('div');
        tempDiv.className = block.className;
        tempDiv.innerHTML = finalHtml;
        morphdom(block, tempDiv, {
            childrenOnly: true,
            onBeforeElUpdated: function(fromEl, toEl) {
                if (fromEl.tagName === 'CODE' &&
                    fromEl.classList.contains('highlighted') &&
                    fromEl.textContent === toEl.textContent) {
                    return false;
                }
                return true;
            }
        });
    } else {
        block.innerHTML = finalHtml;
    }
    block.classList.remove('incomplete');
    block.classList.add('complete');
    renderCodeForElement(block);
    scheduleAssistantRailRefresh(container);
    debouncedScroll();
}

/**
 * Complete current paragraph (Incremental mode)
 * Called when a paragraph boundary is detected (double newline, marker, etc.)
 * Simply marks the current incomplete block as complete.
 * The next updateLastParagraph() will create a new incomplete block automatically.
 */
function completeParagraph(messageId) {
    var messageElement = document.getElementById('message-' + resolveBubbleMessageId(messageId));
    if (!messageElement) return;

    console.debug('🔄 [Incremental] Complete paragraph for message:', messageId);

    // Find current incomplete block
    var incompleteBlock = messageElement.querySelector('.text-block.incomplete');

    if (incompleteBlock) {
        // Mark current block as complete (finalize it)
        incompleteBlock.classList.remove('incomplete');
        incompleteBlock.classList.add('complete');
        console.debug('✅ Paragraph completed, total blocks:', messageElement.querySelectorAll('.text-block').length);

        // Process code blocks in the completed block immediately
        renderCodeForElement(incompleteBlock);
    }

    scheduleAssistantRailRefresh(messageElement);    debouncedScroll();
}



/**
 * Update the last incomplete paragraph (Incremental mode)
 * Called when streaming chunks within the same paragraph
 * Markers (AGENT_TASK, TOOL, CODE_DIFF) are handled separately via append*Incremental functions
 *
 * Uses morphdom for efficient DOM diffing to eliminate flickering
 */
function updateLastParagraph(messageId, paragraphHtml, segmentId, semanticType) {
    var messageElement = document.getElementById('message-' + resolveBubbleMessageId(messageId));
    if (!messageElement) return;

    console.debug('📝 [Incremental] Update last paragraph for message:', messageId);

    // DC-822: segmentId가 있으면 해당 segment 래퍼 안에 단락을 둔다(semanticType 스타일).
    // 없으면(구버전) 기존처럼 버블 직속에 둔다 — 인터리빙은 그대로 유지.
    var host = messageElement;
    if (segmentId !== undefined && segmentId !== null && segmentId !== '') {
        host = getOrCreateSegmentWrapper(messageElement, segmentId, semanticType) || messageElement;
    }

    // Find current incomplete block (host 범위 — 래퍼면 그 안, 아니면 버블 전체)
    var incompleteBlock = host.querySelector('.text-block.incomplete');

    if (incompleteBlock) {
        // Use morphdom to update existing incomplete block
        // This preserves DOM nodes (including highlighted code) and only updates changes
        var tempDiv = document.createElement('div');
        tempDiv.className = 'text-block incomplete';
        tempDiv.innerHTML = paragraphHtml;

        // morphdom with IE11-compatible syntax
        if (typeof morphdom !== 'undefined') {
            morphdom(incompleteBlock, tempDiv, {
                childrenOnly: true,
                onBeforeElUpdated: function(fromEl, toEl) {
                    // Preserve already-highlighted code blocks if content is identical
                    if (fromEl.tagName === 'CODE' &&
                        fromEl.classList.contains('highlighted') &&
                        fromEl.textContent === toEl.textContent) {
                        return false; // Skip update - preserve highlighted element
                    }
                    return true; // Allow update
                }
            });
        } else {
            // Fallback to innerHTML if morphdom not loaded
            incompleteBlock.innerHTML = paragraphHtml;
        }

        // Apply code highlighting only to new/changed elements
        renderCodeForElement(incompleteBlock);
    } else {
        // First paragraph - create new block
        var newBlock = document.createElement('div');
        newBlock.className = 'text-block incomplete';
        newBlock.innerHTML = paragraphHtml;
        if (host !== messageElement) {
            // DC-822: segment 래퍼 안에 단락을 둔다(래퍼 자체가 컨테이너 내 도착 순서 위치).
            host.appendChild(newBlock);
        } else {
            var bottomAnchor = messageElement.querySelector('.taz-thinking') || messageElement.querySelector('.diff-engine-panel');
            if (bottomAnchor) {
                messageElement.insertBefore(newBlock, bottomAnchor);
            } else {
                messageElement.appendChild(newBlock);
            }
        }
        incompleteBlock = newBlock;

        // Immediately apply code highlighting
        renderCodeForElement(incompleteBlock);
    }

    if (paragraphHtml && paragraphHtml.replace(/<[^>]+>/g, '').trim().length > 0) {
        messageElement.classList.remove('ai-message-empty');
    }

    // min-height 래칫 — 스트리밍 대상 세그먼트 래퍼가 작아지지 않게 (마크다운 트리 진동 흡수)
    if (window.__davisStreamActive && host && host !== messageElement) {
        requestAnimationFrame(function() {
            var h = host.scrollHeight;
            var current = parseFloat(host.style.minHeight || '0') || 0;
            if (h > current) host.style.minHeight = h + 'px';
        });
    }

    scheduleAssistantRailRefresh(messageElement);    debouncedScroll();
}

// ============================================================================
// DC-822: 도구(taz) 그룹 렌더링 (chatview.js 에서 분리)
// ----------------------------------------------------------------------------
// 도구 한 줄 라벨/펼침 상세 생성, taz-area(도구 그룹) 생성·배치·접기·카운터,
// 인라인 도구 시작/결과 갱신. 외부 의존(전역): getMessageDomId, scheduleAssistantRailRefresh,
// escapeHtml, getToolStatusLabel, debouncedScroll 등 chatview.js 의 전역 함수.
// ============================================================================

// Runtime 이 보내는 내장 도구 이름 그대로 분류한다(부분일치 금지 — VSCode·IntelliJ·Desktop 과 같은 규칙).
var TOOL_KINDS = {
    read_file: 'read', outline: 'read', read_symbol: 'read', git_diff: 'read',
    edit_file: 'edit', create_file: 'edit', delete_file: 'edit',
    glob_search: 'search', grep_search: 'search',
    run_command: 'run'
};

/**
 * 도구 분류(read/edit/search/run) — 아이콘과 헤더 설명이 함께 쓴다. 분류 밖이면 null(상태 도트).
 * *_search(jira_search·web_search·rag_search)는 검색이다. tool_search(도구를 찾는 메타 도구)와
 * MCP 도구(server__tool)는 일반 표시로 둔다.
 */
function getToolKind(name) {
    var n = (name || '').toLowerCase();
    if (Object.prototype.hasOwnProperty.call(TOOL_KINDS, n)) return TOOL_KINDS[n];
    if (/_search$/.test(n) && n !== 'tool_search' && n.indexOf('__') < 0) return 'search';
    return null;
}

/** MCP 도구(server__tool)는 'server › tool' 로 보여준다. 그 외는 그대로. */
function formatToolName(name) {
    var sep = (name || '').indexOf('__');
    return sep > 0 ? name.substring(0, sep) + ' \u203a ' + name.substring(sep + 2) : (name || '');
}

/**
 * 도구 인자에서 key 필드를 읽는다. 비어 있지 않은 문자열이면 앞뒤 공백을 떼어 돌려주고,
 * 필드 자체가 없으면 null(호출 쪽이 정규식으로 폴백), 필드는 있지만 문자열이 아니거나(JSON
 * null 등) 빈 문자열이면 ''(값 없음이 확정된 상태 — 폴백하지 않는다).
 *
 * Java 는 toolArgs 를 JSON 문자열로 넘기므로 파싱해서 필드를 읽는다. 정규식으로 뽑으면
 * 값 안의 `"`·`,`·`}` 에서 끊긴다 — `python -c "print(1)"` 가 `python -c \`, grep 패턴
 * `a{1,3}` 이 `a{1` 이 된다. null 이면 호출 쪽이 정규식으로 폴백한다.
 * 필드가 JSON null(옵셔널 인자 미지정)이면, 정규식 폴백이 원본 텍스트의 리터럴 `null` 을
 * 그대로 캡처해버린다(경로/패턴/명령이 문자열 "null" 로 표시되는 버그) — 그래서 "없음"과
 * "있지만 문자열 아님"을 구분해 후자는 폴백시키지 않는다.
 * VSCode buildToolDesc.ts extractToolArg 와 같은 이름·같은 동작이다.
 */
function extractToolArg(query, key) {
    var args;
    try {
        args = JSON.parse(query);
    } catch (e) {
        return null; // JSON 아님 — 호출 쪽 폴백
    }
    if (!args || typeof args !== 'object') return null;
    if (!(key in args)) return null;
    var value = args[key];
    return typeof value === 'string' && value.trim() ? value.trim() : '';
}

/**
 * run_command 인자에서 명령을 꺼낸다. 헤더와 IN 블록이 함께 쓴다 — 추출을 두 벌 두면
 * 한쪽만 고쳐져 표시값이 달라진다. 못 찾으면 null.
 */
function extractRunCommand(query) {
    var command = extractToolArg(query, 'command');
    if (command !== null) return command;
    var m = query.match(/command["\s:]*"?([^"}\n]+)/i);
    return m ? m[1].trim() : null;
}

function buildToolDesc(toolName, query, fileNameOnly) {
    if (!query) return '';
    var lower = toolName.toLowerCase();
    var kind = getToolKind(lower);
    if (kind === 'read' || kind === 'edit') {
        var path = extractToolArg(query, 'file_path');
        if (path === null) {
            var fp = query.match(/file_path["\s:]*"?([^"}\n,]+)/i);
            if (!fp) return truncText(query, 80);
            path = fp[1].trim();
        }
        return fileNameOnly && kind === 'read' ? filePathBasename(path) : path;
    } else if (lower === 'glob_search' || lower === 'grep_search') {
        var pattern = extractToolArg(query, 'pattern');
        if (pattern === null) {
            var gp = query.match(/pattern["\s:]*"?([^"}\n,]+)/i);
            if (!gp) return truncText(query, 80);
            pattern = gp[1].trim();
        }
        return 'pattern: "' + pattern + '"';
    } else if (kind === 'run') {
        // 무엇을 실행하는지 헤더에서 바로 보이게 한다 — 도구 이름만 뜨면 펼치기 전엔
        // 알 수 없다. 전체 명령은 IN 블록이 그대로 보여준다 (VSCode 패리티).
        var cmdText = extractRunCommand(query);
        if (!cmdText) return '';
        return '"' + truncText(cmdText, 50) + '"';
    }
    return truncText(query, 80);
}

/**
 * Build IN block content for a tool
 */
function buildToolInBlock(toolName, query) {
    if (!query) return '';

    // For run_command: show command
    if (getToolKind(toolName) === 'run') {
        var cmdText = extractRunCommand(query);
        return cmdText !== null ? cmdText : query.replace(/\n/g, ' ').trim();
    }

    return null; // no IN block for simple tools
}

function isTazAreaForMessage(toolArea, messageElement) {
    if (!toolArea || !toolArea.classList.contains('taz-area')) return false;
    var areaMsgId = toolArea.getAttribute('data-message-id');
    if (!areaMsgId) return toolArea.parentNode === messageElement;
    return areaMsgId === getMessageDomId(messageElement);
}

function findTazAreaForMessage(messageElement) {
    if (!messageElement) return null;

    var domId = getMessageDomId(messageElement);
    var sibling = messageElement.nextElementSibling;
    while (sibling) {
        if (sibling.classList.contains('taz-area') &&
            sibling.getAttribute('data-message-id') === domId) {
            return sibling;
        }
        if (sibling.classList.contains('chat-bubble')) {
            break;
        }
        sibling = sibling.nextElementSibling;
    }

    // DC-822: taz는 이제 컨테이너 안에 인터리빙된다 — 발견해도 밖으로 옮기지 않고 그대로 반환.
    var inBubble = messageElement.querySelector(':scope > .taz-area');
    if (inBubble) {
        return inBubble;
    }
    return null;
}

function placeTazAreaAfterBubble(messageElement, toolArea) {
    if (!messageElement || !toolArea) return toolArea;
    toolArea.setAttribute('data-message-id', getMessageDomId(messageElement));

    var parent = messageElement.parentNode;
    if (!parent) return toolArea;

    if (toolArea.parentNode === messageElement) {
        messageElement.removeChild(toolArea);
    } else if (toolArea.parentNode && toolArea.parentNode !== parent) {
        toolArea.parentNode.removeChild(toolArea);
    }

    var anchor = findTokenUsageForMessage(messageElement) || messageElement;
    var insertBefore = anchor.nextElementSibling;
    while (insertBefore && insertBefore !== toolArea) {
        if (insertBefore.classList.contains('chat-bubble')) {
            break;
        }
        if (insertBefore.classList.contains('taz-area') &&
            isTazAreaForMessage(insertBefore, messageElement)) {
            break;
        }
        insertBefore = insertBefore.nextElementSibling;
    }

    if (toolArea.parentNode !== parent || toolArea.previousElementSibling !== anchor) {
        parent.insertBefore(toolArea, insertBefore);
    }
    messageElement.classList.add('has-taz-area');
    return toolArea;
}

/** DC-822: 빈 taz-area(도구 그룹) element 생성 — counter/expanded/current 골격. */
function createTazAreaElement() {
    var toolArea = document.createElement('div');
    toolArea.className = 'taz-area';
    toolArea.setAttribute('data-start-time', Date.now());
    toolArea.innerHTML = '<div class="taz-counter" style="display:none;" onclick="toggleTazExpand(this)"></div>' +
        '<div class="taz-expanded" style="display:none;"></div>' +
        '<div class="taz-current"></div>';
    return toolArea;
}

/**
 * DC-822: 컨테이너 안에서 "현재 열린" 도구 그룹(taz-area)을 반환하거나 새로 만든다.
 * davising(.taz-thinking) 앞의 마지막 노드가 taz-area면 그 그룹 재사용(연속 도구 = 한 묶음),
 * 아니면(마지막이 텍스트 segment 등) 새 그룹을 도착 순서로 추가한다.
 * 인터리빙은 항상 ON — 텍스트/도구가 도착 순서대로 컨테이너 자식으로 쌓인다.
 */
function getOrCreateTazGroup(container) {
    if (!container) return null;
    var indicator = container.querySelector(':scope > .taz-thinking');
    var last = indicator ? indicator.previousElementSibling : container.lastElementChild;
    if (isTazToolGroup(last)) {
        return last;
    }
    var toolArea = createTazAreaElement();
    appendTurnNode(container, toolArea);
    return toolArea;
}

/**
 * 도구 그룹인가? 추론 블록은 rail 정렬을 위해 taz-area 좌표계를 공유하지만 도구 그룹이 아니다.
 * 이 구분이 없으면 추론 블록이 "열린 그룹"으로 잡혀 뒤따르는 도구가 그 안에 들어간다.
 */
function isTazToolGroup(el) {
    return !!(el && el.classList &&
        el.classList.contains('taz-area') &&
        !el.classList.contains('taz-area--thinking'));
}

/** DC-822: 컨테이너의 "열린"(마지막) 도구 그룹 반환. 없으면 null. (running 도구는 이 그룹에 있다) */
function getOpenTazGroup(container) {
    if (!container) return null;
    var indicator = container.querySelector(':scope > .taz-thinking');
    var last = indicator ? indicator.previousElementSibling : container.lastElementChild;
    return isTazToolGroup(last) ? last : null;
}

/** DC-822: 컨테이너 안 모든 도구 그룹(taz-area) 반환. */
function getAllTazGroups(container) {
    if (!container) return [];
    return Array.prototype.slice.call(
        container.querySelectorAll(':scope > .taz-area:not(.taz-area--thinking)'));
}

function removeTazAreaForMessage(messageElement) {
    var toolArea = findTazAreaForMessage(messageElement);
    if (toolArea) toolArea.remove();
    if (messageElement) messageElement.classList.remove('has-taz-area');
}

// DC-822: 도구 마커 아이콘 (VSCode MessageToolCall.tsx 매핑 그대로 포팅).
// 자주 쓰는 4종(getToolKind: read/edit/search/run)은 도트 대신 도구 아이콘, 그 외는 상태 도트.
// 인라인 SVG path — VSCode 컨벤션(16 viewBox, currentColor, stroke-width 1.5).
var TOOL_ICON_PATHS = {
    read: '<path d="M9 2H4.5A1.5 1.5 0 0 0 3 3.5v9A1.5 1.5 0 0 0 4.5 14h7a1.5 1.5 0 0 0 1.5-1.5V6L9 2z"/><path d="M9 2v4h4"/><path d="M5.5 9h5M5.5 11.5h5"/>',
    edit: '<path d="M11 2.5l2.5 2.5L6 12.5l-3 .5.5-3L11 2.5z"/>',
    search: '<circle cx="7" cy="7" r="4"/><path d="M13.5 13.5L10 10"/>',
    run: '<polyline points="3.5 5 6.5 8 3.5 11"/><line x1="8" y1="11.5" x2="12.5" y2="11.5"/>'
};

/** 도구 마커 HTML — 아이콘 종류 있으면 SVG 아이콘, 없으면 상태 도트. statusKey: running|success|error. */
function buildToolMarker(toolName, statusKey) {
    var kind = getToolKind(toolName);
    if (kind) {
        return '<svg class="taz-tool-icon taz-tool-icon--' + statusKey + '" width="14" height="14" viewBox="0 0 16 16"' +
            ' fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' +
            TOOL_ICON_PATHS[kind] + '</svg>';
    }
    return '<span class="taz-dot taz-dot-' + statusKey + '"></span>';
}

/** 도구 항목의 마커(아이콘 또는 도트) 상태 클래스 교체. SVG는 setAttribute로(className 미지원). */
function setToolMarkerStatus(item, statusKey) {
    if (!item) return;
    var icon = item.querySelector('.taz-tool-icon');
    if (icon) {
        icon.setAttribute('class', 'taz-tool-icon taz-tool-icon--' + statusKey);
        return;
    }
    var dot = item.querySelector('.taz-dot');
    if (dot) dot.className = 'taz-dot taz-dot-' + statusKey;
}

function addInlineToolStart(messageId, toolCallId, toolName, query) {
    var messageElement = document.getElementById('message-' + resolveBubbleMessageId(messageId)) || document.getElementById(messageId);
    if (!messageElement) return;
    messageElement.classList.remove('ai-message-empty');

    _toolRegistry[toolCallId] = { toolName: toolName, query: query, status: 'running', startTime: Date.now() };

    // DC-822: indicator를 제거하지 않는다 — appendTurnNode가 indicator 앞에 삽입하므로
    // indicator는 자연히 맨 끝에 유지된다. remove+re-add 제거로 flickering 방지.

    // DC-822: 인터리빙 — 도구를 버블 밖 sibling이 아니라 컨테이너 안 "현재 열린 그룹"에
    // 도착 순서로 둔다(연속 도구 = 한 묶음). 텍스트/agent/diff와 같은 흐름에 섞인다.
    var toolArea = getOrCreateTazGroup(messageElement);

    var currentDiv = toolArea.querySelector('.taz-current');
    var expandedDiv = toolArea.querySelector('.taz-expanded');

    // Move previous tool to completed list (hidden)
    var prevItem = currentDiv.querySelector('.taz-item');
    if (prevItem) {
        prevItem.classList.remove('taz-running');
        prevItem.classList.add('taz-done');
        setToolMarkerStatus(prevItem, 'success');
        // Collapse details
        var prevDetails = prevItem.querySelector('.taz-details');
        if (prevDetails) prevDetails.style.display = 'none';
        expandedDiv.appendChild(prevItem);
        updateTazCounter(toolArea);
    }

    // Build new current tool
    var item = document.createElement('div');
    item.className = 'taz-item taz-running';
    item.id = 'inline-tool-' + toolCallId;
    item.setAttribute('data-tool-call-id', toolCallId);

    var desc = buildToolDesc(toolName, query);
    var inContent = buildToolInBlock(toolName, query);

    // Header (always visible)
    var html = '<div class="taz-header" title="클릭하여 상세 보기" onclick="toggleTazDetails(\'' + toolCallId + '\')">' +
        buildToolMarker(toolName, 'running') +
        '<span class="taz-tool-name">' + escapeHtml(formatToolName(toolName)) + '</span>';
    if (desc) {
        html += ' <span class="taz-desc">' + escapeHtml(desc) + '</span>';
    }
    html += '</div>';

    // Collapsible details (default: hidden)
    html += '<div class="taz-details" id="taz-details-' + toolCallId + '" style="display:none;">';
    if (inContent) {
        html += '<div class="taz-io-block"><div class="taz-io-row">' +
            '<span class="taz-io-label">IN</span>' +
            '<span class="taz-io-content">' + escapeHtml(inContent) + '</span>' +
            '</div></div>';
    }
    html += '<div class="taz-out-block" id="taz-out-' + toolCallId + '" style="display:none;"></div>';
    html += '</div>';

    item.innerHTML = html;
    currentDiv.innerHTML = '';
    currentDiv.appendChild(item);

    // 새 툴이 실행 시작됐으니 data-end-time 해제 (이미 이전 툴 완료로 고정된 경우)
    updateTazCounter(toolArea);

    // indicator는 appendTurnNode로 이미 맨 끝에 위치 — 재부착 불필요
    scheduleAssistantRailRefresh(messageElement);
    debouncedScroll();
}

function toggleTazDetails(toolCallId) {
    var details = document.getElementById('taz-details-' + toolCallId);
    if (!details) return;
    details.style.display = details.style.display === 'none' ? '' : 'none';
    scheduleAssistantRailRefresh(details.closest('[data-role="assistant"]'));
}

function updateTazCounter(toolArea) {
    var expandedDiv = toolArea.querySelector('.taz-expanded');
    var currentDiv = toolArea.querySelector('.taz-current');
    var counterDiv = toolArea.querySelector('.taz-counter');
    if (!expandedDiv || !counterDiv) return;
    var bubble = toolArea.closest('[data-role="assistant"]');

    // data-end-time 관리: 실행 중 항목 없으면 시각 고정(토글 시 값 고정), 있으면 해제(실시간).
    var hasRunning = toolArea.querySelector('.taz-item.taz-running') !== null;
    if (hasRunning) {
        toolArea.removeAttribute('data-end-time');
    } else if (!toolArea.getAttribute('data-end-time')) {
        toolArea.setAttribute('data-end-time', String(Date.now()));
    }

    // DC-822: 총 도구 수 = 완료 목록 + 현재 실행 슬롯.
    var total = expandedDiv.querySelectorAll('.taz-item').length +
        (currentDiv ? currentDiv.querySelectorAll('.taz-item').length : 0);

    toolArea.classList.remove('taz-area--single');
    toolArea.classList.remove('taz-area--group');
    toolArea.classList.add(total < 2 ? 'taz-area--single' : 'taz-area--group');

    // 펼침/접힘·도구 추가/완료로 taz 높이가 바뀌면 bg rail 높이를 다시 계산(끊김 방지).
    scheduleAssistantRailRefresh(bubble);
    updateTurnHeaderMeta(bubble);

    if (total < 2) {
        // 단일 도구: 카운터 숨김, 목록은 보이게(그 도구만 그대로 표시).
        counterDiv.style.display = 'none';
        expandedDiv.style.display = '';        return;
    }

    // 다중 도구: 접힘/펼침은 .taz-collapsed 클래스 + CSS max-height 트랜지션이 담당(부드럽게).
    // 예전 display:none 토글은 트랜지션이 불가능해 "확 접힘"의 원인이었음 → 항상 표시로 두고 높이로 접는다.
    var collapsed = toolArea.classList.contains('taz-collapsed');
    expandedDiv.style.display = '';

    var elapsed = '';
    var startTime = toolArea.getAttribute('data-start-time');
    if (startTime) {
        var endTimeAttr = toolArea.getAttribute('data-end-time');
        var endTime = endTimeAttr ? parseInt(endTimeAttr) : Date.now();
        var secs = Math.round((endTime - parseInt(startTime)) / 1000);
        if (secs < 60) {
            elapsed = secs + 's';
        } else {
            elapsed = Math.floor(secs / 60) + 'm ' + (secs % 60) + 's';
        }
    }
    var label = hasRunning ? (total + '개 작업 진행 중…') : (total + '개 작업 완료');
    counterDiv.innerHTML = '<span class="taz-counter-icon">' + (collapsed ? '▶' : '▼') + '</span> ' +
        label + (elapsed ? ' <span class="taz-counter-time">' + elapsed + '</span>' : '');
    counterDiv.style.display = '';
    updateTurnHeaderMeta(bubble);
}

function toggleTazExpand(counterEl) {
    var toolArea = counterEl.closest('.taz-area');
    if (!toolArea) return;
    toolArea.classList.toggle('taz-collapsed');
    updateTazCounter(toolArea);
    refreshAssistantRailAfterTransition(
        toolArea.querySelector('.taz-expanded'),
        toolArea.closest('[data-role="assistant"]')
    );
}


function updateInlineToolResult(messageId, toolCallId, result, success) {
    if (_toolRegistry[toolCallId]) {
        _toolRegistry[toolCallId].status = success ? 'success' : 'error';
        _toolRegistry[toolCallId].result = result;
    }

    var item = document.getElementById('inline-tool-' + toolCallId);
    if (!item) return;

    // Update dot color
    item.classList.remove('taz-running');
    item.classList.add(success ? 'taz-done' : 'taz-error');
    setToolMarkerStatus(item, success ? 'success' : 'error');

    // Show elapsed time
    var reg = _toolRegistry[toolCallId];
    if (reg && reg.startTime) {
        var elapsed = ((Date.now() - reg.startTime) / 1000);
        var timeText = elapsed < 1 ? '<1s' : Math.round(elapsed) + 's';
        var header = item.querySelector('.taz-header');
        if (header && !header.querySelector('.taz-time')) {
            var timeSpan = document.createElement('span');
            timeSpan.className = 'taz-time';
            timeSpan.textContent = timeText;
            header.appendChild(timeSpan);
        }
    }

    // Store OUT result in details (hidden by default)
    var outBlock = document.getElementById('taz-out-' + toolCallId);
    if (outBlock && result) {
        var resultText = result.length > 500 ? truncateUtf16Safe(result, 497) + '...' : result;
        outBlock.innerHTML = '<div class="taz-io-row">' +
            '<span class="taz-io-label">' + (success ? 'OUT' : 'ERR') + '</span>' +
            '<span class="taz-io-content' + (success ? '' : ' taz-io-error') + '">' +
            escapeHtml(resultText) + '</span></div>';
        outBlock.style.display = '';
    }

    var messageElement = document.getElementById('message-' + resolveBubbleMessageId(messageId)) || document.getElementById(messageId);
    if (messageElement) {
        moveCurrentToolToExpanded(messageElement);
        if (!window.__davisStreamActive) {
            // 스트림이 이미 끝난 뒤 도착한 tool_result — indicator 제거
            removeDavisingIndicator(messageElement);
        } else {
            // 스트림 진행 중 — indicator 그대로 유지(flickering 방지), 모드만 갱신
            if (typeof window.davisSetMode === 'function') {
                window.davisSetMode('responding');
            }
            if (typeof window.davisSetHint === 'function') {
                window.davisSetHint(null);
            }
            scheduleAssistantRailRefresh(messageElement);
        }
    }

    debouncedScroll();
}

/** DC-822: 주어진 도구 그룹의 현재 실행 슬롯 항목을 완료 목록으로 합친다(완료 상태로). */
function moveCurrentItemToExpanded(toolArea) {
    if (!toolArea) return;
    var currentDiv = toolArea.querySelector('.taz-current');
    var expandedDiv = toolArea.querySelector('.taz-expanded');
    var currentItem = currentDiv ? currentDiv.querySelector('.taz-item') : null;
    if (currentItem && expandedDiv) {
        currentItem.classList.remove('taz-running');
        if (!currentItem.classList.contains('taz-done') && !currentItem.classList.contains('taz-error')) {
            currentItem.classList.add('taz-done');
        }
        // 마커가 아직 running이면 success로(완료). error면 유지.
        var marker = currentItem.querySelector('.taz-tool-icon, .taz-dot');
        if (marker && /(taz-tool-icon--running|taz-dot-running)/.test(marker.getAttribute('class') || '')) {
            setToolMarkerStatus(currentItem, 'success');
        }
        var details = currentItem.querySelector('.taz-details');
        if (details) details.style.display = 'none';
        expandedDiv.appendChild(currentItem);
    }
    if (currentDiv) currentDiv.innerHTML = '';
    updateTazCounter(toolArea);
}

function moveCurrentToolToExpanded(messageElement) {
    if (!messageElement) return;
    // running 도구는 컨테이너의 "열린" 그룹에 있다.
    moveCurrentItemToExpanded(getOpenTazGroup(messageElement));
}

/**
 * DC-822: 도구 그룹을 닫는다(그룹 다음에 non-tool 노드가 오거나 턴 종료 시).
 * 현재 실행 슬롯 항목을 목록으로 합치고, 도구가 2개 이상이면 접는다(카운터만 남김).
 * 단일 도구면 접지 않고 그대로 표시.
 */
function collapseTazGroup(toolArea) {
    if (!toolArea) return;
    moveCurrentItemToExpanded(toolArea);
    var expandedDiv = toolArea.querySelector('.taz-expanded');
    var total = expandedDiv ? expandedDiv.querySelectorAll('.taz-item').length : 0;
    if (total >= 2) {
        toolArea.classList.add('taz-collapsed');
    }
    updateTazCounter(toolArea);
}

/** DC-822: 컨테이너 안 아직 안 닫힌 도구 그룹들을 모두 닫는다(새 노드가 붙기 직전 호출). */
function collapseOpenTazGroups(container) {
    getAllTazGroups(container).forEach(function (g) {
        if (!g.classList.contains('taz-collapsed')) {
            collapseTazGroup(g);
        }
    });
}

// ============================================================================
// 추론(reasoning) 블록 — 최종 답변과 분리해 접이식으로 표시한다.
//
// 좌표계는 단일 도구 그룹(taz-area--single)을 그대로 쓴다: 마커는 rail 축 위,
// 라벨은 도구 이름과 같은 열, 펼침 내용은 taz-io-block 박스. 전용 좌표계를 만들면
// rail 정렬이 어긋나므로 여기서는 추론 전용 차등(옅은 마커·프로즈 서체)만 덧씌운다.
// 도구 그룹으로 오인되지 않도록 .taz-area--thinking 을 함께 붙인다(isTazToolGroup 참조).
//
// lifecycle 은 전용 start/end 프레임 없이 성립한다 — 확정 프로토콜에 그런 프레임이 없다.
//   첫 델타      → 블록 생성(.is-thinking, 라벨 'Thinking… 0s' + 한 줄 미리보기)
//   다음 턴 노드 → appendTurnNode 가 닫는다(라벨 'Thought · 12s', 미리보기 제거)
//   턴 확정      → finalizeTurn 이 닫는다(답변 없이 추론만 오고 끝난 턴 대비)
//
// 시간은 첫·마지막 추론 델타의 도착 시각으로 잰다(런타임은 시간을 주지 않는다). Java 가 100ms
// 단위로 모아 보내므로 배치마다 마지막 델타의 도착 시각(arrivedAt)을 함께 넘긴다.
//
// 기본은 접힘 — 추론은 답변보다 훨씬 길어 펼친 채로 두면 답변이 화면 밖으로 밀린다.
// ============================================================================

var THINKING_LABEL = 'Thinking…';
var THINKING_DONE_LABEL = 'Thought';
var THINKING_PREVIEW_INTERVAL_MS = 250;   // 미리보기 갱신 상한 초당 4회
var THINKING_TICK_MS = 1000;              // 진행 중 경과 초 갱신

/** 경과 시간 표기 — 60초 미만 '12s', 이상 '1m 12s'. */
function formatThinkingDuration(ms) {
    var sec = Math.max(0, Math.floor((Number(ms) || 0) / 1000));
    if (sec < 60) return sec + 's';
    return Math.floor(sec / 60) + 'm ' + (sec % 60) + 's';
}

/**
 * 미리보기 한 줄 — 추론 본문의 마지막 완성 문장(종결 부호 뒤에 공백·줄끝), 없으면 마지막 줄.
 * 아직 쓰는 중인 문장은 고르지 않아 글자 단위로 깜빡이지 않는다.
 */
function thinkingPreviewLine(text) {
    var body = String(text || '');
    var re = /[.!?。！？]+(?=\s|$)/g, m, ends = [];
    while ((m = re.exec(body)) !== null) ends.push(m.index + m[0].length);
    for (var i = ends.length - 1; i >= 0; i--) {
        var from = Math.max(i > 0 ? ends[i - 1] : 0, body.lastIndexOf('\n', ends[i] - 1) + 1);
        var sentence = body.slice(from, ends[i]).replace(/\s+/g, ' ').trim();
        if (/[^.!?。！？\s]/.test(sentence)) return sentence;
    }
    var lines = body.split('\n');
    for (var j = lines.length - 1; j >= 0; j--) {
        var line = lines[j].replace(/\s+/g, ' ').trim();
        if (line) return line;
    }
    return '';
}

/** 라벨 갱신 — 진행 중 'Thinking… Ns'(지금까지), 완료 'Thought · Ns'(첫~마지막 델타). */
function renderThinkingLabel(block, nowMs) {
    var label = block.querySelector('.thinking-label');
    if (!label) return;
    var start = Number(block.getAttribute('data-thinking-start')) || 0;
    if (block.classList.contains('is-thinking')) {
        label.textContent = THINKING_LABEL + ' ' + formatThinkingDuration(nowMs - start);
        return;
    }
    var spent = (Number(block.getAttribute('data-thinking-last')) || start) - start;
    // 1초 미만(히스토리 재생처럼 한꺼번에 도착한 경우 포함)은 시간을 붙이지 않는다.
    label.textContent = spent >= 1000
        ? THINKING_DONE_LABEL + ' · ' + formatThinkingDuration(spent)
        : THINKING_DONE_LABEL;
}

function renderThinkingPreview(block) {
    block.__previewTimer = null;
    var preview = block.querySelector('.thinking-preview');
    var content = block.querySelector('.thinking-content');
    if (!preview || !content) return;
    var line = thinkingPreviewLine(content.textContent);
    if (preview.textContent !== line) preview.textContent = line;
}

/** 아직 닫히지 않은 추론 블록. 없으면 null. */
function getOpenThinkingBlock(container) {
    if (!container) return null;
    return container.querySelector(':scope > .taz-area--thinking.is-thinking');
}

/** 열린 추론 블록을 닫는다 — 진행 표시·미리보기를 떼고 라벨을 확정. 접힘 상태는 건드리지 않는다. */
function closeOpenThinkingBlock(container) {
    var block = getOpenThinkingBlock(container);
    if (!block) return;
    block.classList.remove('is-thinking');
    clearInterval(block.__tick);
    clearTimeout(block.__previewTimer);
    var progress = block.querySelector('.thinking-progress');
    if (progress) progress.remove();
    var preview = block.querySelector('.thinking-preview');
    if (preview) preview.remove();
    renderThinkingLabel(block, Date.now());
}

function createThinkingBlock(container, startedAt) {
    var block = document.createElement('div');
    // thinking-block 은 "내용 있는 노드" 판정 셀렉터(removeEmptyAssistantMessage)와의 호환용.
    block.className = 'taz-area taz-area--single taz-area--thinking is-thinking thinking-block';
    block.setAttribute('data-thinking-start', String(startedAt));
    block.innerHTML =
        '<div class="taz-current">' +
            '<div class="taz-item">' +
                '<div class="taz-header" onclick="toggleThinkingBlock(this)" role="button" aria-expanded="false">' +
                    '<span class="taz-dot thinking-dot"></span>' +
                    '<span class="taz-tool-name thinking-label"></span>' +
                    '<span class="thinking-progress" aria-hidden="true"></span>' +
                '</div>' +
                '<div class="thinking-preview"></div>' +
                '<div class="taz-io-block thinking-content" style="display:none;"></div>' +
            '</div>' +
        '</div>';
    renderThinkingLabel(block, Date.now());
    block.__tick = setInterval(function() {
        if (!block.isConnected || !block.classList.contains('is-thinking')) {
            clearInterval(block.__tick);
            return;
        }
        renderThinkingLabel(block, Date.now());
    }, THINKING_TICK_MS);
    container.classList.remove('ai-message-empty');
    appendTurnNode(container, block);
    return block;
}

/**
 * 추론 델타를 누적한다. Java 가 100ms 단위로 모아 보내므로 여기 오는 chunk 는 배치다.
 * 열린 블록이 없으면(= 추론 구간의 첫 배치) 새로 만든다.
 * @param {number} [arrivedAt] 배치의 마지막 델타가 Java 에 도착한 시각(epoch ms). 없으면 지금.
 */
function appendThinkingChunk(messageId, chunk, arrivedAt) {
    if (!chunk) return;
    var container = getTurnContainer(messageId);
    if (!container) return;

    var at = Number(arrivedAt) || Date.now();
    var block = getOpenThinkingBlock(container) || createThinkingBlock(container, at);
    var content = block.querySelector('.thinking-content');
    if (!content) return;

    block.setAttribute('data-thinking-last', String(at));
    content.textContent += chunk;
    if (!block.__previewTimer) {
        block.__previewTimer = setTimeout(function() { renderThinkingPreview(block); },
            THINKING_PREVIEW_INTERVAL_MS);
    }
    scheduleAssistantRailRefresh(container);
    debouncedScroll();
}

function toggleThinkingBlock(headerEl) {
    if (!headerEl || !headerEl.parentElement) return;
    var content = headerEl.parentElement.querySelector('.thinking-content');
    if (!content) return;
    var expand = content.style.display === 'none';
    content.style.display = expand ? '' : 'none';
    headerEl.setAttribute('aria-expanded', expand ? 'true' : 'false');
    refreshAssistantRailAfterTransition(
        content,
        content.closest('[data-role="assistant"]')
    );
}

// ============================================================================
// DC-836: 서브 에이전트 인라인 타임라인 (chatview.js 에서 분리)
// 에이전트 태스크 = 메인 AI가 서브 에이전트에 위임한 작업을 턴 안에 인라인 렌더.
// 외부 의존(전역): escapeHtml, scheduleAssistantRailRefresh, debouncedScroll 등.
// ============================================================================

function resolveMessageElement(messageId) {
    return document.getElementById(messageId) || document.getElementById('message-' + resolveBubbleMessageId(messageId));
}

function getStreamInsertAnchor(messageElement) {
    return messageElement.querySelector('.diff-engine-panel')
        || messageElement.querySelector('.taz-thinking');
}

function insertStreamOrderedElement(messageElement, el) {
    var anchor = getStreamInsertAnchor(messageElement);
    if (anchor) {
        messageElement.insertBefore(el, anchor);
    } else {
        messageElement.appendChild(el);
    }
}

function finalizeAgentTaskTextStream(timeline) {
    if (!timeline) return;
    var streaming = timeline.querySelector('.timeline-entry.timeline-text.is-streaming');
    if (streaming) {
        streaming.classList.remove('is-streaming');
        renderCodeForElement(streaming);
    }
}

/** 서브 타임라인 스크롤 영역 — 스트리밍 중 마지막 줄이 보이도록 */
function scrollAgentTaskContentToBottom(container) {
    if (!isAgentTaskInProgress(container)) {
        return;
    }
    var taskContent = container.querySelector('.agent-task-content');
    if (!taskContent || taskContent.classList.contains('collapsed')) {
        return;
    }
    var scrollToBottom = function() {
        taskContent.scrollTop = taskContent.scrollHeight;
    };
    scrollToBottom();
    requestAnimationFrame(function() {
        scrollToBottom();
        requestAnimationFrame(scrollToBottom);
    });
}

function getAgentTaskTimeline(container) {
    var content = container.querySelector('.agent-task-content');
    if (!content) return null;
    var timeline = content.querySelector('.agent-task-timeline');
    if (!timeline) {
        timeline = document.createElement('div');
        timeline.className = 'agent-task-timeline';
        var footer = content.querySelector('.task-result-footer');
        if (footer) {
            content.insertBefore(timeline, footer);
        } else {
            content.appendChild(timeline);
        }
    }
    return timeline;
}

function buildAgentTaskHeaderTitle(agentName, message, taskDescription) {
    if (agentName && agentName.trim() !== '') {
        return agentName.trim();
    }
    if (message && message.trim() !== '') {
        return message.trim();
    }
    return 'Sub-agent';
}

function ensureAgentTaskDescriptionEntry(timeline, taskDescription) {
    if (!timeline || !taskDescription || !taskDescription.trim()) {
        return;
    }
    if (timeline.querySelector('.timeline-entry.timeline-task-desc')) {
        return;
    }
    var entry = document.createElement('div');
    entry.className = 'timeline-entry timeline-thought timeline-task-desc';
    entry.innerHTML =
        '<span class="timeline-dot"></span>' +
        '<div class="timeline-body"><div class="timeline-task-description">' +
        escapeHtml(taskDescription.trim()) + '</div></div>';
    // task description은 타임라인 맨 앞
    timeline.insertBefore(entry, timeline.firstChild);
}

/**
 * Ensure sub-agent container exists (START 이전 chunk 도 수용).
 */
function ensureAgentTaskContainer(messageId, taskId, agentName, message, taskDescription) {
    var existing = document.getElementById('inline-agent-task-' + taskId);
    if (existing) {
        return existing;
    }

    var messageElement = resolveMessageElement(messageId);
    if (!messageElement) {
        console.warn('⚠️ Message element not found for agent task:', messageId);
        return null;
    }

    messageElement.classList.remove('ai-message-empty');

    var title = buildAgentTaskHeaderTitle(agentName, message, taskDescription);
    var container = document.createElement('div');
    container.className = 'agent-task-container agent-task-running';
    container.id = 'inline-agent-task-' + taskId;
    container.setAttribute('data-task-id', taskId);

    var safeTaskId = String(taskId).replace(/\\/g, '\\\\').replace(/'/g, "\\'");
    container.innerHTML =
        '<div class="agent-task-header" onclick="toggleAgentTask(\'' + safeTaskId + '\')">' +
            '<div class="agent-task-header-main">' +
                '<span class="task-message-start">' + escapeHtml(title) + '</span>' +
                '<span class="task-accordion-icon" id="task-icon-' + taskId + '">&gt;</span>' +
            '</div>' +
            '<div class="agent-task-header-actions">' +
                '<span class="task-status running">진행 중</span>' +
            '</div>' +
        '</div>' +
        '<div class="agent-task-content collapsed" id="task-content-' + taskId + '">' +
            '<div class="agent-task-timeline"></div>' +
            '<div class="task-result-footer"></div>' +
        '</div>';

    insertStreamOrderedElement(messageElement, container);
    renderLoopPanel();
    return container;
}

/**
 * Add inline agent task (agent_task_start) — 본문 스트림 순서, Copilot식 타임라인.
 */
function addInlineAgentTask(messageId, taskId, agentName, message, taskDescription, taskParamsJson) {
    console.debug('🤖 [DC-836] Adding inline agent task:', { messageId: messageId, taskId: taskId });

    var container = ensureAgentTaskContainer(messageId, taskId, agentName, message, taskDescription);
    if (!container) return;

    var title = buildAgentTaskHeaderTitle(agentName, message, taskDescription);
    var titleEl = container.querySelector('.task-message-start');
    if (titleEl) {
        titleEl.textContent = title;
    }

    var timeline = getAgentTaskTimeline(container);
    // agent_task_start 의 taskParams({}) — 타임라인에 표시하지 않음
    if (timeline) {
        ensureAgentTaskDescriptionEntry(timeline, taskDescription);
    }

    setAgentTaskExpanded(container, shouldAgentTaskAutoExpand(container));
    debouncedScroll();
}

/**
 * Update inline agent task (agent_task_end).
 */
function updateInlineAgentTask(messageId, taskId, agentName, message, resultJson, success, error, duration) {
    console.debug('🔄 [DC-836] Updating inline agent task:', taskId);

    var container = document.getElementById('inline-agent-task-' + taskId);
    if (!container) {
        console.warn('⚠️ Agent task element not found for update:', taskId);
        return;
    }

    container.classList.remove('agent-task-running');
    container.classList.add(success ? 'agent-task-done' : 'agent-task-error');

    var timeline = getAgentTaskTimeline(container);
    finalizeAgentTaskTextStream(timeline);

    var titleEl = container.querySelector('.task-message-start');
    if (titleEl) {
        titleEl.classList.add('task-message-end');
    }

    var statusEl = container.querySelector('.task-status');
    if (statusEl) {
        statusEl.className = 'task-status ' + (success ? 'success' : 'error');
        statusEl.textContent = success ? '완료' : '실패';
    }

    if (duration !== null && duration !== 'null' && titleEl) {
        var durationStr = Number(duration) < 1 ? '<1s' : Math.round(Number(duration)) + 's';
        if (!container.querySelector('.task-duration-badge')) {
            var dur = document.createElement('span');
            dur.className = 'task-duration-badge';
            dur.textContent = durationStr;
            var actions = container.querySelector('.agent-task-header-actions');
            if (actions) actions.appendChild(dur);
        }
    }

    // agent_task_end 의 result({}) — 타임라인 하단 footer에 표시하지 않음 (헤더 상태/소요시간만)
    var footer = container.querySelector('.task-result-footer');
    if (footer) {
        footer.innerHTML = '';
        footer.classList.remove('has-content');
    }

    setAgentTaskExpanded(container, false);
    renderLoopPanel();

    debouncedScroll();
    refreshAssistantRailForAgentTask(taskId);
}

/**
 * DC-836: 서브 TEXT chunk → 타임라인 text 엔트리.
 */
function appendAgentTaskTextChunk(messageId, taskId, htmlChunk) {
    if (!htmlChunk) return;

    var container = ensureAgentTaskContainer(messageId, taskId, 'Agent', '', '');
    if (!container) return;

    var timeline = getAgentTaskTimeline(container);
    if (!timeline) return;

    var wrappedHtml = '<div class="timeline-markdown">' + htmlChunk + '</div>';
    var lastText = timeline.querySelector('.timeline-entry.timeline-text.is-streaming');
    if (lastText) {
        var body = lastText.querySelector('.timeline-body');
        if (body) {
            body.innerHTML = wrappedHtml;
        }
    } else {
        var entry = document.createElement('div');
        entry.className = 'timeline-entry timeline-text is-streaming';
        entry.innerHTML =
            '<span class="timeline-dot"></span>' +
            '<div class="timeline-body">' + wrappedHtml + '</div>';
        timeline.appendChild(entry);
        renderCodeForElement(entry);
    }

    if (!isAgentTaskInProgress(container)) {
        setAgentTaskExpanded(container, false);
    } else if (shouldAgentTaskAutoExpand(container)) {
        setAgentTaskExpanded(container, true);
    }
    scrollAgentTaskContentToBottom(container);
    debouncedScroll();
    refreshAssistantRailForAgentTask(taskId);
}

function escapeJsAttrString(value) {
    return String(value).replace(/\\/g, '\\\\').replace(/'/g, "\\'");
}

/**
 * 서브 타임라인 도구 IN/OUT 접이식 (기본 접힘).
 */
function toggleSubAgentToolDetails(taskId, toolCallId) {
    var detailsId = 'sub-tool-details-' + taskId + '-' + toolCallId;
    var details = document.getElementById(detailsId);
    var entry = document.getElementById('sub-tool-' + taskId + '-' + toolCallId);
    if (!details || !entry) return;

    var chevron = entry.querySelector('.timeline-tool-header .task-accordion-icon');
    var isCollapsed = details.classList.contains('collapsed');
    if (isCollapsed) {
        details.classList.remove('collapsed');
        if (chevron) chevron.classList.add('is-expanded');
    } else {
        details.classList.add('collapsed');
        if (chevron) chevron.classList.remove('is-expanded');
    }
    refreshAssistantRailAfterTransition(
        details,
        entry.closest('[data-role="assistant"]')
    );
}

/**
 * DC-836: 서브 TOOL start → 타임라인 tool 엔트리.
 */
function appendAgentTaskToolStart(messageId, taskId, toolCallId, toolName, query) {
    var container = ensureAgentTaskContainer(messageId, taskId, 'Agent', '', '');
    if (!container) return;

    var timeline = getAgentTaskTimeline(container);
    if (!timeline) return;

    finalizeAgentTaskTextStream(timeline);

    var entryId = 'sub-tool-' + taskId + '-' + toolCallId;
    if (document.getElementById(entryId)) return;

    var desc = buildToolDesc(toolName, query, true);
    var inContent = buildToolInBlock(toolName, query);
    var safeTaskId = escapeJsAttrString(taskId);
    var safeToolCallId = escapeJsAttrString(toolCallId);
    var detailsId = 'sub-tool-details-' + taskId + '-' + toolCallId;

    var entry = document.createElement('div');
    entry.className = 'timeline-entry timeline-tool is-running';
    entry.id = entryId;
    entry.setAttribute('data-tool-call-id', toolCallId);

    var detailsHtml = '';
    if (inContent) {
        detailsHtml += '<div class="timeline-tool-in has-content"><span class="timeline-io-label">IN</span>' +
            '<span class="timeline-io-content">' + escapeHtml(inContent) + '</span></div>';
    }
    detailsHtml += '<div class="timeline-tool-out"></div>';

    var hasDetails = detailsHtml.length > 0;
    var headerHtml =
        '<div class="timeline-tool-header' + (hasDetails ? ' is-clickable' : '') + '"' +
            (hasDetails
                ? ' onclick="toggleSubAgentToolDetails(\'' + safeTaskId + '\', \'' + safeToolCallId + '\')"'
                : '') +
            '>' +
            '<span class="timeline-tool-name">' + escapeHtml(formatToolName(toolName)) + '</span>';
    if (desc) {
        headerHtml += '<span class="timeline-tool-desc">' + escapeHtml(desc) + '</span>';
    }
    if (hasDetails) {
        headerHtml += '<span class="task-accordion-icon">&gt;</span>';
    }
    headerHtml += '</div>';

    var bodyHtml = headerHtml;
    if (hasDetails) {
        bodyHtml += '<div class="timeline-tool-details collapsed" id="' + detailsId + '">' + detailsHtml + '</div>';
    }

    entry.innerHTML =
        '<span class="timeline-dot"></span>' +
        '<div class="timeline-body">' + bodyHtml + '</div>';

    timeline.appendChild(entry);
    scrollAgentTaskContentToBottom(container);
    debouncedScroll();
    refreshAssistantRailForAgentTask(taskId);
}

/**
 * DC-836: 서브 TOOL end → 타임라인 tool 엔트리 갱신.
 */
function updateAgentTaskToolResult(messageId, taskId, toolCallId, result, success) {
    var entry = document.getElementById('sub-tool-' + taskId + '-' + toolCallId);
    if (!entry) {
        appendAgentTaskToolStart(messageId, taskId, toolCallId, 'tool', '');
        entry = document.getElementById('sub-tool-' + taskId + '-' + toolCallId);
    }
    if (!entry) return;

    entry.classList.remove('is-running');
    entry.classList.add(success ? 'is-done' : 'is-error');

    var dot = entry.querySelector('.timeline-dot');
    if (dot) {
        dot.className = 'timeline-dot';
    }

    var toolNameEl = entry.querySelector('.timeline-tool-name');
    var existingFailMark = entry.querySelector('.timeline-tool-fail-mark');
    if (!success && toolNameEl && !existingFailMark) {
        var failMark = document.createElement('span');
        failMark.className = 'timeline-tool-fail-mark';
        failMark.setAttribute('aria-hidden', 'true');
        failMark.textContent = '\u00d7';
        toolNameEl.parentNode.insertBefore(failMark, toolNameEl);
    }
    if (success && existingFailMark) {
        existingFailMark.parentNode.removeChild(existingFailMark);
    }

    var details = entry.querySelector('.timeline-tool-details');
    var outBlock = entry.querySelector('.timeline-tool-out');
    if (outBlock && result) {
        var truncated = result.length > 800 ? truncateUtf16Safe(result, 797) + '...' : result;
        outBlock.innerHTML = '<span class="timeline-io-label">OUT</span>' +
            '<span class="timeline-io-content">' + escapeHtml(truncated) + '</span>';
        outBlock.classList.add('has-content');
    }

    if (result && !details) {
        var safeTaskId = escapeJsAttrString(taskId);
        var safeToolCallId = escapeJsAttrString(toolCallId);
        var detailsId = 'sub-tool-details-' + taskId + '-' + toolCallId;
        var detailsEl = document.createElement('div');
        detailsEl.className = 'timeline-tool-details collapsed';
        detailsEl.id = detailsId;
        if (outBlock) {
            detailsEl.appendChild(outBlock);
        }
        var body = entry.querySelector('.timeline-body');
        if (body) {
            body.appendChild(detailsEl);
        }
        var header = entry.querySelector('.timeline-tool-header');
        if (header && !header.querySelector('.task-accordion-icon')) {
            var chevron = document.createElement('span');
            chevron.className = 'task-accordion-icon';
            chevron.textContent = '>';
            header.appendChild(chevron);
            header.setAttribute(
                'onclick',
                "toggleSubAgentToolDetails('" + safeTaskId + "', '" + safeToolCallId + "')"
            );
            header.classList.add('is-clickable');
        }
    }

    if (details) {
        details.classList.add('collapsed');
        var chevronEl = entry.querySelector('.timeline-tool-header .task-accordion-icon');
        if (chevronEl) chevronEl.classList.remove('is-expanded');
    }

    var container = document.getElementById('inline-agent-task-' + taskId);
    scrollAgentTaskContentToBottom(container);
    debouncedScroll();
    refreshAssistantRailForAgentTask(taskId);
}

/**
 * Toggle sub-agent accordion (header click).
 */
/* DC-XXX: 폐기된 JS rail 잔재 — no-op (chatview.js scheduleAssistantRailRefresh 주석 참조). */
function refreshAssistantRailForAgentTask(taskId) {}

function toggleAgentTask(taskId) {
    var taskContent = document.getElementById('task-content-' + taskId);
    var accordionIcon = document.getElementById('task-icon-' + taskId);
    if (!taskContent) return;

    var isCollapsed = taskContent.classList.contains('collapsed');
    if (isCollapsed) {
        taskContent.classList.remove('collapsed');
        if (accordionIcon) accordionIcon.classList.add('is-expanded');
    } else {
        taskContent.classList.add('collapsed');
        if (accordionIcon) accordionIcon.classList.remove('is-expanded');
    }
    refreshAssistantRailAfterTransition(
        taskContent,
        taskContent.closest('[data-role="assistant"]')
    );
}


/**
 * Replace agent task markers with saved agent task containers
 * @param {Element} messageElement - Message element
 * @param {Object} agentTaskMap - Map of taskId to agent task container elements
 */
function replaceAgentTaskMarkers(messageElement, agentTaskMap) {
    var markersToReplace = [];
    var walker = document.createTreeWalker(
        messageElement,
        NodeFilter.SHOW_COMMENT,
        null,
        false
    );

    var node;
    while (node = walker.nextNode()) {
        if (node.nodeValue.indexOf('AGENT_TASK:') === 0) {
            var taskId = node.nodeValue.substring('AGENT_TASK:'.length);
            markersToReplace.push({ node: node, taskId: taskId });
        }
    }

    // Replace markers with saved containers
    Array.prototype.forEach.call(markersToReplace, function(item) {
        var container = agentTaskMap[item.taskId];
        if (container) {
            item.node.parentNode.replaceChild(container, item.node);
        }
    });

	debouncedScroll();
}

// ============================================================================
// DC-823: Turn 컨테이너 (헤더 + fold/unfold + reply 분리 + 경과시간) & 인터럽트
// ----------------------------------------------------------------------------
// 어시스턴트 버블(message-{reqId}_ai)을 "턴 컨테이너"로 승격한다. 런타임 turn 경계
// (turn_start/turn_end)에서 받은 메타(turnId/startedAt/durationMs/terminal)를 버블의
// data-attribute 로 저장하고, 그 값으로 헤더(에이전트명·N step·경과시간·토글)와
// 접힘/펼침, reply 분리를 구동한다.
//
// ★ 설계: "DOM 이동 금지, 클래스 기반 접기". step 노드를 wrapper 로 옮기지 않고
//   .cc-turn-step-node 클래스만 부여하고, 버블 .cc-turn-collapsed 일 때 CSS 로 숨긴다.
//   (per-node rail(::before/::after)·하이라이트·스크롤이 버블 직속 children 구조에
//    의존하므로 노드 이동은 이들을 깨뜨린다 — 이동하지 않는다.) reply 는 정상 턴에서 이미 맨 아래라
//   이동 불필요. 헤더는 firstChild 로 삽입(기존 ::before 'AXGentic Code' 라벨은 CSS 로 숨김).
// ============================================================================

var TURN_AGENT_NAME = 'AXGentic Code';

/** §6-1 경과시간 포맷: Ns / NmSs. ms 가 없으면 빈 문자열. */
function formatTurnDuration(ms) {
    if (ms === null || ms === undefined || isNaN(ms) || ms < 0) return '';
    var secs = Math.max(1, Math.floor(ms / 1000));
    if (secs < 60) return secs + 's';
    return Math.floor(secs / 60) + 'm' + (secs % 60) + 's';
}

/**
 * §6-2 헤더에 표시할 경과시간(ms) 결정.
 *   durationMs(고정값) 있으면 → 그대로
 *   없고 스트리밍 중(미종료·미인터럽트·비히스토리)이면 → now - startedAt (실시간)
 *   그 외(끝났는데 값 없음) → null (미표시) — ★B8 거대값 방지
 */
function turnDisplayDurationMs(bubble) {
    if (!bubble) return null;
    var durAttr = bubble.getAttribute('data-turn-duration-ms');
    if (durAttr && durAttr !== 'null') {
        var d = parseInt(durAttr, 10);
        if (!isNaN(d) && d >= 0) return d;
    }
    var terminal = bubble.getAttribute('data-turn-terminal') === 'true';
    var interrupted = bubble.hasAttribute('data-turn-interrupted');
    var streaming = !terminal && !interrupted;
    if (streaming && !window.__davisHistoryLoading) {
        var s = parseInt(bubble.getAttribute('data-turn-started-at'), 10);
        if (!isNaN(s)) return Math.max(0, Date.now() - s);
    }
    return null;
}

/**
 * §6-3 인터럽트 턴 경과시간 동결. durationMs 가 이미 있으면 유지.
 * 라이브면 now - startedAt 으로 고정. 히스토리(__davisHistoryLoading)면 동결 불가
 * (DOM 에 per-node timestamp 없음) → 미설정(미표시)로 둔다 — ★B5/B8.
 */
function freezeTurnDuration(bubble) {
    if (!bubble) return;
    var durAttr = bubble.getAttribute('data-turn-duration-ms');
    if (durAttr && durAttr !== 'null') return;        // 이미 고정값 있음
    if (window.__davisHistoryLoading) return;          // 히스토리 → 미표시
    var s = parseInt(bubble.getAttribute('data-turn-started-at'), 10);
    if (!isNaN(s)) {
        bubble.setAttribute('data-turn-duration-ms', String(Math.max(0, Date.now() - s)));
    }
}

/** 텍스트 segment 래퍼가 렌더 가능한 내용(텍스트 또는 media)을 가졌는지. */
function turnSegmentHasContent(seg) {
    if (!seg) return false;
    var blocks = seg.querySelectorAll('.text-block');
    for (var i = 0; i < blocks.length; i++) {
        var t = (blocks[i].textContent || '').replace(/\u200b/g, '').trim();
        if (t) return true;
        if (blocks[i].querySelector('img, video, canvas, svg, pre, code, table')) return true;
    }
    return false;
}

/**
 * §5-1/§5-2 버블 직속 자식 중 "렌더 가능한 step 노드"를 도착 순서대로 반환.
 * 포함: 텍스트 segment(내용 有), 도구 그룹(taz, 도구 ≥1), 서브에이전트, code diff, thinking.
 * 제외(chrome): 헤더, interrupted 라벨, 스트리밍 인디케이터, diff 패널, 액션 버튼.
 */
function getTurnStepNodes(bubble) {
    if (!bubble) return [];
    var out = [];
    var kids = bubble.children;
    for (var i = 0; i < kids.length; i++) {
        var c = kids[i];
        if (!c.classList) continue;
        if (c.classList.contains('cc-turn-header') ||
            c.classList.contains('cc-interrupted-label') ||
            c.classList.contains('taz-thinking') ||
            c.classList.contains('diff-engine-panel') ||
            c.classList.contains('message-actions')) {
            continue;
        }
        if (c.classList.contains('cc-assistant-message')) {
            if (turnSegmentHasContent(c)) out.push(c);
            continue;
        }
        // 추론 블록도 taz-area 좌표계를 쓰므로 여기서 함께 잡힌다(.taz-item 보유).
        if (c.classList.contains('taz-area')) {
            if (c.querySelector('.taz-item')) out.push(c);
            continue;
        }
        if (c.classList.contains('agent-task-container')) {
            out.push(c);
        }
        // 그 외 알 수 없는 노드는 안전하게 무시(chrome 취급).
    }
    return out;
}

/** §7-1 정상 턴 reply 노드 선정: 마지막 reply 텍스트 segment, 없으면 마지막 텍스트 segment. */
function pickReplyNode(nodes) {
    var lastText = null, lastReply = null;
    for (var i = 0; i < nodes.length; i++) {
        var n = nodes[i];
        if (n.classList && n.classList.contains('cc-assistant-message')) {
            lastText = n;
            if (n.classList.contains('cc-assistant-message--reply')) lastReply = n;
        }
    }
    return lastReply || lastText;
}

function getTurnHeaderStepCount(bubble) {
    var marked = bubble.querySelectorAll(':scope > .cc-turn-step-node').length;
    if (marked > 0 || bubble.getAttribute('data-turn-finalized') === '1') {
        return marked;
    }

    var nodes = getTurnStepNodes(bubble);
    if (nodes.length === 0) return 0;

    var hasNonTextStep = nodes.some(function (n) {
        return !(n.classList && n.classList.contains('cc-assistant-message'));
    });
    if (!hasNonTextStep) return 0;

    var reply = pickReplyNode(nodes);
    return nodes.filter(function (n) { return n !== reply; }).length;
}

/** 턴 헤더(에이전트명·step수·시간·토글)를 버블 firstChild 로 만들거나 반환. */
function ensureTurnHeader(bubble) {
    if (!bubble) return null;
    bubble.classList.add('cc-turn');
    var header = bubble.querySelector(':scope > .cc-turn-header');
    if (header) return header;
    header = document.createElement('div');
    header.className = 'cc-turn-header';
    header.setAttribute('onclick', "toggleTurn('" + getMessageDomId(bubble) + "')");
    header.innerHTML =
        '<span class="cc-turn-agent">' + escapeHtml(TURN_AGENT_NAME) + '</span>' +
        '<span class="cc-turn-step-count" style="display:none;"></span>' +
        '<span class="cc-turn-time" style="display:none;"></span>' +
        '<span class="cc-turn-toggle" aria-hidden="true">&gt;</span>';
    bubble.insertBefore(header, bubble.firstChild);
    return header;
}

/** 헤더의 'N step' / 경과시간 텍스트 갱신. */
function updateTurnHeaderMeta(bubble) {
    if (!bubble) return;
    var header = bubble.querySelector(':scope > .cc-turn-header');
    if (!header) return;
    var stepEl = header.querySelector('.cc-turn-step-count');
    var timeEl = header.querySelector('.cc-turn-time');
    if (stepEl) {
        var stepCount = getTurnHeaderStepCount(bubble);
        if (stepCount >= 1) {
            stepEl.textContent = stepCount + ' step';
            stepEl.style.display = '';
        } else {
            stepEl.textContent = '';
            stepEl.style.display = 'none';
        }
    }
    if (timeEl) {
        var ms = turnDisplayDurationMs(bubble);
        var txt = (ms !== null) ? formatTurnDuration(ms) : '';
        timeEl.textContent = txt;
        timeEl.style.display = txt ? '' : 'none';
    }
}

/** 토글 아이콘은 텍스트 '>' 로 고정하고, 펼침/접힘 방향은 CSS 회전으로 표현한다. */
function setTurnToggleIcon(bubble) {
    var t = bubble.querySelector(':scope > .cc-turn-header .cc-turn-toggle');
    if (!t) return;
    t.textContent = '>';
}

function startTurnTicker(bubble) {
    stopTurnTicker(bubble);
    bubble.__turnTicker = window.setInterval(function () {
        if (bubble.getAttribute('data-turn-terminal') === 'true' ||
            bubble.hasAttribute('data-turn-interrupted')) {
            stopTurnTicker(bubble);
            return;
        }
        updateTurnHeaderMeta(bubble);
    }, 1000);
}

function stopTurnTicker(bubble) {
    if (bubble && bubble.__turnTicker) {
        window.clearInterval(bubble.__turnTicker);
        bubble.__turnTicker = null;
    }
}

/** §4 turn_start — 버블에 turn 메타 부착 + 헤더 생성 + 스트리밍(unfold) + 실시간 ticker. */
function onTurnStart(messageId, turnId, startedAt) {
    var bubble = getTurnContainer(messageId);
    if (!bubble) return;
    if (turnId) bubble.setAttribute('data-turn-id', turnId);
    if (startedAt) bubble.setAttribute('data-turn-started-at', String(startedAt));
    // 스트리밍 재개(HIL resume 등) — 종료/접힘/수동토글/finalize 상태 초기화하고 다시 진행 노출.
    bubble.removeAttribute('data-turn-terminal');
    bubble.removeAttribute('data-turn-finalized');
    bubble.removeAttribute('data-turn-manual-toggle');
    bubble.classList.remove('cc-turn-collapsed');
    ensureTurnHeader(bubble);
    updateTurnHeaderMeta(bubble);
    setTurnToggleIcon(bubble);
    startTurnTicker(bubble);
}

/** §4 turn_end — turn 메타 저장. terminal=false 는 HIL 멈춤(컨테이너 유지). terminal=true 면 ticker 정지(restructure 는 STREAM_END 뒤 finalizeTurn). */
function onTurnEnd(messageId, turnId, durationMs, terminal) {
    var bubble = getTurnContainer(messageId);
    if (!bubble) return;
    if (durationMs !== null && durationMs !== undefined && !isNaN(durationMs)) {
        bubble.setAttribute('data-turn-duration-ms', String(durationMs));
    }
    if (terminal) {
        bubble.setAttribute('data-turn-terminal', 'true');
        stopTurnTicker(bubble);
    }
    updateTurnHeaderMeta(bubble);
}

/**
 * §5/§7/§8 턴 확정 — step/reply 결정, 헤더 step수·시간 갱신, 자동 접힘.
 * 정상 종료(Java STREAM_END 최종 렌더 뒤) 또는 인터럽트(markStreamInterrupted)에서 호출.
 * DOM 이동 없이 step 노드에 .cc-turn-step-node 마킹만 한다.
 */
function finalizeTurn(messageId) {
    var bubble = getTurnContainer(messageId);
    if (!bubble) return;
    stopTurnTicker(bubble);
    // 답변 없이 추론만 오고 끝난 턴은 appendTurnNode 를 한 번도 안 타므로 여기서 닫는다.
    closeOpenThinkingBlock(bubble);
    ensureTurnHeader(bubble);

    var interrupted = bubble.hasAttribute('data-turn-interrupted') ||
        !!bubble.querySelector(':scope > .cc-interrupted-label');
    if (interrupted) {
        bubble.setAttribute('data-turn-interrupted', '1');
        freezeTurnDuration(bubble);
        // HIL 취소 후 재개 콘텐츠가 라벨 뒤에 쌓였을 수 있으므로 라벨을 턴 맨 끝으로.
        // (라벨은 항상 턴 말미 1회 — VSCode 정본과 동일)
        var interruptedLabel = bubble.querySelector(':scope > .cc-interrupted-label');
        if (interruptedLabel && bubble.lastElementChild !== interruptedLabel) {
            bubble.appendChild(interruptedLabel);
        }
    } else {
        bubble.setAttribute('data-turn-terminal', 'true');
    }

    // 이전 마킹 제거(재-finalize 안전성).
    var prev = bubble.querySelectorAll(':scope > .cc-turn-step-node');
    Array.prototype.forEach.call(prev, function (n) { n.classList.remove('cc-turn-step-node'); });

    var nodes = getTurnStepNodes(bubble);
    var steps;
    if (interrupted) {
        // §8 reply 추출 안 함. 노드 ≤1 → step 없음(그 노드 그대로 보임); ≥2 → 전부 step(도착순).
        steps = (nodes.length <= 1) ? [] : nodes;
    } else {
        var reply = pickReplyNode(nodes);
        steps = nodes.filter(function (n) { return n !== reply; });
    }
    steps.forEach(function (n) { n.classList.add('cc-turn-step-node'); });

    var toggleable = steps.length >= 1;
    bubble.classList.toggle('cc-turn--toggleable', toggleable);
    updateTurnHeaderMeta(bubble);
    setTurnToggleIcon(bubble);
    bubble.setAttribute('data-turn-finalized', '1');

    if (toggleable && !bubble.hasAttribute('data-turn-manual-toggle')) {
        // §7-2 350ms 후 자동 접힘(수동토글 안 했을 때만).
        window.setTimeout(function () {
            if (!bubble.hasAttribute('data-turn-manual-toggle')) {
                bubble.classList.add('cc-turn-collapsed');
                setTurnToggleIcon(bubble);
                scheduleAssistantRailRefresh(bubble);
            }
        }, 350);
    } else if (!toggleable) {
        bubble.classList.remove('cc-turn-collapsed');
    }
    scheduleAssistantRailRefresh(bubble);
}

/** 헤더 클릭/토글 — 종료된(토글 가능) 턴에서만 접힘/펼침 수동 전환. */
function toggleTurn(messageId) {
    var bubble = getTurnContainer(messageId);
    if (!bubble || !bubble.classList.contains('cc-turn--toggleable')) return;
    bubble.setAttribute('data-turn-manual-toggle', '1');
    bubble.classList.toggle('cc-turn-collapsed');
    setTurnToggleIcon(bubble);
    refreshAssistantRailAfterTransition(
        bubble.querySelector(':scope > .cc-turn-step-node'),
        bubble
    );
}
