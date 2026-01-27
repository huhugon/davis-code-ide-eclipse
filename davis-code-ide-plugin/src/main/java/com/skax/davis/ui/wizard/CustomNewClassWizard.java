package com.skax.davis.ui.wizard;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jdt.core.ICompilationUnit;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.IPackageFragment;
import org.eclipse.jdt.core.IPackageFragmentRoot;
import org.eclipse.jdt.core.IType;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.JavaModelException;
import org.eclipse.jdt.ui.wizards.NewClassWizardPage;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.wizard.Wizard;
import org.eclipse.ui.IWorkbench;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Custom New Class Wizard for creating Java classes with AI-generated content.
 * <p>
 * This wizard extends the standard Eclipse New Class Wizard to automatically
 * populate the newly created class with AI-generated code content. It extracts
 * class name and package information from the generated code and pre-fills
 * the wizard page accordingly.
 * </p>
 *
 * @since 1.0
 */
public class CustomNewClassWizard extends Wizard {
	private static final Logger logger = LoggerFactory.getLogger(CustomNewClassWizard.class);

	private final ChatContentView chatView;
	private final String codeContent;
	private final String charset;
	private final String initialClassName;
	private final String initialPackageName;

	private NewClassWizardPage page;
	private IStructuredSelection selection;
	private IFile createdFile;

	/**
	 * Creates a new Custom New Class Wizard.
	 *
	 * @param codeContent the AI-generated Java code content
	 * @param charset the character encoding for the file
	 * @param className the initial class name extracted from the code
	 * @param packageName the initial package name extracted from the code
	 * @param chatView the ChatView instance to access helper methods
	 */
	public CustomNewClassWizard(String codeContent, String charset,
	                            String className, String packageName, ChatContentView chatView) {
		this.codeContent = codeContent;
		this.charset = charset;
		this.initialClassName = className;
		this.initialPackageName = packageName;
		this.chatView = chatView;

		setWindowTitle("New Java Class");
		setNeedsProgressMonitor(true);
	}

	/**
	 * Initializes the wizard with the workbench and current selection.
	 *
	 * @param workbench the current workbench
	 * @param selection the current structured selection
	 */
	public void init(IWorkbench workbench, IStructuredSelection selection) {
		this.selection = selection;
	}

	@Override
	public void addPages() {
		page = new NewClassWizardPage();
		page.init(selection);

		// 초기 클래스명 설정
		if (initialClassName != null && !initialClassName.isEmpty()) {
			page.setTypeName(initialClassName, true);
		}

		// Package 설정 (가능한 경우)
		if (initialPackageName != null && !initialPackageName.isEmpty()) {
			try {
				// Selection에서 Java project 찾기
				IJavaProject javaProject = getJavaProjectFromSelection();
				if (javaProject != null && javaProject.exists()) {
					// Source folder 찾기
					IPackageFragmentRoot sourceRoot = getSourceFolderFromSelection(javaProject);
					if (sourceRoot != null) {
						page.setPackageFragmentRoot(sourceRoot, true);

						// Package fragment 설정
						IPackageFragment pkg = sourceRoot.getPackageFragment(initialPackageName);
						page.setPackageFragment(pkg, true);
					}
				}
			} catch (Exception e) {
				logger.debug("Could not set initial package: {}", e.getMessage());
			}
		}

		addPage(page);
	}

	@Override
	public boolean performFinish() {
		try {
			// CompilationUnit 생성
			page.createType(new NullProgressMonitor());

			// 생성된 Type 가져오기
			IType createdType = page.getCreatedType();

			if (createdType != null) {
				ICompilationUnit cu = createdType.getCompilationUnit();

				// AI 생성 코드로 내용 교체
				replaceGeneratedContent(cu);

				// IFile 가져오기
				createdFile = (IFile) cu.getResource();
				if (createdFile != null) {
					createdFile.refreshLocal(IResource.DEPTH_ZERO, new NullProgressMonitor());
				}

				logger.debug("Java class created: {}", createdFile != null ? createdFile.getFullPath() : "null");
				return true;
			}

		} catch (CoreException e) {
			logger.error("Failed to create Java class", e);
			MessageDialog.openError(
				getShell(),
				"Create Class Failed",
				"Could not create Java class: " + e.getMessage()
			);
		} catch (InterruptedException e) {
			logger.error("Java class creation was interrupted", e);
			Thread.currentThread().interrupt();
		}

		return false;
	}

	/**
	 * Replace generated stub with AI-generated code
	 */
	private void replaceGeneratedContent(ICompilationUnit cu) {
		try {
			// AI 생성 코드로 전체 교체
			cu.getBuffer().setContents(codeContent);

			// Save
			cu.save(new NullProgressMonitor(), false);

			logger.debug("Replaced compilation unit content with AI-generated code");

		} catch (JavaModelException e) {
			logger.error("Failed to replace content", e);
		}
	}

	/**
	 * Gets the file that was created by this wizard.
	 *
	 * @return the created IFile, or null if no file was created
	 */
	public IFile getCreatedFile() {
		return createdFile;
	}

	/**
	 * Get Java project from selection
	 */
	private IJavaProject getJavaProjectFromSelection() {
		if (selection == null || selection.isEmpty()) {
			return null;
		}

		Object firstElement = selection.getFirstElement();

		// IResource에서 project 추출
		if (firstElement instanceof IResource) {
			IProject project = ((IResource) firstElement).getProject();
			return JavaCore.create(project);
		}

		// IJavaProject 직접 반환
		if (firstElement instanceof IJavaProject) {
			return (IJavaProject) firstElement;
		}

		return null;
	}

	/**
	 * Get source folder from selection or project
	 */
	private IPackageFragmentRoot getSourceFolderFromSelection(IJavaProject javaProject) {
		try {
			// Selection에서 먼저 찾기
			if (selection != null && !selection.isEmpty()) {
				Object firstElement = selection.getFirstElement();
				if (firstElement instanceof IPackageFragmentRoot) {
					IPackageFragmentRoot root = (IPackageFragmentRoot) firstElement;
					if (root.getKind() == IPackageFragmentRoot.K_SOURCE) {
						return root;
					}
				}
			}

			// 프로젝트의 첫 번째 source folder 반환
			IPackageFragmentRoot[] roots = javaProject.getPackageFragmentRoots();
			for (IPackageFragmentRoot root : roots) {
				if (root.getKind() == IPackageFragmentRoot.K_SOURCE) {
					return root;
				}
			}
		} catch (JavaModelException e) {
			logger.debug("Could not get source folder: {}", e.getMessage());
		}

		return null;
	}
}
