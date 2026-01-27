package com.skax.davis.ui.chat.dnd;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.dnd.TransferData;

import com.skax.davis.ui.chat.facade.ChatResourceOperations;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Factory for creating and managing transfer handlers.
 *
 * <p>This factory maintains a registry of handlers for different transfer types
 * and provides methods to find the appropriate handler for a given transfer data type.</p>
 *
 * <p>The factory uses a {@link LinkedHashMap} to maintain registration order,
 * which determines the priority when multiple handlers might be applicable.</p>
 *
 * <p>Usage example:</p>
 * <pre>{@code
 * TransferHandlerFactory factory = new TransferHandlerFactory(chatView);
 *
 * // Get supported transfers for DropTarget
 * Transfer[] transfers = factory.getSupportedTransfers();
 *
 * // Find handler for dropped data
 * Optional<ITransferHandler> handler = factory.getHandler(event.currentDataType);
 * handler.ifPresent(h -> h.handleTransfer(event.data));
 * }</pre>
 *
 * @since 2.1.0
 * @see ITransferHandler
 */
public class TransferHandlerFactory {

	private static final Logger logger = LoggerFactory.getLogger(TransferHandlerFactory.class);

	private final Map<Transfer, ITransferHandler> handlers = new LinkedHashMap<>();

	/**
	 * Creates a new TransferHandlerFactory with default handlers.
	 *
	 * <p>Registers the following handlers in order:</p>
	 * <ol>
	 *   <li>LocalSelectionTransferHandler - for workspace selections</li>
	 *   <li>ResourceTransferHandler - for direct resource transfers</li>
	 * </ol>
	 *
	 * @param resourceOperations the resource operations interface for adding resources
	 */
	public TransferHandlerFactory(ChatResourceOperations resourceOperations) {
		registerDefaultHandlers(resourceOperations);
	}

	/**
	 * Register default transfer handlers.
	 *
	 * @param resourceOperations the resource operations interface
	 */
	private void registerDefaultHandlers(ChatResourceOperations resourceOperations) {
		// Register LocalSelectionTransfer handler (primary for Eclipse UI)
		LocalSelectionTransferHandler localSelectionHandler =
			new LocalSelectionTransferHandler(resourceOperations);
		registerHandler(localSelectionHandler);

		// Register ResourceTransfer handler (fallback)
		ResourceTransferHandler resourceHandler =
			new ResourceTransferHandler(resourceOperations);
		registerHandler(resourceHandler);

		logger.debug("Registered {} transfer handlers", handlers.size());
	}

	/**
	 * Register a transfer handler.
	 *
	 * <p>If a handler for the same transfer type already exists, it will be replaced.</p>
	 *
	 * @param handler the handler to register
	 */
	public void registerHandler(ITransferHandler handler) {
		Transfer transferType = handler.getTransferType();
		handlers.put(transferType, handler);
		logger.debug("Registered handler for transfer type: {}",
			transferType.getClass().getSimpleName());
	}

	/**
	 * Get the handler for a specific transfer data type.
	 *
	 * <p>This method iterates through registered handlers and finds the first
	 * handler whose transfer type supports the given data type.</p>
	 *
	 * @param dataType the transfer data type
	 * @return Optional containing the handler if found
	 */
	public Optional<ITransferHandler> getHandler(TransferData dataType) {
		if (dataType == null) {
			logger.warn("Null transfer data type provided");
			return Optional.empty();
		}

		return handlers.entrySet().stream()
			.filter(entry -> entry.getKey().isSupportedType(dataType))
			.map(Map.Entry::getValue)
			.findFirst()
			.or(() -> {
				logger.debug("No handler found for transfer data type: {}", dataType.type);
				return Optional.empty();
			});
	}

	/**
	 * Get all supported transfer types.
	 *
	 * <p>This method returns an array of all transfer types that have
	 * registered handlers. This array can be used to configure a DropTarget.</p>
	 *
	 * @return array of supported transfer types
	 */
	public Transfer[] getSupportedTransfers() {
		Transfer[] transfers = handlers.keySet().toArray(new Transfer[0]);
		logger.debug("Providing {} supported transfer types", transfers.length);
		return transfers;
	}

	/**
	 * Check if a specific transfer type is supported.
	 *
	 * @param transferType the transfer type to check
	 * @return true if supported
	 */
	public boolean isSupported(Transfer transferType) {
		return handlers.containsKey(transferType);
	}

	/**
	 * Get the number of registered handlers.
	 *
	 * @return the number of handlers
	 */
	public int getHandlerCount() {
		return handlers.size();
	}
}
