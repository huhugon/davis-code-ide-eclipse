package com.skax.davis.preference;

import java.util.HashMap;
import java.util.Map;
import java.util.List;

import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.IMenuListener;
import org.eclipse.jface.action.IMenuManager;
import org.eclipse.jface.action.MenuManager;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.jface.viewers.ArrayContentProvider;
import org.eclipse.jface.viewers.ColumnLabelProvider;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.TableViewer;
import org.eclipse.jface.viewers.TableViewerColumn;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.FocusAdapter;
import org.eclipse.swt.events.FocusEvent;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.mcp.IChatService;
import com.skax.davis.mcp.IMcpServer;
import com.skax.davis.mcp.ITool;

/**
 * MCP Server Management PreferencePage
 * Provides UI for configuring and managing MCP servers in JSON format.
 */
public class McpPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {

	private StyledText jsonText;
	private TableViewer tableViewer;
	private Button validateButton;
	private Button generateDefaultButton;
	private Button registerButton;
	private Label validationLabel;
	private Map<String, McpServerInfo> mcpServers = new HashMap<String, McpServerInfo>();

	/**
	 * MCP Preference Page Constructor
	 * Initializes default settings and MCP server information.
	 */
	public McpPreferencePage() {
		setPreferenceStore(DavisCodeUI.getDefault().getPreferenceStore());
		setDescription("MCP Server Management");

		// Debug MCP server information on initialization
		debugMcpServerInfo();
	}

	/**
	 * Debug method to print MCP server information
	 * Prints registered MCP server details to console.
	 */
	private void debugMcpServerInfo() {
		try {
			// Get chat service and MCP server information
			IChatService chatService = createChatService();

			// Retrieve MCP server list
			System.out.println("[MCP-PREF-PAGE] Starting MCP server list retrieval...");
			List<IMcpServer> mcpServerList = chatService.getMcpServers();
			System.out.println("[MCP-PREF-PAGE] Retrieved MCP server count: " +
							  (mcpServerList != null ? mcpServerList.size() : 0));

			if (mcpServerList != null && !mcpServerList.isEmpty()) {
				// Print each MCP server information
				for (int serverIndex = 0; serverIndex < mcpServerList.size(); serverIndex++) {
					IMcpServer server = mcpServerList.get(serverIndex);

					System.out.println("\n[MCP-PREF-PAGE] ===== MCP Server [" + (serverIndex + 1) + "/" +
									  mcpServerList.size() + "] Details =====");

					// Print basic server information
					printServerBasicInfo(server);

					// Print server tools information
					printServerToolsInfo(server);
				}
			} else {
				System.out.println("[MCP-PREF-PAGE] No registered MCP servers found.");
			}
		} catch (Exception e) {
			System.err.println("[MCP-PREF-PAGE] Error retrieving MCP server information: " + e.getMessage());
			e.printStackTrace();
		}
	}

	/**
	 * Print basic server information
	 *
	 * @param server MCP server object to print
	 */
	private void printServerBasicInfo(IMcpServer server) {
		System.out.println("[MCP-PREF-PAGE] Server ID: " +
						  (server.getServerId() != null ? server.getServerId() : "null"));
		System.out.println("[MCP-PREF-PAGE] Server Name: " +
						  (server.getServerName() != null ? server.getServerName() : "null"));
		System.out.println("[MCP-PREF-PAGE] Server Description: " +
						  (server.getDescription() != null ? server.getDescription() : "null"));
		System.out.println("[MCP-PREF-PAGE] Server URL: " +
						  (server.getServerUrl() != null ? server.getServerUrl() : "null"));
		System.out.println("[MCP-PREF-PAGE] Server Enabled: " + server.isEnabled());
		System.out.println("[MCP-PREF-PAGE] Server Connected: " + server.isConnected());
	}

