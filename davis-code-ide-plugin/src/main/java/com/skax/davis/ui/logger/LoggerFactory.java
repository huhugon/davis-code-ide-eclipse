package com.skax.davis.ui.logger;

/**
 * SLF4J LoggerFactory 대체 클래스
 * 기존 코드 수정 최소화를 위해 동일한 API 제공
 */
public class LoggerFactory {

    /**
     * SLF4J LoggerFactory.getLogger(Class) 호환 메소드
     * @param clazz 로거를 생성할 클래스
     * @return DavisLogger 인스턴스
     */
    public static DavisLogger getLogger(Class<?> clazz) {
        return new DavisLogger(clazz);
    }

    /**
     * SLF4J LoggerFactory.getLogger(String) 호환 메소드
     * @param name 로거 이름 (보통 클래스명)
     * @return DavisLogger 인스턴스
     */
    public static DavisLogger getLogger(String name) {
        return DavisLogger.getLogger(name);
    }
}