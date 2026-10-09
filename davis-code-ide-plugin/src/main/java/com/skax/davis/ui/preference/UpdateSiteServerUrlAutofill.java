package com.skax.davis.ui.preference;

import java.io.IOException;
import java.net.URI;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import org.eclipse.equinox.p2.core.IProvisioningAgent;
import org.eclipse.equinox.p2.repository.IRepositoryManager;
import org.eclipse.equinox.p2.repository.metadata.IMetadataRepositoryManager;
import org.eclipse.jface.preference.IPersistentPreferenceStore;
import org.eclipse.jface.preference.IPreferenceStore;
import org.osgi.framework.BundleContext;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceReference;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 서버 주소가 설정된 적 없는 작업 공간에서, 플러그인을 설치한 업데이트 사이트 주소로 서버 주소를 한 번 채운다.
 *
 * <p>플러그인 시작({@code DavisCodeUI.start})에서 Runtime 자동 시작보다 먼저 부른다. Runtime 은 시작할 때의 서버
 * 주소로 뜨므로, 늦게 채우면 독립 모드로 먼저 뜬다.</p>
 *
 * <p>작업 공간마다 한 번만 판정한다({@link DavisPreferenceConstants#ADMIN_BACKEND_URL_AUTOFILL_CHECKED}). 채웠든 아니든
 * 판정을 마치면 표식을 남겨, 사용자가 나중에 비우거나 바꾼 값을 다시 덮어쓰지 않는다. p2 조회에 실패했을 때만 표식을
 * 남기지 않고 다음 시작에서 다시 판정한다. 주소 변환과 후보 고르기는 {@link UpdateSiteServerUrl} 이 한다.</p>
 *
 * <p>p2 번들은 선택 의존이다(MANIFEST {@code resolution:=optional}). p2 가 없으면 이 클래스를 불러올 때
 * {@link LinkageError} 가 나므로 호출하는 쪽에서 받는다.</p>
 */
public final class UpdateSiteServerUrlAutofill {

	private static final Logger logger = LoggerFactory.getLogger(UpdateSiteServerUrlAutofill.class);
	private static final String CURRENT_AGENT_FILTER = "(" + IProvisioningAgent.SERVICE_CURRENT + "=true)";

	private UpdateSiteServerUrlAutofill() {
	}

	public static void fillOnce(BundleContext context, IPreferenceStore store) {
		if (store.getBoolean(DavisPreferenceConstants.ADMIN_BACKEND_URL_AUTOFILL_CHECKED)) {
			return;
		}
		List<URI> knownSites = readKnownSites(context);
		if (knownSites == null) {
			return;
		}
		String url = UpdateSiteServerUrl.autofillValue(
				store.getString(DavisPreferenceConstants.ADMIN_BACKEND_URL), knownSites);
		if (url != null) {
			store.setValue(DavisPreferenceConstants.ADMIN_BACKEND_URL, url);
			logger.info("Admin Backend URL 을 설치한 업데이트 사이트 주소로 채움: {}", url);
		} else {
			logger.debug("Admin Backend URL 자동 채움 안 함 (이미 설정됐거나 업데이트 사이트 후보가 하나가 아님): {}", knownSites);
		}
		store.setValue(DavisPreferenceConstants.ADMIN_BACKEND_URL_AUTOFILL_CHECKED, true);
		save(store);
	}

	/** p2 에 등록된(사용 중인) 사이트 주소. 조회할 수 없으면 null. */
	private static List<URI> readKnownSites(BundleContext context) {
		Collection<ServiceReference<IProvisioningAgent>> refs;
		try {
			// IProvisioningAgent 클래스를 불러오는 순간 p2.core 가 지연 활성화되며 현재 에이전트를 서비스로 등록한다
			refs = context.getServiceReferences(IProvisioningAgent.class, CURRENT_AGENT_FILTER);
		} catch (InvalidSyntaxException e) {
			logger.warn("p2 에이전트 조회 필터 오류: {}", e.getMessage());
			return null;
		}
		if (refs.isEmpty()) {
			logger.debug("p2 현재 에이전트가 없어 업데이트 사이트 목록을 읽지 못함");
			return null;
		}
		ServiceReference<IProvisioningAgent> ref = refs.iterator().next();
		IProvisioningAgent agent = context.getService(ref);
		try {
			Object manager = agent == null ? null : agent.getService(IMetadataRepositoryManager.SERVICE_NAME);
			if (!(manager instanceof IMetadataRepositoryManager)) {
				logger.debug("p2 메타데이터 저장소 관리자가 없어 업데이트 사이트 목록을 읽지 못함");
				return null;
			}
			URI[] sites = ((IMetadataRepositoryManager) manager).getKnownRepositories(IRepositoryManager.REPOSITORIES_ALL);
			return Arrays.asList(sites);
		} finally {
			context.ungetService(ref);
		}
	}

	private static void save(IPreferenceStore store) {
		if (!(store instanceof IPersistentPreferenceStore)) {
			return;
		}
		try {
			((IPersistentPreferenceStore) store).save();
		} catch (IOException e) {
			// 저장 실패해도 메모리 값으로 이번 실행은 동작하고, Eclipse 종료 시 다시 저장된다
			logger.warn("Admin Backend URL 자동 채움 저장 실패: {}", e.getMessage());
		}
	}
}
