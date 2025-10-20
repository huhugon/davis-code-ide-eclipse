package com.skax.davis.ui.logger;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.jface.util.PropertyChangeEvent;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.preference.DavisPreferenceConstants;
import com.skax.davis.ui.preference.DavisPreferenceUtil;

/**
 * DAVIS Code 통합 로거
 * SLF4J API 호환성을 유지하면서 Eclipse Platform 로깅을 사용합니다.
 * 모든 로그는 workspace/.metadata/.log에 기록됩니다.
 */
public class DavisLogger implements Logger, IPropertyChangeListener {
    private final ILog eclipseLog;
    private final String pluginId;
    private final String className;
    private volatile boolean debugEnabled;
    private boolean listenerRegistered = false;

    public DavisLogger(Class<?> clazz) {
        this.eclipseLog = Platform.getLog(clazz);
        this.pluginId = "com.skax.davis.ui";
        this.className = clazz.getSimpleName();

        // 초기값 설정 및 리스너 등록
        initializeDebugState();
    }

    // SLF4J 호환 메소드들

    public void debug(String message) {
        if (isDebugEnabled()) {
            eclipseLog.log(new Status(Status.INFO, pluginId, formatMessage("DEBUG", message)));
        }
    }

    public void debug(String format, Object arg) {
        if (isDebugEnabled()) {
            eclipseLog.log(new Status(Status.INFO, pluginId, formatMessage("DEBUG", format(format, arg))));
        }
    }

    public void debug(String format, Object arg1, Object arg2) {
        if (isDebugEnabled()) {
            eclipseLog.log(new Status(Status.INFO, pluginId, formatMessage("DEBUG", format(format, arg1, arg2))));
        }
    }

    public void debug(String format, Object... arguments) {
        if (isDebugEnabled()) {
            eclipseLog.log(new Status(Status.INFO, pluginId, formatMessage("DEBUG", format(format, arguments))));
        }
    }

    public void debug(String message, Throwable t) {
        if (isDebugEnabled()) {
            eclipseLog.log(new Status(Status.INFO, pluginId, formatMessage("DEBUG", message), t));
        }
    }

    public void info(String message) {
        eclipseLog.log(new Status(Status.INFO, pluginId, formatMessage("INFO", message)));
    }

    public void info(String format, Object arg) {
        eclipseLog.log(new Status(Status.INFO, pluginId, formatMessage("INFO", format(format, arg))));
    }

    public void info(String format, Object arg1, Object arg2) {
        eclipseLog.log(new Status(Status.INFO, pluginId, formatMessage("INFO", format(format, arg1, arg2))));
    }

    public void info(String format, Object... arguments) {
        eclipseLog.log(new Status(Status.INFO, pluginId, formatMessage("INFO", format(format, arguments))));
    }

    public void info(String message, Throwable t) {
        eclipseLog.log(new Status(Status.INFO, pluginId, formatMessage("INFO", message), t));
    }

    public void warn(String message) {
        eclipseLog.log(new Status(Status.WARNING, pluginId, formatMessage("WARN", message)));
    }

    public void warn(String format, Object arg) {
        eclipseLog.log(new Status(Status.WARNING, pluginId, formatMessage("WARN", format(format, arg))));
    }

    public void warn(String format, Object arg1, Object arg2) {
        eclipseLog.log(new Status(Status.WARNING, pluginId, formatMessage("WARN", format(format, arg1, arg2))));
    }

    public void warn(String format, Object... arguments) {
        eclipseLog.log(new Status(Status.WARNING, pluginId, formatMessage("WARN", format(format, arguments))));
    }

    public void warn(String message, Throwable t) {
        eclipseLog.log(new Status(Status.WARNING, pluginId, formatMessage("WARN", message), t));
    }

    public void error(String message) {
        eclipseLog.log(new Status(Status.ERROR, pluginId, formatMessage("ERROR", message)));
    }

    public void error(String format, Object arg) {
        eclipseLog.log(new Status(Status.ERROR, pluginId, formatMessage("ERROR", format(format, arg))));
    }

    public void error(String format, Object arg1, Object arg2) {
        eclipseLog.log(new Status(Status.ERROR, pluginId, formatMessage("ERROR", format(format, arg1, arg2))));
    }

    public void error(String format, Object... arguments) {
        eclipseLog.log(new Status(Status.ERROR, pluginId, formatMessage("ERROR", format(format, arguments))));
    }

    public void error(String message, Throwable t) {
        eclipseLog.log(new Status(Status.ERROR, pluginId, formatMessage("ERROR", message), t));
    }

    // 로그 레벨 체크 메소드들 (SLF4J 호환)
    public boolean isDebugEnabled() {
        return debugEnabled;
    }

    public boolean isInfoEnabled() {
        return true;
    }

    public boolean isWarnEnabled() {
        return true;
    }

    public boolean isErrorEnabled() {
        return true;
    }

    // 유틸리티 메소드들

    /**
     * Debug 상태 초기화 및 리스너 등록
     */
    private void initializeDebugState() {
        try {
            IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
            this.debugEnabled = DavisPreferenceUtil.isDebugLogEnabled();

            if (!listenerRegistered) {
                store.addPropertyChangeListener(this);
                listenerRegistered = true;
            }
        } catch (Exception e) {
            this.debugEnabled = false;
        }
    }

    @Override
    public void propertyChange(PropertyChangeEvent event) {
        if (DavisPreferenceConstants.DEBUG_LOG_ENABLED.equals(event.getProperty())) {
            Object newValue = event.getNewValue();
            if (newValue instanceof Boolean) {
                this.debugEnabled = (Boolean) newValue;
            } else if (newValue instanceof String) {
                this.debugEnabled = Boolean.parseBoolean((String) newValue);
            } else {
                // fallback: 예상치 못한 타입의 경우 PreferenceStore에서 직접 읽기
                try {
                    IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
                    this.debugEnabled = store.getBoolean(DavisPreferenceConstants.DEBUG_LOG_ENABLED);
                } catch (Exception e) {
                    this.debugEnabled = false;
                }
            }
        }
    }

    /**
     * SLF4J 스타일 {} placeholder를 실제 값으로 치환
     */
    private String format(String format, Object... args) {
    	if (args == null || args.length == 0) {
            return format;
        }

        String result = format;
        
        try {
        	for (Object arg : args) {
                if (result.contains("{}")) {
                    // Matcher.quoteReplacement로 특수 문자 이스케이프 처리
                    result = result.replaceFirst("\\{\\}",
                        java.util.regex.Matcher.quoteReplacement(String.valueOf(arg)));
                }
            }
        } catch(Exception ex) {
        	ex.printStackTrace();
        }
        
        return result;
    }

    /**
     * 로그 메시지 포맷팅 (클래스명과 로그 레벨 포함)
     */
    private String formatMessage(String level, String message) {
        return String.format("[%s] %s - %s", level, className, message);
    }

    // 정적 팩토리 메소드
    public static DavisLogger getLogger(Class<?> clazz) {
        return new DavisLogger(clazz);
    }

    public static DavisLogger getLogger(String name) {
        // 클래스명으로부터 추정하여 생성
        try {
            Class<?> clazz = Class.forName(name);
            return new DavisLogger(clazz);
        } catch (ClassNotFoundException e) {
            // 클래스를 찾을 수 없는 경우 DavisLogger 자체를 사용
            return new DavisLogger(DavisLogger.class);
        }
    }
}