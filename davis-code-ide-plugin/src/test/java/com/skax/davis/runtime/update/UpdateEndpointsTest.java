package com.skax.davis.runtime.update;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * {@link UpdateEndpoints} 단위 테스트. 순수 로직이라 OSGi/Eclipse Platform 컨텍스트 없이 실행된다.
 */
class UpdateEndpointsTest {

    @Test
    void checkUpdateJoinsApiBaseAndPathWithSlash() {
        assertEquals("http://host:8080/api/deployments/runtime/check-update",
                UpdateEndpoints.checkUpdate("http://host:8080/api"));
    }
}
