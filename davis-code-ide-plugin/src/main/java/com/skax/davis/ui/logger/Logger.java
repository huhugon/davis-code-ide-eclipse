package com.skax.davis.ui.logger;

/**
 * SLF4J Logger 인터페이스 대체
 * 기존 코드의 Logger 타입 호환성을 위한 인터페이스
 */
public interface Logger {

    // Debug 로그
    void debug(String message);
    void debug(String format, Object arg);
    void debug(String format, Object arg1, Object arg2);
    void debug(String format, Object... arguments);
    void debug(String message, Throwable t);

    // Info 로그
    void info(String message);
    void info(String format, Object arg);
    void info(String format, Object arg1, Object arg2);
    void info(String format, Object... arguments);
    void info(String message, Throwable t);

    // Warn 로그
    void warn(String message);
    void warn(String format, Object arg);
    void warn(String format, Object arg1, Object arg2);
    void warn(String format, Object... arguments);
    void warn(String message, Throwable t);

    // Error 로그
    void error(String message);
    void error(String format, Object arg);
    void error(String format, Object arg1, Object arg2);
    void error(String format, Object... arguments);
    void error(String message, Throwable t);

    // 로그 레벨 체크
    boolean isDebugEnabled();
    boolean isInfoEnabled();
    boolean isWarnEnabled();
    boolean isErrorEnabled();
}