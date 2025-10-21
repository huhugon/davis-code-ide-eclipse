package com.skax.davis.ui.selection;

import java.util.LinkedHashSet;
import java.util.Set;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.jdt.core.ICompilationUnit;
import org.eclipse.jdt.core.IJavaElement;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.ISelectionListener;
import org.eclipse.ui.ISelectionService;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Eclipse 워크스페이스의 리소스 선택 상태를 추적하고 관리하는 매니저
 * Plugin 레벨에서 시작/종료되며, 다른 컴포넌트에서 현재 선택 상태에 접근할 수 있음
 */
public class ResourceSelectionManager {

    private static final Logger logger = LoggerFactory.getLogger(ResourceSelectionManager.class);
    private static ResourceSelectionManager instance;

    // 선택 상태 추적
    private IFile lastSelectedFile = null;
    private IResource currentSelectedResource = null;
    private ISelectionListener selectionListener;

    // 선택 변경 리스너들
    private Set<ResourceSelectionListener> listeners = new LinkedHashSet<>();

    private boolean isStarted = false;

    // 워크벤치 초기화 재시도 관련
    private static final int MAX_RETRY_COUNT = 10;
    private static final int RETRY_DELAY_MS = 500;
    private int retryCount = 0;

    private ResourceSelectionManager() {
        // Private constructor for singleton
    }

    public static synchronized ResourceSelectionManager getInstance() {
        if (instance == null) {
            instance = new ResourceSelectionManager();
        }
        return instance;
    }

    /**
     * 리소스 선택 추적 시작
     */
    public synchronized void start() {
        if (isStarted) {
            logger.warn("ResourceSelectionManager is already started");
            return;
        }

        logger.debug("Starting ResourceSelectionManager...");

        try {
            // Selection listener 생성
            this.selectionListener = new ISelectionListener() {
                @Override
                public void selectionChanged(org.eclipse.ui.IWorkbenchPart part, ISelection selection) {
                    handleSelectionChanged(part, selection);
                }
            };

            // Selection service에 리스너 등록
            IWorkbenchWindow activeWindow = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            if (activeWindow == null) {
                // 워크벤치가 아직 준비되지 않았으면 재시도
                if (retryCount < MAX_RETRY_COUNT) {
                    retryCount++;
                    logger.warn("No active workbench window available yet. Retrying ({}/{})...",
                              retryCount, MAX_RETRY_COUNT);

                    // Display.timerExec를 사용하여 비동기 재시도
                    Display.getDefault().timerExec(RETRY_DELAY_MS, () -> {
                        start();
                    });
                } else {
                    logger.error("Failed to start ResourceSelectionManager after {} retries. " +
                               "Workbench window not available.", MAX_RETRY_COUNT);
                    retryCount = 0; // 재시도 카운터 초기화
                }
                return;
            }

            ISelectionService selectionService = activeWindow.getSelectionService();
            if (selectionService != null) {
                selectionService.addSelectionListener(selectionListener);

                // 초기 선택 상태 확인
                ISelection currentSelection = selectionService.getSelection();
                if (currentSelection != null) {
                    handleSelectionChanged(null, currentSelection);
                }
            }

            isStarted = true;
            retryCount = 0; // 재시도 카운터 초기화
            logger.debug("ResourceSelectionManager started successfully");

        } catch (Exception e) {
            logger.error("Failed to start ResourceSelectionManager", e);
        }
    }

    /**
     * 리소스 선택 추적 중지
     */
    public synchronized void stop() {
        if (!isStarted) {
            logger.warn("ResourceSelectionManager is not started");
            return;
        }

        logger.debug("Stopping ResourceSelectionManager...");

        try {
            // Selection service에서 리스너 제거
            if (selectionListener != null) {
            	
            	IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            	if(window != null) {
            		ISelectionService selectionService = window.getSelectionService();
                    if (selectionService != null) {
                        selectionService.removeSelectionListener(selectionListener);
                    }
                    selectionListener = null;
            	}
            }

            // 상태 초기화
            lastSelectedFile = null;
            currentSelectedResource = null;
            listeners.clear();

            isStarted = false;
            logger.debug("ResourceSelectionManager stopped successfully");

        } catch (Exception e) {
            logger.error("Failed to stop ResourceSelectionManager", e);
        }
    }

