package com.skax.davis.ui.preference;

import java.io.File;
import java.util.Collections;

import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.SecurePreferencesFactory;
import org.eclipse.equinox.security.storage.StorageException;
import org.eclipse.equinox.security.storage.provider.IProviderHints;
import org.eclipse.jface.preference.IPreferenceStore;
import org.osgi.framework.Bundle;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * OS 보안 저장소(Equinox Secure Storage) 기반 라이선스 키 보관 유틸 (DC-450).
 *
 * <p>기존 라이선스 키는 IPreferenceStore의 평문 {@code .prefs} 파일에 저장되었으나,
 * 본 유틸을 통해 OS 키체인(Windows DPAPI / macOS Keychain 등)으로 암호화 보관한다.
 *
 * <p><b>Fail-open 정책:</b> 보안 저장소가 잠겨 있거나(마스터 패스워드 취소) 복호화에
 * 실패하는 등 접근 불가 시 예외를 흡수하고 빈 문자열을 반환한다. 인증만 실패할 뿐
 * IDE는 계속 동작한다 (기존 {@code IPreferenceStore#getString} 계약과 일치).
 *
 * <p>스코프는 라이선스 키({@code davis.license.key})로 한정한다. {@code davis.api.key}는
 * 본 티켓 범위에서 제외되어 평문 IPreferenceStore에 그대로 둔다.
 */
public final class DavisSecureStorageUtil {

	private static final Logger logger = LoggerFactory.getLogger(DavisSecureStorageUtil.class);

	/** 보안 저장소 내 노드 경로 (root 기준 상대, 슬래시 구분). */
	private static final String NODE_PATH = "com/skax/davis";

	/** 보안 저장소 내 라이선스 키 엔트리 이름. */
	private static final String LICENSE_ENTRY = "license.key";

	/** 워크스페이스 전용 보안 저장소 파일명 (워크스페이스별 plugin state 디렉터리 아래). */
	private static final String WORKSPACE_STORE_FILE_NAME = "secure_storage";

	/**
	 * 라이선스 키 메모리 캐시. {@code null} = 미적재.
	 *
	 * <p>보안 저장소 읽기는 느리고(매번 복호화), getLicenseKey()는 상태 폴러·재연결·인증 등에서
	 * 빈번히 호출된다. 매 호출마다 보안 저장소를 읽으면 (1) 성능 저하, (2) 마이그레이션이 반복
	 * 트리거되어 {@code DAVIS_LICENSE_KEY} property change → 재연결 Job → getLicenseKey → … 의
	 * 피드백 루프(잠재적 OOM)가 발생할 수 있다. 기동 시 1회 적재 후 캐시를 반환해 이를 차단한다.
	 */
	private static volatile String cachedLicenseKey;

	/**
	 * 현재 캐시된 라이선스 키가 워크스페이스 전용 노드에서 왔는지 (DC-1628).
	 * {@code false} = 전역(공용) 노드에서 로드됨(기본값 — 워크스페이스 전용 항목 없음).
	 */
	private static volatile boolean cachedWorkspaceScoped;

	private DavisSecureStorageUtil() {
	}

	/**
	 * 보안 저장소 노드를 반환한다. headless 환경 등으로 기본 저장소가 없으면 null.
	 */
	private static ISecurePreferences node() {
		ISecurePreferences root = SecurePreferencesFactory.getDefault();
		if (root == null) {
			return null;
		}
		return root.node(NODE_PATH);
	}

	/**
	 * 현재 워크스페이스 전용 보안 저장소 루트를 반환한다 (DC-1628).
	 *
	 * <p><b>공용 저장소의 자식 노드가 아니라 완전히 별도의 파일</b>을 연다 —
	 * {@code Platform.getStateLocation(bundle)}(이 코드베이스의 기존 컨벤션, 워크스페이스별
	 * {@code .metadata/.plugins/<plugin-id>/} 디렉터리, {@code PluginFileLogger}·
	 * {@code NotificationCenter}에서도 사용)에 이 워크스페이스만의 {@code secure_storage} 파일을
	 * 둔다. 자식 노드로만 나누면 물리 파일 자체는 여전히 사용자 계정당 하나(Equinox 기본 저장소)를
	 * 공유해, 두 Eclipse 인스턴스를 동시에 띄우면 어느 한쪽이 저장할 때마다 "다른 프로그램이 이
	 * 파일을 수정했습니다" 충돌 다이얼로그가 뜬다(실기기 검증 중 발견) — 파일 자체를 워크스페이스별로
	 * 분리해야 이 충돌이 원천적으로 없어진다.
	 *
	 * <p>워크스페이스(인스턴스 위치)를 구할 수 없으면(headless 등) null.
	 *
	 * <p><b>{@code IProviderHints.PROMPT_USER = false}</b>: 이 파일은 워크스페이스마다 새로
	 * 생성되는 내부용 저장소다. 옵션 없이 열면 Equinox가 신규 파일마다 "마스터 암호 만들기/힌트"
	 * UI를 워크스페이스 수만큼 반복해서 띄운다(실기기 검증 중 발견) — 사용자가 워크스페이스마다
	 * 별도 마스터 암호를 관리할 이유가 없으므로 프롬프트를 끄고 비대화형 기본 암호로 생성한다.
	 * 기존 전역 저장소({@link #node()})는 DC-450 때 이미 생성되어 있어 영향 없다.
	 *
	 * <p><b>패키지 내 공용 진입점(DC-1628)</b>: 라이선스 키뿐 아니라 {@code PersonalMcpOAuthManager}·
	 * {@code PersonalMcpManager}·{@code PersonalLlmManager}도 이 파일 루트 아래에 각자 자기
	 * 노드 경로로 저장한다(하나의 워크스페이스 = 하나의 보안 저장소 파일). 그 전엔 이들이
	 * {@code SecurePreferencesFactory.getDefault()}(계정 공유 파일)를 직접 썼는데, 라이선스 키만
	 * 분리해도 두 인스턴스가 개인 MCP/LLM 자격증명을 저장할 때 여전히 같은 충돌이 재현됐다(실기기
	 * 검증 중 발견) — 이 워크스페이스에서 저장되는 모든 비밀값을 이 파일 하나로 모아야 한다.
	 */
	static ISecurePreferences workspaceStorageRoot() {
		try {
			Bundle bundle = DavisCodeUI.getDefault().getBundle();
			IPath stateLocation = Platform.getStateLocation(bundle);
			File storeFile = stateLocation.append(WORKSPACE_STORE_FILE_NAME).toFile();
			return SecurePreferencesFactory.open(storeFile.toURI().toURL(),
					Collections.singletonMap(IProviderHints.PROMPT_USER, Boolean.FALSE));
		} catch (Exception e) {
			logger.warn("Failed to open workspace-scoped secure storage (falling back to global): {}", e.getMessage());
			return null;
		}
	}

	/**
	 * 이 창(Eclipse 인스턴스)에 워크스페이스 전용 라이선스 키를 저장할 수 있는지.
	 * 설정 화면의 "이 워크스페이스에만 적용" 체크박스 활성화 조건으로 쓴다.
	 */
	public static boolean hasWorkspace() {
		return workspaceStorageRoot() != null;
	}

	/**
	 * 현재 캐시된 라이선스 키가 워크스페이스 전용 노드에서 왔는지, 전역 노드에서 왔는지.
	 * 캐시가 아직 없으면 먼저 적재한다.
	 */
	public static boolean isWorkspaceScoped() {
		if (cachedLicenseKey == null) {
			ensureLoaded();
		}
		return cachedWorkspaceScoped;
	}

	/**
	 * 라이선스 키를 조회한다.
	 *
	 * <p>보안 저장소가 비어 있으면 레거시 평문 preference에서 일회성 마이그레이션을 시도한다.
	 * 보안 저장소 접근 실패 시(fail-open) 레거시 평문 값을 그대로 반환한다.
	 *
	 * @return 라이선스 키, 없으면 빈 문자열 (절대 null 아님)
	 */
	public static String getLicenseKey() {
		String cached = cachedLicenseKey;
		return (cached != null) ? cached : ensureLoaded();
	}

	/**
	 * 캐시가 비어 있으면 보안 저장소에서 1회 적재한다(필요 시 평문 마이그레이션/잔재 정리 포함).
	 * 이후 호출은 {@link #getLicenseKey()}가 캐시를 바로 반환한다.
	 *
	 * <p>{@code synchronized} — 여러 스레드(UI/재연결 Job/상태 폴러)가 동시에 진입해도 적재는 1회.
	 * 적재 중 발생하는 평문 정리({@code clearLegacyPlaintext})가 property change → 재연결 Job을
	 * 유발하더라도, 캐시를 먼저 설정하므로 그 경로의 getLicenseKey는 캐시를 반환해 루프가 끊긴다.
	 */
	private static synchronized String ensureLoaded() {
		if (cachedLicenseKey != null) {
			return cachedLicenseKey; // 다른 스레드가 먼저 적재함
		}

		String value;
		ISecurePreferences node = node();
		if (node == null) {
			// 보안 저장소 사용 불가: 레거시 평문으로 폴백 (fail-open)
			value = readLegacyPlaintext();
		} else {
			try {
				String secure = node.get(LICENSE_ENTRY, "");
				if (secure != null && !secure.isEmpty()) {
					value = secure;
					cachedLicenseKey = value; // 평문 정리가 유발할 재연결의 getLicenseKey가 캐시를 보도록 선설정
					// 보안 저장소가 정본 — 평문 잔재가 남아 있으면 정리
					if (!readLegacyPlaintext().isEmpty()) {
						clearLegacyPlaintext();
					}
				} else {
					// 보안 저장소가 비어 있으면 평문 → 보안 저장소 이전
					String migrated = migrateLegacyLicenseKey(node);
					value = (migrated != null) ? migrated : "";
				}
			} catch (StorageException e) {
				// 잠김/취소/복호화 실패: fail-open
				logger.warn("Failed to read license key from secure storage (fail-open): {}", e.getMessage());
				value = readLegacyPlaintext();
			}
		}

		cachedLicenseKey = value;
		cachedWorkspaceScoped = false;

		// DC-1628: 워크스페이스 전용 노드가 있으면 위에서 로드한 전역 값을 덮는다.
		// 없으면(워크스페이스 미해석 포함) 전역 값을 그대로 쓴다 — 명시적 폴백.
		ISecurePreferences wsNode = workspaceStorageRoot();
		if (wsNode != null) {
			try {
				String wsValue = wsNode.get(LICENSE_ENTRY, "");
				if (wsValue != null && !wsValue.isEmpty()) {
					cachedLicenseKey = wsValue;
					cachedWorkspaceScoped = true;
					return wsValue;
				}
			} catch (StorageException e) {
				logger.warn("Failed to read workspace-scoped license key (falling back to global): {}", e.getMessage());
			}
		}

		return value;
	}

	/**
	 * 라이선스 키를 전역(공용) 보안 저장소에 암호화 저장한다. 빈 값이면 엔트리를 제거한다.
	 *
	 * <p>{@link #setLicenseKey(String, boolean)}에 {@code workspaceScoped=false}로 위임한다
	 * (기존 유일한 호출부 {@link SecureLicenseKeyFieldEditor}의 동작은 그대로 유지).
	 *
	 * @param value 저장할 라이선스 키 (null/빈 문자열이면 삭제)
	 */
	public static void setLicenseKey(String value) {
		setLicenseKey(value, false);
	}

	/**
	 * 라이선스 키를 저장한다 (DC-1628).
	 *
	 * @param value 저장할 라이선스 키 (null/빈 문자열이면 삭제)
	 * @param workspaceScoped true면 이 워크스페이스 전용 노드에 저장(워크스페이스를 해석할 수 없으면
	 *        전역 노드로 폴백). false면 기존과 동일하게 전역 노드에 저장.
	 */
	public static void setLicenseKey(String value, boolean workspaceScoped) {
		String normalized = (value == null) ? "" : value;
		ISecurePreferences targetNode = workspaceScoped ? workspaceStorageRoot() : null;
		boolean effectiveWorkspaceScoped = targetNode != null;
		if (targetNode == null) {
			targetNode = node();
		}
		if (targetNode == null) {
			logger.warn("Secure storage unavailable; license key not persisted");
			cachedLicenseKey = normalized; // 캐시는 갱신해 세션 동작 유지
			cachedWorkspaceScoped = effectiveWorkspaceScoped;
			return;
		}
		try {
			if (normalized.isEmpty()) {
				targetNode.remove(LICENSE_ENTRY);
			} else {
				targetNode.put(LICENSE_ENTRY, normalized, true /* encrypt */);
			}
			targetNode.flush();
		} catch (Exception e) {
			// StorageException(저장) / IOException(flush) 등: fail-open
			logger.warn("Failed to store license key to secure storage (fail-open): {}", e.getMessage());
		}
		// 캐시 갱신(성패 무관) — clearLegacyPlaintext가 유발할 재연결의 getLicenseKey가 신값을 보도록 먼저 설정
		cachedLicenseKey = normalized;
		cachedWorkspaceScoped = effectiveWorkspaceScoped;
		// 보안 저장소에 기록한 이상 평문 사본이 남아있을 이유가 없다 — 변경(save)·마이그레이션 모두에서
		// 평문 .prefs 잔재를 즉시 제거한다(키 변경 경로는 마이그레이션을 거치지 않으므로 여기서 처리).
		clearLegacyPlaintext();
	}

	/**
	 * 라이선스 키를 제거한다(전역 노드 기준).
	 */
	public static void clearLicenseKey() {
		setLicenseKey("");
	}

	/**
	 * 이 워크스페이스 전용 라이선스 키만 삭제하고 전역 값으로 복귀한다 (DC-1628).
	 * "이 워크스페이스에만 적용" 체크 해제 시 사용 — 전역 노드 자체는 건드리지 않는다.
	 */
	public static void clearWorkspaceLicenseKey() {
		ISecurePreferences wsNode = workspaceStorageRoot();
		if (wsNode != null) {
			try {
				wsNode.remove(LICENSE_ENTRY);
				wsNode.flush();
			} catch (Exception e) {
				logger.warn("Failed to clear workspace-scoped license key (fail-open): {}", e.getMessage());
			}
		}
		String globalValue;
		ISecurePreferences node = node();
		if (node == null) {
			globalValue = readLegacyPlaintext();
		} else {
			try {
				globalValue = node.get(LICENSE_ENTRY, "");
				if (globalValue == null) {
					globalValue = "";
				}
			} catch (StorageException e) {
				logger.warn("Failed to read global license key after clearing workspace scope: {}", e.getMessage());
				globalValue = "";
			}
		}
		cachedLicenseKey = globalValue;
		cachedWorkspaceScoped = false;
	}

	/**
	 * 레거시 평문 preference에 저장된 라이선스 키를 보안 저장소로 일회성 이전한다.
	 *
	 * <p>이전 성공 시 평문 값은 제거한다. 시작 시점(Activator)에서 호출하여 잠긴
	 * 저장소가 해제된 직후 곧바로 이전되도록 한다. idempotent — 여러 번 호출해도 안전.
	 */
	public static void migrateLegacyLicenseKey() {
		// 캐시 적재가 곧 마이그레이션/잔재 정리를 포함한다. 기동 시 미리 적재해 두면
		// 이후 getLicenseKey() 호출이 보안 저장소를 다시 읽지 않는다.
		ensureLoaded();
	}

	/**
	 * 평문 → 보안 저장소 이전 본체. secure 노드가 비어 있다고 확인된 상태에서 호출한다.
	 *
	 * @return 이전된 키, 이전할 평문이 없으면 null
	 */
	private static String migrateLegacyLicenseKey(ISecurePreferences node) {
		String legacy = readLegacyPlaintext();
		if (legacy.isEmpty()) {
			return null;
		}
		try {
			node.put(LICENSE_ENTRY, legacy, true);
			node.flush();
			cachedLicenseKey = legacy; // 평문 정리(→ property change → 재연결)가 캐시를 보도록 선설정
			clearLegacyPlaintext();
			logger.debug("Migrated license key from plaintext preferences to secure storage");
		} catch (Exception e) {
			// 이전 실패 시 평문은 보존하여 동작 유지 (fail-open)
			logger.warn("License key migration failed, keeping plaintext value (fail-open): {}", e.getMessage());
		}
		return legacy;
	}

	/**
	 * 레거시 평문 IPreferenceStore에서 라이선스 키를 읽는다.
	 */
	private static String readLegacyPlaintext() {
		try {
			IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
			String value = store.getString(DavisPreferenceConstants.DAVIS_LICENSE_KEY);
			return value != null ? value : "";
		} catch (Exception e) {
			return "";
		}
	}

	/**
	 * 레거시 평문 라이선스 키를 제거한다(기본값으로 리셋).
	 */
	private static void clearLegacyPlaintext() {
		try {
			IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
			store.setToDefault(DavisPreferenceConstants.DAVIS_LICENSE_KEY);
			// setToDefault는 in-memory store만 갱신한다. .prefs 파일에 즉시 반영하려면
			// InstanceScope 노드에서 직접 제거 후 flush한다(이중 안전 — setToDefault 미반영 케이스 방지).
			IEclipsePreferences node = InstanceScope.INSTANCE.getNode(DavisCodeUI.PLUGIN_ID);
			node.remove(DavisPreferenceConstants.DAVIS_LICENSE_KEY);
			node.flush();
		} catch (Exception e) {
			logger.warn("Failed to clear legacy plaintext license key: {}", e.getMessage());
		}
	}
}
