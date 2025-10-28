package com.skax.davis.ui.chat.dnd;

/**
 * Result of a drop operation.
 *
 * <p>This class encapsulates the outcome of processing dropped data,
 * tracking how many items were successfully added and how many were skipped.</p>
 *
 * <p>This is an immutable value object.</p>
 *
 * @since 2.1.0
 */
public final class DropResult {

	private final int addedCount;
	private final int skippedCount;

	/**
	 * Creates a new DropResult.
	 *
	 * @param addedCount number of resources successfully added
	 * @param skippedCount number of resources skipped (duplicates or unsupported)
	 */
	public DropResult(int addedCount, int skippedCount) {
		this.addedCount = addedCount;
		this.skippedCount = skippedCount;
	}

	/**
	 * Gets the number of items added.
	 *
	 * @return the added count
	 */
	public int addedCount() {
		return addedCount;
	}

	/**
	 * Gets the number of items skipped.
	 *
	 * @return the skipped count
	 */
	public int skippedCount() {
		return skippedCount;
	}

	/**
	 * Create a result with no items processed.
	 *
	 * @return empty result
	 */
	public static DropResult empty() {
		return new DropResult(0, 0);
	}

	/**
	 * Create a result with one item added.
	 *
	 * @return result with one added item
	 */
	public static DropResult added() {
		return new DropResult(1, 0);
	}

	/**
	 * Create a result with one item skipped.
	 *
	 * @return result with one skipped item
	 */
	public static DropResult skipped() {
		return new DropResult(0, 1);
	}

	/**
	 * Combine this result with another.
	 *
	 * @param other the other result
	 * @return combined result
	 */
	public DropResult combine(DropResult other) {
		return new DropResult(
			this.addedCount + other.addedCount,
			this.skippedCount + other.skippedCount
		);
	}

	/**
	 * Check if any items were processed.
	 *
	 * @return true if at least one item was added or skipped
	 */
	public boolean hasProcessed() {
		return addedCount > 0 || skippedCount > 0;
	}

	@Override
	public String toString() {
		return String.format("DropResult[added=%d, skipped=%d]", addedCount, skippedCount);
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj) {
			return true;
		}
		if (obj == null || getClass() != obj.getClass()) {
			return false;
		}
		DropResult other = (DropResult) obj;
		return addedCount == other.addedCount && skippedCount == other.skippedCount;
	}

	@Override
	public int hashCode() {
		int result = 17;
		result = 31 * result + addedCount;
		result = 31 * result + skippedCount;
		return result;
	}
}