    /**
     * 선택 변경 처리
     */
    private void handleSelectionChanged(org.eclipse.ui.IWorkbenchPart part, ISelection selection) {
        try {
            IResource resource = null;

            if (selection instanceof IStructuredSelection) {
                IStructuredSelection structuredSelection = (IStructuredSelection) selection;

                if (!structuredSelection.isEmpty()) {
                    Object firstElement = structuredSelection.getFirstElement();

                    // Log the actual type of the selected element for debugging
                    if (firstElement != null) {
                        logger.debug("Selection type: " + firstElement.getClass().getName());
                    }

                    // Try to adapt the element to IResource
                    if (firstElement instanceof IResource) {
                        resource = (IResource) firstElement;
                        logger.debug("Direct IResource: " + resource.getName());
                    } else if (firstElement instanceof IJavaElement) {
                        // Handle Java elements specifically
                        IJavaElement javaElement = (IJavaElement) firstElement;
                        logger.debug("Java element type: " + javaElement.getElementType() + ", name: " + javaElement.getElementName());

                        // For compilation units, get the underlying file
                        if (javaElement instanceof ICompilationUnit) {
                            resource = ((ICompilationUnit) javaElement).getResource();
                            logger.debug("Got resource from CompilationUnit: " + (resource != null ? resource.getName() : "null"));
                        } else {
                            // Try standard adaptation for other Java elements
                            resource = javaElement.getAdapter(IResource.class);
                            logger.debug("Adapted Java element to resource: " + (resource != null ? resource.getName() : "null"));
                        }
                    } else if (firstElement instanceof org.eclipse.core.runtime.IAdaptable) {
                        // Try to adapt to IResource (for other adaptable elements)
                        logger.debug("Trying to adapt " + firstElement.getClass().getName() + " to IResource");
                        resource = ((org.eclipse.core.runtime.IAdaptable) firstElement).getAdapter(IResource.class);
                        if (resource != null) {
                            logger.debug("Successfully adapted to IResource: " + resource.getName());
                        } else {
                            logger.debug("Failed to adapt to IResource");
                        }
                    }

                    if (resource != null) {
                        // Skip project selections
                        if (resource instanceof org.eclipse.core.resources.IProject) {
                            logger.debug("Project selected, skipping: " + resource.getName());
                            updateSelection(null, null);
                            return;
                        }

                        // Update selection
                        IFile selectedFile = null;
                        if (resource instanceof IFile) {
                            selectedFile = (IFile) resource;
                        }

                        updateSelection(resource, selectedFile);
                        logger.debug("Selected resource: " + resource.getName());
                    } else {
                        // Clear selection if not adaptable to resource
                        logger.debug("Selection not adaptable to IResource: " +
                                   (firstElement != null ? firstElement.getClass().getName() : "null"));
                        updateSelection(null, null);
                    }
                }
            } else {
                // Clear selection for non-structured selections
                updateSelection(null, null);
            }

        } catch (Exception e) {
            logger.error("Error handling selection change", e);
        }
    }

    /**
     * 선택 상태 업데이트 및 리스너 통지
     */
    private void updateSelection(IResource resource, IFile file) {
        boolean changed = false;

        // 현재 선택된 리소스 업데이트
        if (currentSelectedResource != resource) {
            currentSelectedResource = resource;
            changed = true;
        }

        // 현재 선택된 파일 업데이트
        if (lastSelectedFile != file) {
            lastSelectedFile = file;
            changed = true;
        }

        // 리스너들에게 변경 통지
        if (changed) {
            notifyListeners(resource, file);
        }
    }

    /**
     * 리스너들에게 선택 변경 통지
     */
    private void notifyListeners(IResource resource, IFile file) {
        for (ResourceSelectionListener listener : listeners) {
            try {
                listener.onResourceSelectionChanged(resource, file);
            } catch (Exception e) {
                logger.error("Error notifying resource selection listener", e);
            }
        }
    }

    // Getter methods for current state
    public IResource getCurrentSelectedResource() {
        return currentSelectedResource;
    }

    public IFile getLastSelectedFile() {
        return lastSelectedFile;
    }

    public boolean isStarted() {
        return isStarted;
    }

    // Listener management
    public void addListener(ResourceSelectionListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeListener(ResourceSelectionListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }
    
    public IProject getCurrentSelectedProject() {
    	if(currentSelectedResource != null) return currentSelectedResource.getProject();
    	else return null;
    }

    /**
     * 리소스 선택 변경 리스너 인터페이스
     */
    public interface ResourceSelectionListener {
        /**
         * 리소스 선택이 변경되었을 때 호출됨
         * @param resource 선택된 리소스 (null이면 선택 해제)
         * @param file 선택된 파일 (리소스가 파일이 아니거나 null이면 null)
         */
        void onResourceSelectionChanged(IResource resource, IFile file);
    }
}