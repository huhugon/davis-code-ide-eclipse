package com.skax.davis.ui.expressions;

import org.eclipse.core.expressions.PropertyTester;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.jdt.core.IJavaElement;
import org.eclipse.jdt.core.IJavaProject;

public class ResourceSelectionPropertyValidator extends PropertyTester {

    private static final String IS_SUPPORTED_RESOURCE_PROP = "isSupportedResource";

    public ResourceSelectionPropertyValidator() {
    }

    @Override
    public boolean test(Object receiver, String property, Object[] args, Object expectedValue) {
        if (IS_SUPPORTED_RESOURCE_PROP.equals(property)) {
            return isSupported(receiver);
        }
        return false;
    }

    private boolean isSupported(Object receiver) {
        if (receiver == null) {
            return false;
        }

        // Rule 1: Exclude Projects explicitly
        if (receiver instanceof IProject || receiver instanceof IJavaProject) {
            return false;
        }

        // Rule 2: Handle IJavaElement (from Package Explorer)
        if (receiver instanceof IJavaElement) {
            // We already excluded IJavaProject, other elements like packages & classes are fine.
            return true;
        }

        // Rule 3: Handle generic IResource (from Project Explorer, etc.)
        if (receiver instanceof IResource) {
            // We already excluded IProject, so this covers files and folders.
            return true;
        }
        
        // Rule 4: Handle adaptable objects
        if (receiver instanceof IAdaptable) {
            IAdaptable adaptable = (IAdaptable) receiver;
            
            // Check for Java elements first
            IJavaElement javaElement = adaptable.getAdapter(IJavaElement.class);
            if (javaElement != null) {
                if (javaElement instanceof IJavaProject) {
                    return false;
                }
                return true;
            }

            // Check for generic resources
            IResource resource = adaptable.getAdapter(IResource.class);
            if (resource != null) {
                if (resource instanceof IProject) {
                    return false;
                }
                return true;
            }
        }

        return false;
    }
}
