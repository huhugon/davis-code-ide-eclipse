package com.skax.davis.ui.chat.dnd;

import org.eclipse.swt.dnd.Transfer;

/**
 * Strategy interface for handling different transfer types in drag and drop operations.
 *
 * <p>This interface follows the Strategy pattern, allowing different implementations
 * for handling different types of dropped data (files, text, selections, etc.).</p>
 *
 * <p>Each handler is responsible for:</p>
 * <ul>
 *   <li>Processing the dropped data of a specific transfer type</li>
 *   <li>Validating the data</li>
 *   <li>Adding resources to the chat context</li>
 * </ul>
 *
 * @since 2.1.0
 * @see TransferHandlerFactory
 */
public interface ITransferHandler {

	/**
	 * Handle the dropped data.
	 *
	 * <p>Implementations should:</p>
	 * <ol>
	 *   <li>Validate the data type</li>
	 *   <li>Extract resources or content</li>
	 *   <li>Add to chat context</li>
	 *   <li>Log results</li>
	 * </ol>
	 *
	 * @param data the transferred data (type depends on transfer type)
	 * @return result containing added and skipped counts
	 */
	DropResult handleTransfer(Object data);

	/**
	 * Get the transfer type this handler supports.
	 *
	 * @return the transfer type (e.g., LocalSelectionTransfer, ResourceTransfer)
	 */
	Transfer getTransferType();
}
