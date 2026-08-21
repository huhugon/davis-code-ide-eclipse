package com.skax.davis.ui.board;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * DC-993: macOS ATS 우회용 loopback 리버스 프록시(공지 게시판 전용).
 *
 * <p><b>문제</b>: macOS Eclipse 의 SWT Browser 는 WKWebView 기반이라 App Transport Security(ATS)가
 * {@code http://}(비보안) 로드를 차단한다. 공지 게시판을 http Admin 서버에서 직접 열면
 * "App Transport Security policy requires the use of a secure connection" 로 로드가 실패한다.
 *
 * <p><b>우회</b>: ATS 는 macOS 전용이며 <b>loopback(127.0.0.1) 연결에는 적용되지 않는다</b>. 따라서
 * 게시판을 {@code http://127.0.0.1:{ephemeralPort}/...} 로 서빙(Admin 으로 포워딩)하면 ATS 를 우회한다.
 * board SPA 는 API 를 same-origin 상대경로({@code /api/...})로 호출하므로, 이 프록시가 {@code /board}
 * HTML 과 {@code /api/*}, 정적 자산을 포함한 <b>모든 경로</b>를 설정된 Admin origin 한 곳으로만 포워딩한다.
 *
 * <p><b>보안</b>: 127.0.0.1(loopback)에만 바인드하고(0.0.0.0 금지), 단일 Admin origin 으로만 포워딩한다
 * (오픈 프록시 아님). 라이선스 키·쿠키 값은 로그에 남기지 않는다.
 *
 * <p><b>라이프사이클</b>: 싱글턴. 게시판 최초 오픈 시 lazy 로 기동·재사용하며, Admin origin 이 바뀌면
 * 서버 재기동 없이 타깃만 재설정한다(포트 유지). 플러그인 stop/dispose 시 종료한다.
 */
public final class LoopbackBoardProxy {

	private static final Logger logger = LoggerFactory.getLogger(LoopbackBoardProxy.class);

	/** 요청 헤더 중 업스트림으로 그대로 넘기면 안 되는(HttpClient 가 관리/금지하는) 헤더. 소문자 비교. */
	private static final Set<String> SKIP_REQUEST_HEADERS = Set.of(
			"connection", "content-length", "host", "upgrade", "http2-settings",
			"keep-alive", "transfer-encoding", "te", "trailer", "proxy-connection", "expect");

	/** 응답 헤더 중 HttpServer 가 직접 관리하므로 업스트림에서 복사하면 안 되는 헤더. 소문자 비교.
	 *  Content-Encoding(gzip 등)은 <b>유지</b>한다(바디를 디코딩하지 않고 원문 그대로 전달). */
	private static final Set<String> SKIP_RESPONSE_HEADERS = Set.of(
			"content-length", "transfer-encoding", "connection");

	private static final LoopbackBoardProxy INSTANCE = new LoopbackBoardProxy();

	private HttpServer server;
	private ExecutorService executor;
	private HttpClient httpClient;
	/** 현재 포워딩 대상 Admin origin(정규화된 scheme://host[:port], 끝 슬래시·/api 없음). */
	private volatile String adminOrigin;

	private LoopbackBoardProxy() {
	}

	public static LoopbackBoardProxy getInstance() {
		return INSTANCE;
	}

	/**
	 * 프록시를 기동(최초 1회)하거나 재사용한다. 이미 기동돼 있으면 포워딩 대상만 갱신한다.
	 *
	 * @param adminOrigin 포워딩 대상 Admin origin(정규화 완료된 {@code scheme://host[:port]})
	 * @throws IOException 서버 바인드 실패 시
	 */
	public synchronized void ensureStarted(String adminOrigin) throws IOException {
		if (adminOrigin == null || adminOrigin.trim().isEmpty()) {
			throw new IOException("adminOrigin is empty");
		}
		this.adminOrigin = adminOrigin.trim();

		if (this.server != null) {
			return;
		}

		HttpServer created = HttpServer.create(
				new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
		this.executor = Executors.newCachedThreadPool(new DaemonThreadFactory());
		created.setExecutor(this.executor);
		this.httpClient = HttpClient.newBuilder()
				.followRedirects(HttpClient.Redirect.NEVER) // 3xx 는 그대로 브라우저에 전달
				.connectTimeout(Duration.ofSeconds(10))
				.build();
		created.createContext("/", this::handle);
		created.start();
		this.server = created;

		logger.debug("Loopback board proxy started on {} → forwarding to admin origin",
				baseUrl()); // 대상 origin 은 host 유출 방지 차원에서 상세 로그 생략
	}

	/** {@code http://127.0.0.1:{port}} 형태의 프록시 base URL. 기동 전이면 {@code null}. */
	public synchronized String baseUrl() {
		if (this.server == null) {
			return null;
		}
		return "http://127.0.0.1:" + this.server.getAddress().getPort();
	}

	/** 프록시를 종료한다(플러그인 stop/dispose 시). 미기동이면 no-op. */
	public synchronized void stop() {
		if (this.server != null) {
			try {
				this.server.stop(0);
			} catch (Exception e) {
				logger.debug("Loopback board proxy stop error: {}", e.getMessage());
			}
			this.server = null;
		}
		if (this.executor != null) {
			this.executor.shutdownNow();
			this.executor = null;
		}
		this.httpClient = null;
	}

	/** HttpExchange 를 Admin origin 으로 그대로 포워딩하고 응답을 원문대로 반환한다. */
	private void handle(HttpExchange exchange) {
		try {
			String target = this.adminOrigin;
			HttpClient client = this.httpClient;
			if (target == null || client == null) {
				sendError(exchange, 502);
				return;
			}

			URI uri = exchange.getRequestURI();
			String pathAndQuery = uri.getRawPath();
			if (uri.getRawQuery() != null) {
				pathAndQuery += "?" + uri.getRawQuery();
			}

			byte[] requestBody = readAll(exchange.getRequestBody());
			HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
					.uri(URI.create(target + pathAndQuery))
					.timeout(Duration.ofSeconds(30))
					.method(exchange.getRequestMethod(),
							HttpRequest.BodyPublishers.ofByteArray(requestBody));

			// 요청 헤더 전달(X-License-Key·Cookie 포함). HttpClient 가 금지/관리하는 헤더는 제외.
			for (Map.Entry<String, List<String>> e : exchange.getRequestHeaders().entrySet()) {
				String name = e.getKey();
				if (name == null || SKIP_REQUEST_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
					continue;
				}
				for (String value : e.getValue()) {
					try {
						reqBuilder.header(name, value);
					} catch (IllegalArgumentException ignore) {
						// HttpClient 가 거부하는 제한 헤더는 조용히 스킵
					}
				}
			}

			HttpResponse<byte[]> upstream = client.send(reqBuilder.build(),
					HttpResponse.BodyHandlers.ofByteArray());

			// 응답 헤더 복사(Content-Encoding 등 유지, 길이/청크/커넥션 헤더는 HttpServer 가 관리).
			for (Map.Entry<String, List<String>> e : upstream.headers().map().entrySet()) {
				String name = e.getKey();
				if (name == null || name.startsWith(":")
						|| SKIP_RESPONSE_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
					continue;
				}
				exchange.getResponseHeaders().put(name, e.getValue());
			}

			byte[] body = upstream.body();
			int status = upstream.statusCode();
			if (body != null && body.length > 0) {
				exchange.sendResponseHeaders(status, body.length);
				try (OutputStream os = exchange.getResponseBody()) {
					os.write(body);
				}
			} else {
				exchange.sendResponseHeaders(status, -1); // 바디 없음(204/304/3xx 등)
			}
		} catch (Exception e) {
			// 민감정보(키·쿠키) 유출 방지 위해 예외 메시지만 debug 로 남긴다.
			logger.debug("Loopback board proxy forward failed: {}", e.getMessage());
			sendError(exchange, 502);
		} finally {
			exchange.close();
		}
	}

	private static void sendError(HttpExchange exchange, int status) {
		try {
			exchange.sendResponseHeaders(status, -1);
		} catch (IOException ignore) {
			// 이미 응답이 시작됐거나 커넥션이 끊긴 경우
		}
	}

	private static byte[] readAll(InputStream in) throws IOException {
		try (InputStream is = in) {
			return is.readAllBytes();
		}
	}

	/** 프록시 스레드가 Eclipse 종료를 막지 않도록 데몬 스레드로 생성. */
	private static final class DaemonThreadFactory implements java.util.concurrent.ThreadFactory {
		private final AtomicInteger seq = new AtomicInteger(1);

		@Override
		public Thread newThread(Runnable r) {
			Thread t = new Thread(r, "davis-board-proxy-" + seq.getAndIncrement());
			t.setDaemon(true);
			return t;
		}
	}
}
