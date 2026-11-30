package com.asa.workforce.message.service;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

/** Checks file contents before saving an attachment. This is not a virus scanner. */
@Component
public class AttachmentValidator {
    private static final int MAX_FILE_BYTES = 10 * 1024 * 1024;
    private static final int MAX_EXPANDED_BYTES = 30 * 1024 * 1024;
    private static final int MAX_ZIP_ENTRIES = 1000;

    public void validate(MultipartFile file, String extension) throws IOException {
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("Attachment exceeds 10 MB");
        }
        byte[] bytes = file.getBytes();
        if (!matchesFormat(bytes, extension)) {
            throw new IllegalArgumentException("Attachment content does not match a supported safe format");
        }
    }

    private boolean matchesFormat(byte[] bytes, String extension) throws IOException {
        // Read the start of the file. A filename alone cannot prove its type.
        String prefix = new String(bytes, 0, Math.min(bytes.length, 16), StandardCharsets.ISO_8859_1);
        switch (extension) {
            case "jpg":
            case "jpeg":
                return bytes.length > 3 && (bytes[0] & 255) == 255
                        && (bytes[1] & 255) == 216 && (bytes[2] & 255) == 255;
            case "png":
                return prefix.startsWith("\u0089PNG\r\n\u001a\n");
            case "gif":
                return prefix.startsWith("GIF87a") || prefix.startsWith("GIF89a");
            case "webp":
                return prefix.length() >= 12 && prefix.startsWith("RIFF")
                        && prefix.substring(8).startsWith("WEBP");
            case "pdf":
                String contents = new String(bytes, StandardCharsets.ISO_8859_1);
                boolean containsActiveContent = contents.matches("(?s).*(/JavaScript|/JS|/Launch|/EmbeddedFile).*");
                return prefix.startsWith("%PDF-") && !containsActiveContent;
            case "txt":
                return validText(bytes);
            case "docx":
            case "xlsx":
                return validOffice(bytes, extension);
            default:
                return false;
        }
    }

    private boolean validText(byte[] bytes) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            for (int index = 0; index < text.length(); index++) {
                char character = text.charAt(index);
                boolean allowedWhitespace = character == '\t' || character == '\n' || character == '\r';
                if (character < 32 && !allowedWhitespace) {
                    return false;
                }
            }
            return true;
        } catch (CharacterCodingException exception) {
            return false;
        }
    }

    private boolean validOffice(byte[] bytes, String extension) throws IOException {
        // Word and Excel files are ZIP archives. Limit their expanded size too.
        boolean hasContentTypes = false;
        boolean hasDocument = false;
        long expandedBytes = 0;
        int entryCount = 0;
        String requiredDocument = "xl/workbook.xml";
        if (extension.equals("docx")) {
            requiredDocument = "word/document.xml";
        }

        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            byte[] buffer = new byte[8192];
            while ((entry = zip.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > MAX_ZIP_ENTRIES) {
                    return false;
                }
                String name = entry.getName().toLowerCase(Locale.ROOT);
                if (name.contains("vbaproject") || name.contains("activex")
                        || name.contains("embeddings/") || name.contains("..")) {
                    return false;
                }
                if (name.equals("[content_types].xml")) {
                    hasContentTypes = true;
                }
                if (name.equals(requiredDocument)) {
                    hasDocument = true;
                }
                int bytesRead;
                while ((bytesRead = zip.read(buffer)) != -1) {
                    expandedBytes += bytesRead;
                    if (expandedBytes > MAX_EXPANDED_BYTES) {
                        return false;
                    }
                }
            }
        } catch (ZipException exception) {
            return false;
        }
        return hasContentTypes && hasDocument;
    }
}
