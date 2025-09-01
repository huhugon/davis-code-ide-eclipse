package com.skax.davis.eclipse.ui.handler;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.ui.actions.CompoundContributionItem;
import org.eclipse.ui.menus.CommandContributionItem;
import org.eclipse.ui.menus.CommandContributionItemParameter;
import org.eclipse.ui.menus.IWorkbenchContribution;
import org.eclipse.ui.services.IServiceLocator;

public class MenuBarMenuHandler extends CompoundContributionItem implements IWorkbenchContribution {
	
	private IServiceLocator serviceLocator;

	@Override
	public void initialize(IServiceLocator serviceLocator) {
		this.serviceLocator = serviceLocator;
	}

	@Override
	protected IContributionItem[] getContributionItems() {
		List<IContributionItem> items = new ArrayList();
		
		items.add(this.createCommandItem("com.skax.davis.eclipse.ui.commands.Loading",
				"Loading", (ImageDescriptor) null));
		items.add(this.createCommandItem("com.skax.davis.eclipse.ui.commands.NotSignedIn",
				"NotSignedIn", (ImageDescriptor) null));
		items.add(this.createCommandItem("com.skax.davis.eclipse.ui.commands.OK",
				"OK", (ImageDescriptor) null));
		
		return (IContributionItem[]) items.toArray(new IContributionItem[0]);
	}

	private CommandContributionItem createCommandItem(String commandId, String label, ImageDescriptor icon) {
		CommandContributionItemParameter parameter = this.createCommandContributionItemParameter(commandId, label,
				(Map) null, (String) null, icon);
		return new CommandContributionItem(parameter);
	}

	private CommandContributionItemParameter createCommandContributionItemParameter(String commandId, String label,
			Map<String, String> parameters, String tooltip, ImageDescriptor icon) {
		
		CommandContributionItemParameter parameter = new CommandContributionItemParameter(this.serviceLocator,
				(String) null, commandId, 8);
		if (icon != null) {
			parameter.icon = icon;
		} else {
			//none
		}

		if (label != null) {
			parameter.label = label;
		}

		if (tooltip != null) {
			parameter.tooltip = tooltip;
		}

		if (parameters != null && !parameters.isEmpty()) {
			parameter.parameters = parameters;
		}

		return parameter;
	}

}
