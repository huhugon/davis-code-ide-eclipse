package com.skax.davis.ui.chat.view.function;

import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.fasterxml.jackson.databind.JsonNode;
import com.skax.davis.ui.chat.protocol.MessageFactory;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * JS → Java: 코드 블록 Run 액션 진입 (ADR-012 경로 A/B 공통).
 *
 * <p>{@code BrowserFunction.function()} 은 SWT UI 스레드에서 <b>동기로</b> 실행된다. 여기서
 * {@code /validate}(connect 1s + read 2s, 총 3초 예산) 를 그대로 부르면 IDE 전체 UI 가 최대
 * 3초 얼어붙는다. 그래서 파싱만 즉시 하고 나머지는 백그라운드로 넘긴 뒤 곧바로 반환한다.
 *
 * <p><b>Job 을 쓰는 이유</b> — 이전에는 클릭마다 {@code new Thread} 를 만들어 버렸다(DC-702 §6
 * 잔여 항목). 상한이 없어 연타하면 스레드가 무제한으로 늘어난다. Job 은 플랫폼이 관리하는
 * 워커 풀에서 실행되므로 상한을 얻으면서 병렬성은 그대로 유지한다.
 *
 * <p><b>스케줄링 룰을 주지 않는 이유</b> — 룰을 걸거나 단일 스레드 실행기로 바꾸면 검증이
 * 직렬화된다. 코드 블록 두 개를 연달아 누르면 두 번째가 첫 번째의 3초를 기다리게 되어
 * 없던 지연이 새로 생긴다. 여기서 필요한 것은 스레드 상한이지 직렬화가 아니다.
 *
 * <p>같은 이유로 {@link ChatContentView} 의 {@code runAndSendScheduler}(경로 B 30초 타임아웃용
 * 단일 스레드 스케줄러)를 재사용하지 않는다. 3초 블로킹 HTTP 를 그 스레드에 얹으면 보장해야
 * 할 30초 상한이 그만큼 밀린다.
 */
public class RunCodeCommandFunction extends BrowserFunction {
    private static final Logger logger = LoggerFactory.getLogger(RunCodeCommandFunction.class);

    /** Progress 뷰에 노출되는 이름 — 검증 3초 동안 사용자가 볼 수 있는 유일한 진행 표시다. */
    private static final String JOB_NAME = "AXGentic: 명령 실행 검증";

    private final ChatContentView view;

    public RunCodeCommandFunction(Browser browser, String name, ChatContentView view) {
        super(browser, name);
        this.view = view;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments.length < 1 || !(arguments[0] instanceof String)) {
            return null;
        }
        String payload = (String) arguments[0];

        Job job = Job.create(JOB_NAME, monitor -> {
            try {
                JsonNode node = MessageFactory.getObjectMapper().readTree(payload);
                String command = text(node, "command");
                String mode = text(node, "mode");
                String messageId = text(node, "messageId");
                view.handleCodeCommandAction(command, mode, messageId);
            } catch (Exception e) {
                logger.error("Failed to handle code command action", e);
                view.showCommandError(e.getMessage());
            }
            // 실패는 위에서 사용자에게 알리고 로그를 남겼다. 여기서 ERROR 를 돌려주면
            // 플랫폼이 에러 로그에 한 번 더 쌓을 뿐이라 항상 OK 로 닫는다.
            return Status.OK_STATUS;
        });
        // 사용자 클릭에 대한 응답이므로 짧은 우선순위. setUser(true) 는 모달 진행 대화상자를
        // 띄워 흐름을 끊으므로 쓰지 않는다.
        job.setPriority(Job.SHORT);
        job.schedule();
        return null;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node != null ? node.get(field) : null;
        return value != null && !value.isNull() ? value.asText() : "";
    }
}
