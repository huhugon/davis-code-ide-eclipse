package com.skax.davis.ui.chat.model;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;

/**
 * Model representing an attached image for chat messages.
 * Contains base64-encoded image data, media type, and display name.
 */
public class ImageAttachmentItem {

    private static final Set<String> ALLOWED_MEDIA_TYPES = new HashSet<>(Arrays.asList(
        "image/png", "image/jpeg", "image/gif", "image/webp"
    ));

    private final String base64Data;
    private final String mediaType;
    private final String displayName;

    public ImageAttachmentItem(String base64Data, String mediaType, String displayName) {
        if (!ALLOWED_MEDIA_TYPES.contains(mediaType)) {
            throw new IllegalArgumentException("Unsupported media type: " + mediaType + ". Allowed: " + ALLOWED_MEDIA_TYPES);
        }
        this.base64Data = base64Data;
        this.mediaType = mediaType;
        this.displayName = displayName;
    }

    /**
     * Creates an ImageAttachmentItem from a file.
     *
     * @param file the image file
     * @return ImageAttachmentItem with base64 encoded data
     * @throws IOException if the file cannot be read
     * @throws IllegalArgumentException if the file type is not supported
     */
    public static ImageAttachmentItem fromFile(File file) throws IOException {
        String mediaType = detectMediaType(file.getName());
        byte[] data = readFileBytes(file);
        String base64 = Base64.getEncoder().encodeToString(data);
        return new ImageAttachmentItem(base64, mediaType, file.getName());
    }

    /**
     * Creates an ImageAttachmentItem from SWT ImageData (e.g., clipboard paste).
     * Converts to PNG format.
     *
     * @param imageData the SWT ImageData
     * @return ImageAttachmentItem with PNG base64 encoded data
     */
    public static ImageAttachmentItem fromImageData(ImageData imageData) {
        ImageLoader loader = new ImageLoader();
        loader.data = new ImageData[] { imageData };
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        loader.save(baos, SWT.IMAGE_PNG);
        String base64 = Base64.getEncoder().encodeToString(baos.toByteArray());
        return new ImageAttachmentItem(base64, "image/png", "clipboard-image.png");
    }

    public String getBase64Data() {
        return base64Data;
    }

    public String getMediaType() {
        return mediaType;
    }

    public String getDisplayName() {
        return displayName;
    }

    /**
     * Returns the data URI for embedding in HTML img tags.
     */
    public String toDataUri() {
        return "data:" + mediaType + ";base64," + base64Data;
    }

    /**
     * Checks if the given media type is supported.
     */
    public static boolean isSupportedMediaType(String mediaType) {
        return ALLOWED_MEDIA_TYPES.contains(mediaType);
    }

    /**
     * Checks if the given file extension is a supported image type.
     */
    public static boolean isSupportedExtension(String fileName) {
        try {
            detectMediaType(fileName);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String detectMediaType(String fileName) {
        String lower = fileName.toLowerCase();
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".webp")) return "image/webp";
        throw new IllegalArgumentException("Unsupported image file: " + fileName);
    }

    private static byte[] readFileBytes(File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file)) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = fis.read(buffer)) != -1) {
                baos.write(buffer, 0, bytesRead);
            }
            return baos.toByteArray();
        }
    }

    @Override
    public String toString() {
        return "ImageAttachmentItem{" +
                "mediaType='" + mediaType + '\'' +
                ", displayName='" + displayName + '\'' +
                ", dataLength=" + (base64Data != null ? base64Data.length() : 0) +
                '}';
    }
}