	/**
	 * Print server tools information
	 *
	 * @param server MCP server object containing tools
	 */
	private void printServerToolsInfo(IMcpServer server) {
		System.out.println("[MCP-PREF-PAGE] Starting server tools retrieval...");
		List<ITool> tools = server.getTools();
		System.out.println("[MCP-PREF-PAGE] Server '" + server.getServerName() + "' tool count: " +
						  (tools != null ? tools.size() : 0));

		if (tools != null && !tools.isEmpty()) {
			// Print each tool information
			for (int toolIndex = 0; toolIndex < tools.size(); toolIndex++) {
				ITool tool = tools.get(toolIndex);
				printToolDetailInfo(tool, toolIndex + 1, tools.size());
			}
		} else {
			System.out.println("[MCP-PREF-PAGE] Server '" + server.getServerName() + "' has no registered tools.");
		}
	}

	/**
	 * Print detailed tool information
	 *
	 * @param tool Tool object to print
	 * @param toolIndex Tool index number
	 * @param totalSize Total number of tools
	 */
	private void printToolDetailInfo(ITool tool, int toolIndex, int totalSize) {
		System.out.println("\n[MCP-PREF-PAGE] ----- Tool [" + toolIndex + "/" +
						  totalSize + "] Details -----");
		System.out.println("[MCP-PREF-PAGE]   Tool Name: " +
						  (tool.getName() != null ? tool.getName() : "null"));
		System.out.println("[MCP-PREF-PAGE]   Tool Description: " +
						  (tool.getDescription() != null ? tool.getDescription() : "null"));
		System.out.println("[MCP-PREF-PAGE]   Tool Version: " +
						  (tool.getVersion() != null ? tool.getVersion() : "null"));
		System.out.println("[MCP-PREF-PAGE]   Tool Category: " +
						  (tool.getCategory() != null ? tool.getCategory() : "null"));
		System.out.println("[MCP-PREF-PAGE]   Tool Enabled: " + tool.isEnabled());
		System.out.println("[MCP-PREF-PAGE]   Tool Safe: " + tool.isSafe());

		// Print tool permissions
		printToolPermissions(tool);

		// Print tool input schema
		printToolInputSchema(tool);

		// Print tool metadata
		printToolMetadata(tool);
	}

	/**
	 * Print tool permissions
	 *
	 * @param tool Tool containing permissions
	 */
	private void printToolPermissions(ITool tool) {
		try {
			List<String> permissions = tool.getPermissions();
			System.out.println("[MCP-PREF-PAGE]   Tool Permissions: " +
							  (permissions != null ? permissions.toString() : "null"));
		} catch (Exception e) {
			System.err.println("[MCP-PREF-PAGE]   Error retrieving permissions: " + e.getMessage());
		}
	}

	/**
	 * Print tool input schema information
	 *
	 * @param tool Tool containing schema
	 */
	private void printToolInputSchema(ITool tool) {
		try {
			Map<String, Object> schema = tool.getInputSchema();
			if (schema != null) {
				System.out.println("[MCP-PREF-PAGE]   Input Schema Type: " +
								  schema.get("type"));

				Object properties = schema.get("properties");
				if (properties instanceof Map) {
					int paramCount = ((Map<?, ?>) properties).size();
					System.out.println("[MCP-PREF-PAGE]   Parameter Count: " + paramCount);
				}
			} else {
				System.out.println("[MCP-PREF-PAGE]   Input Schema: null");
			}
		} catch (Exception e) {
			System.err.println("[MCP-PREF-PAGE]   Error retrieving schema: " + e.getMessage());
		}
	}

	/**
	 * Print tool metadata information
	 *
	 * @param tool Tool containing metadata
	 */
	private void printToolMetadata(ITool tool) {
		try {
			Map<String, Object> metadata = tool.getMetadata();
			if (metadata != null && !metadata.isEmpty()) {
				System.out.println("[MCP-PREF-PAGE]   Metadata Key Count: " + metadata.size());
				System.out.println("[MCP-PREF-PAGE]   Metadata Keys: " + metadata.keySet());
			} else {
				System.out.println("[MCP-PREF-PAGE]   Metadata: Empty");
			}
		} catch (Exception e) {
			System.err.println("[MCP-PREF-PAGE]   Error retrieving metadata: " + e.getMessage());
		}
	}

