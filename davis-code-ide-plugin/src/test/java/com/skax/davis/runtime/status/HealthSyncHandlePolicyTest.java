package com.skax.davis.runtime.status;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.InputStream;
import java.io.OutputStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * health 동기화가 남길 프로세스 핸들 판정 (DC-3090). 소스 연결은 {@code RuntimeHealthSyncOwnershipTest} 가 확인한다.
 */
class HealthSyncHandlePolicyTest {

	private static Process process(boolean alive) {
		return new Process() {
			@Override
			public OutputStream getOutputStream() {
				return OutputStream.nullOutputStream();
			}

			@Override
			public InputStream getInputStream() {
				return InputStream.nullInputStream();
			}

			@Override
			public InputStream getErrorStream() {
				return InputStream.nullInputStream();
			}

			@Override
			public int waitFor() {
				return 0;
			}

			@Override
			public int exitValue() {
				return 0;
			}

			@Override
			public void destroy() {
			}

			@Override
			public boolean isAlive() {
				return alive;
			}
		};
	}

	@Test
	@DisplayName("이 Eclipse 가 띄운 프로세스가 살아 있으면 핸들을 그대로 둔다 — 종료 때 끌 대상으로 남는다")
	void liveLaunchedProcessKeepsItsHandle() {
		Process launched = process(true);
		assertSame(launched, HealthSyncHandlePolicy.handleAfterHealthSync(launched));
	}

	@Test
	@DisplayName("핸들의 프로세스가 이미 끝났으면 health 가 본 런타임은 다른 것이라 채택으로 본다")
	void exitedLaunchedProcessIsDropped() {
		assertNull(HealthSyncHandlePolicy.handleAfterHealthSync(process(false)));
	}

	@Test
	@DisplayName("핸들이 없으면(채택) 그대로 없다")
	void adoptedStaysAdopted() {
		assertNull(HealthSyncHandlePolicy.handleAfterHealthSync(null));
	}
}