	/**
	 * Create UI controls
	 * Creates JSON input area, buttons, and server list table.
	 */
	@Override
	protected Control createContents(Composite parent) {
		Composite composite = new Composite(parent, SWT.NONE);
		composite.setLayout(new GridLayout(1, false));
		composite.setLayoutData(new GridData(GridData.FILL_BOTH));

		// Create MCP configuration group
		createMcpConfigurationGroup(composite);

		// Create server list table group
		createServerListGroup(composite);

		// Load initial preferences
		loadPreferences();

		return composite;
	}

	/**
	 * Create MCP configuration input group
	 * Creates JSON text editor and validation buttons.
	 *
	 * @param parent Parent composite
	 */
	private void createMcpConfigurationGroup(Composite parent) {
		Group mcpGroup = new Group(parent, SWT.NONE);
	    mcpGroup.setText("MCP Configuration");
	    mcpGroup.setLayout(new GridLayout(1, false));
	    mcpGroup.setLayoutData(new GridData(GridData.FILL_BOTH));

	    // JSON input text area (using StyledText)
	    jsonText = new StyledText(mcpGroup, SWT.MULTI | SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL);
	    GridData jsonGridData = new GridData(GridData.FILL_BOTH);
	    jsonGridData.heightHint = 200;
	    jsonText.setLayoutData(jsonGridData);

	    // Auto-validate on focus lost
	    jsonText.addFocusListener(new FocusAdapter() {
	        @Override
	        public void focusLost(FocusEvent e) {
	            validateAndParseJson();
	        }
	    });

	    // Create validation and button area
	    createValidationAndButtonArea(mcpGroup);
	}

	/**
	 * Create validation message and button area
	 *
	 * @param parent Parent group
	 */
	private void createValidationAndButtonArea(Group parent) {
		Composite validationComposite = new Composite(parent, SWT.NONE);
		validationComposite.setLayout(new GridLayout(4, false));
		validationComposite.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

		// Validation message label
		validationLabel = new Label(validationComposite, SWT.NONE);
		validationLabel.setText("");
		validationLabel.setForeground(parent.getDisplay().getSystemColor(SWT.COLOR_RED));
		validationLabel.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

		// Validate button
		validateButton = new Button(validationComposite, SWT.PUSH);
		validateButton.setText("Verify");
		validateButton.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				validateAndParseJson();
			}
		});

		// Generate default button
		generateDefaultButton = new Button(validationComposite, SWT.PUSH);
		generateDefaultButton.setText("Generate Default");
		generateDefaultButton.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				generateDefaultConfiguration();
			}
		});

		// Register button
		registerButton = new Button(validationComposite, SWT.PUSH);
		registerButton.setText("Register");
		registerButton.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				registerMcpServers();
			}
		});
	}

	/**
	 * Create registered server list group
	 *
	 * @param parent Parent composite
	 */
	private void createServerListGroup(Composite parent) {
	    Group tableGroup = new Group(parent, SWT.NONE);
	    tableGroup.setText("Registered MCP Servers");
	    tableGroup.setLayout(new GridLayout(1, false));
	    tableGroup.setLayoutData(new GridData(GridData.FILL_BOTH));

	    // Create table viewer
	    tableViewer = new TableViewer(tableGroup, SWT.BORDER | SWT.FULL_SELECTION);
	    Table table = tableViewer.getTable();
	    table.setHeaderVisible(true);
	    table.setLinesVisible(true);
	    table.setLayoutData(new GridData(GridData.FILL_BOTH));

	    // Create table columns
	    createColumns();

	    // Set content provider
	    tableViewer.setContentProvider(ArrayContentProvider.getInstance());

	    // Create context menu
	    createContextMenu();
	}

	/**
	 * Create table context menu
	 * Creates right-click menu for server management.
	 */
	private void createContextMenu() {
	    MenuManager menuManager = new MenuManager();

	    // Delete server action
	    Action deleteAction = new Action("Delete Server") {
	        @Override
	        public void run() {
	            deleteSelectedServer();
	        }
	    };

	    // Add action to menu
	    menuManager.add(deleteAction);

	    // Set context menu to table
	    Menu contextMenu = menuManager.createContextMenu(tableViewer.getTable());
	    tableViewer.getTable().setMenu(contextMenu);

	    // Enable/disable menu based on selection
	    menuManager.addMenuListener(new IMenuListener() {
	        public void menuAboutToShow(IMenuManager manager) {
	            IStructuredSelection selection = (IStructuredSelection) tableViewer.getSelection();
	            deleteAction.setEnabled(!selection.isEmpty());
	        }
	    });
	}

	/**
	 * Delete selected server
	 * Removes selected MCP server from system after confirmation.
	 */
	private void deleteSelectedServer() {
	    IStructuredSelection selection = (IStructuredSelection) tableViewer.getSelection();

	    if (selection.isEmpty()) {
	        MessageDialog.openWarning(getShell(), "Delete Server", "Please select a server to delete.");
	        return;
	    }

	    Object selectedElement = selection.getFirstElement();
	    if (!(selectedElement instanceof RegisteredServerInfo)) {
	        MessageDialog.openWarning(getShell(), "Delete Server", "Invalid server item selected.");
	        return;
	    }

	    RegisteredServerInfo serverInfo = (RegisteredServerInfo) selectedElement;
	    String serverName = serverInfo.getServerName();
	    String serverId = serverInfo.getServerId();

	    // Confirmation dialog
	    boolean confirmed = MessageDialog.openConfirm(getShell(), "Confirm Server Deletion",
	        "Delete server '" + serverName + "'?\n" +
	        "This action cannot be undone.");

	    if (!confirmed) {
	        return;
	    }

	    try {
	        // Delete server via chat service
	        IChatService chatService = createChatService();
	        boolean success = chatService.unregisterMcpServer(serverId);

	        if (success) {
	            // Refresh table after successful deletion
	            refreshRegisteredServerList(chatService);
	            MessageDialog.openInformation(getShell(), "Delete Complete",
	                "Server '" + serverName + "' has been successfully deleted.");

	            System.out.println("[MCP-PREF-PAGE] MCP server deleted: " + serverName + " (ID: " + serverId + ")");
	        } else {
	            MessageDialog.openError(getShell(), "Delete Failed",
	                "Failed to delete server '" + serverName + "'.");
	            System.err.println("[MCP-PREF-PAGE] MCP server deletion failed: " + serverName + " (ID: " + serverId + ")");
	        }

	    } catch (Exception e) {
	        System.err.println("[MCP-PREF-PAGE] Error during MCP server deletion: " + e.getMessage());
	        e.printStackTrace();
	        MessageDialog.openError(getShell(), "Delete Error",
	            "An error occurred during deletion: " + e.getMessage());
	    }
	}

	/**
	 * Generate default MCP configuration
	 * Creates a default JSON configuration for users to modify.
	 */
	private void generateDefaultConfiguration() {
		IPreferenceStore store = getPreferenceStore();
		String defaultConfig = store.getDefaultString(McpPreferenceConstants.MCP_SERVERS_CONFIG);

		if (defaultConfig == null || defaultConfig.trim().isEmpty()) {
			// Create default JSON configuration
			defaultConfig = "{\n"
					+ "  \"mcpServers\": {\n"
					+ "    \"DAVIS-C\": {\n"
					+ "      \"url\": \"http://localhost:8080\",\n"
					+ "      \"enabled\": true,\n"
					+ "      \"description\": \"DAVIS-C MCP Server\"\n"
					+ "    }\n"
					+ "  }\n"
					+ "}";
		}

		jsonText.setText(defaultConfig);
		validateAndParseJson();
	}

	/**
	 * Register MCP servers
	 * Parses JSON configuration and registers MCP servers in the system.
	 */
	private void registerMcpServers() {
		// Validate JSON before registration
		validateAndParseJson();

		try {
			// Register MCP servers via chat service
			IChatService chatService = createChatService();

			String serverJsonText = jsonText.getText();

			// Save preferences
			IPreferenceStore store = getPreferenceStore();
			store.setValue(McpPreferenceConstants.MCP_SERVERS_CONFIG, jsonText.getText());

			chatService.registerMcpServersByJsonText(serverJsonText);

			// Refresh registered MCP server list
			refreshRegisteredServerList(chatService);

			MessageDialog.openInformation(getShell(), "Registration Complete",
				"MCP servers have been successfully registered.");

		} catch (Exception e) {
			System.err.println("[MCP-PREF-PAGE] Error during MCP server registration: " + e.getMessage());
			e.printStackTrace();
			MessageDialog.openError(getShell(), "Registration Failed",
				"An error occurred during MCP server registration: " + e.getMessage());
		}
	}

	/**
	 * Refresh registered server list
	 *
	 * @param chatService Chat service instance
	 */
	private void refreshRegisteredServerList(IChatService chatService) {
		try {
			// Retrieve currently registered MCP servers
			List<IMcpServer> registeredServers = chatService.getMcpServers();

			// Create server info objects for table display
			Map<String, RegisteredServerInfo> serverInfoMap = new HashMap<String, RegisteredServerInfo>();

			if (registeredServers != null) {
				for (IMcpServer server : registeredServers) {
					RegisteredServerInfo serverInfo = new RegisteredServerInfo();
					serverInfo.setServerName(server.getServerId());
					serverInfo.setServerId(server.getServerId());
					serverInfo.setServerUrl(server.getServerUrl());
					serverInfo.setEnabled(server.isEnabled());
					serverInfo.setConnected(server.isConnected());
					serverInfo.setDescription(server.getDescription());

					// Tool count
					List<ITool> tools = server.getTools();
					serverInfo.setToolCount(tools != null ? tools.size() : 0);

					serverInfoMap.put(server.getServerId(), serverInfo);
				}
			}

			// Update table viewer
			tableViewer.setInput(serverInfoMap.values().toArray());
			tableViewer.refresh();

		} catch (Exception e) {
			System.err.println("[MCP-PREF-PAGE] Error refreshing server list: " + e.getMessage());
		}
	}

	/**
	 * Create table columns
	 * Creates columns for server name, URL, status information.
	 */
	private void createColumns() {
		// Server name column
		TableViewerColumn nameColumn = new TableViewerColumn(tableViewer, SWT.NONE);
		nameColumn.getColumn().setText("Server Name");
		nameColumn.getColumn().setWidth(200);
		nameColumn.setLabelProvider(new ColumnLabelProvider() {
			@Override
			public String getText(Object element) {
				if (element instanceof RegisteredServerInfo) {
					return ((RegisteredServerInfo) element).getServerName();
				}
				return ((McpServerInfo) element).getName();
			}
		});

		// Server URL column
		TableViewerColumn urlColumn = new TableViewerColumn(tableViewer, SWT.NONE);
		urlColumn.getColumn().setText("Server URL");
		urlColumn.getColumn().setWidth(250);
		urlColumn.setLabelProvider(new ColumnLabelProvider() {
			@Override
			public String getText(Object element) {
				if (element instanceof RegisteredServerInfo) {
					return ((RegisteredServerInfo) element).getServerUrl();
				}
				return "";
			}
		});

		// Enabled status column
		TableViewerColumn enabledColumn = new TableViewerColumn(tableViewer, SWT.NONE);
		enabledColumn.getColumn().setText("Enabled");
		enabledColumn.getColumn().setWidth(80);
		enabledColumn.setLabelProvider(new ColumnLabelProvider() {
			@Override
			public String getText(Object element) {
				if (element instanceof RegisteredServerInfo) {
					return ((RegisteredServerInfo) element).isEnabled() ? "Yes" : "No";
				}
				return "";
			}
		});

		// Connection status column
		TableViewerColumn connectedColumn = new TableViewerColumn(tableViewer, SWT.NONE);
		connectedColumn.getColumn().setText("Connected");
		connectedColumn.getColumn().setWidth(80);
		connectedColumn.setLabelProvider(new ColumnLabelProvider() {
			@Override
			public String getText(Object element) {
				if (element instanceof RegisteredServerInfo) {
					return ((RegisteredServerInfo) element).isConnected() ? "Connected" : "Disconnected";
				}
				return "";
			}
		});

		// Tool count column
		TableViewerColumn toolCountColumn = new TableViewerColumn(tableViewer, SWT.NONE);
		toolCountColumn.getColumn().setText("Tools");
		toolCountColumn.getColumn().setWidth(70);
		toolCountColumn.setLabelProvider(new ColumnLabelProvider() {
			@Override
			public String getText(Object element) {
				if (element instanceof RegisteredServerInfo) {
					return String.valueOf(((RegisteredServerInfo) element).getToolCount());
				}
				return "";
			}
		});
	}

	/**
	 * Validate and parse JSON
	 * Validates user input JSON and displays validation result.
	 */
	private void validateAndParseJson() {
		String jsonContent = jsonText.getText().trim();
		if (jsonContent.isEmpty()) {
			validationLabel.setText("JSON is empty.");
			validationLabel.setVisible(true);
			mcpServers.clear();
			tableViewer.setInput(mcpServers.values().toArray());
			return;
		}

		try {
			JsonParser parser = new JsonParser();
			JsonElement element = parser.parse(jsonContent);

			if (!element.isJsonObject()) {
				validationLabel.setText("Invalid JSON format.");
				validationLabel.setVisible(true);
				return;
			}

			JsonObject jsonObject = element.getAsJsonObject();
			if (!jsonObject.has("mcpServers")) {
				validationLabel.setText("mcpServers root object required.");
				validationLabel.setVisible(true);
				return;
			}

			// Parse JSON successfully
			JsonObject mcpServersObj = jsonObject.getAsJsonObject("mcpServers");
			mcpServers.clear();

			for (Map.Entry<String, JsonElement> entry : mcpServersObj.entrySet()) {
				String serverName = entry.getKey();
				JsonObject serverConfig = entry.getValue().getAsJsonObject();

				McpServerInfo serverInfo = new McpServerInfo();
				serverInfo.setName(serverName);
				serverInfo.setInfoBody(serverConfig);

				mcpServers.put(serverName, serverInfo);
			}

			// Success message
			validationLabel.setText("JSON validation successful");
			validationLabel.setForeground(validationLabel.getParent().getDisplay().getSystemColor(SWT.COLOR_DARK_GREEN));
			validationLabel.setVisible(true);

		} catch (JsonSyntaxException e) {
			validationLabel.setText("JSON syntax error: " + e.getMessage());
			validationLabel.setForeground(validationLabel.getParent().getDisplay().getSystemColor(SWT.COLOR_RED));
			validationLabel.setVisible(true);
			mcpServers.clear();
			tableViewer.setInput(mcpServers.values().toArray());
		} catch (Exception e) {
			validationLabel.setText("Error occurred: " + e.getMessage());
			validationLabel.setForeground(validationLabel.getParent().getDisplay().getSystemColor(SWT.COLOR_RED));
			validationLabel.setVisible(true);
			mcpServers.clear();
			tableViewer.setInput(mcpServers.values().toArray());
		}
	}

	/**
	 * Load saved preferences
	 * Loads previously saved MCP configuration from preferences.
	 */
	private void loadPreferences() {
		IPreferenceStore store = getPreferenceStore();
		String mcpConfig = store.getString(McpPreferenceConstants.MCP_SERVERS_CONFIG);
		if (mcpConfig != null && !mcpConfig.isEmpty()) {
			jsonText.setText(mcpConfig);
			validateAndParseJson();
		}

		// Load currently registered servers
		try {
			IChatService chatService = createChatService();
			refreshRegisteredServerList(chatService);
		} catch (Exception e) {
			System.err.println("[MCP-PREF-PAGE] Error loading registered servers: " + e.getMessage());
		}
	}

	/**
	 * Create chat service instance
	 * This method should be implemented to return actual chat service
	 */
	private IChatService createChatService() {
		// TODO: Implement actual chat service creation
		// For now, return a dummy implementation
		return new DummyChatService();
	}

	/**
	 * OK button clicked
	 * Validates and saves preferences.
	 */
	@Override
	public boolean performOk() {
		validateAndParseJson();
		if (validationLabel.isVisible() && validationLabel.getText().contains("error")) {
			MessageDialog.openError(getShell(), "Save Error", "JSON configuration has errors.");
			return false;
		}

		IPreferenceStore store = getPreferenceStore();
		store.setValue(McpPreferenceConstants.MCP_SERVERS_CONFIG, jsonText.getText());
		return super.performOk();
	}

	/**
	 * Restore defaults
	 * Restores default settings.
	 */
	@Override
	protected void performDefaults() {
		IPreferenceStore store = getPreferenceStore();
		String defaultConfig = store.getDefaultString(McpPreferenceConstants.MCP_SERVERS_CONFIG);
		jsonText.setText(defaultConfig);
		validateAndParseJson();
		super.performDefaults();
	}

	/**
	 * Initialize workbench
	 */
	public void init(IWorkbench workbench) {
		// Workbench initialization if needed
	}

	/**
	 * Inner class for MCP server information parsed from JSON
	 */
	public static class McpServerInfo {
		private String name;
		private JsonObject infoBody;

		public String getName() {
			return name;
		}

		public void setName(String name) {
			this.name = name;
		}

		public JsonObject getInfoBody() {
			return infoBody;
		}

		public void setInfoBody(JsonObject infoBody) {
			this.infoBody = infoBody;
		}
	}

	/**
	 * Inner class for registered MCP server information
	 */
	public static class RegisteredServerInfo {
		private String serverName;
		private String serverId;
		private String serverUrl;
		private String description;
		private boolean enabled;
		private boolean connected;
		private int toolCount;

		public String getServerName() {
			return serverName;
		}

		public void setServerName(String serverName) {
			this.serverName = serverName;
		}

		public String getServerId() {
			return serverId;
		}

		public void setServerId(String serverId) {
			this.serverId = serverId;
		}

		public String getServerUrl() {
			return serverUrl;
		}

		public void setServerUrl(String serverUrl) {
			this.serverUrl = serverUrl;
		}

		public String getDescription() {
			return description;
		}

		public void setDescription(String description) {
			this.description = description;
		}

		public boolean isEnabled() {
			return enabled;
		}

		public void setEnabled(boolean enabled) {
			this.enabled = enabled;
		}

		public boolean isConnected() {
			return connected;
		}

		public void setConnected(boolean connected) {
			this.connected = connected;
		}

		public int getToolCount() {
			return toolCount;
		}

		public void setToolCount(int toolCount) {
			this.toolCount = toolCount;
		}
	}

	/**
	 * Dummy implementation of IChatService for testing
	 * TODO: Replace with actual implementation
	 */
	private static class DummyChatService implements IChatService {
		private static List<IMcpServer> dummyServers = new java.util.ArrayList<>();

		@Override
		public List<IMcpServer> getMcpServers() {
			return dummyServers;
		}

		@Override
		public void registerMcpServersByJsonText(String jsonText) {
			// TODO: Implement actual registration logic
			System.out.println("[DUMMY] Registering MCP servers from JSON");
		}

		@Override
		public boolean unregisterMcpServer(String serverId) {
			// TODO: Implement actual unregistration logic
			System.out.println("[DUMMY] Unregistering MCP server: " + serverId);
			return true;
		}
	}
}