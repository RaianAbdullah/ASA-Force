package com.asa.workforce.message;

import com.asa.workforce.message.service.AttachmentValidator;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static org.assertj.core.api.Assertions.*;

class AttachmentValidatorTest {
    private final AttachmentValidator validator = new AttachmentValidator();

    @Test void rejectsTruncatedWebpAsInvalidInput() {
        assertThatThrownBy(() -> check("RIFF".getBytes(StandardCharsets.UTF_8), "webp"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void rejectsPdfScriptsAndTextControlCharacters() {
        assertThatThrownBy(() -> check("%PDF-1.4 /JavaScript".getBytes(StandardCharsets.UTF_8), "pdf"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> check(new byte[] {65, 0, 66}, "txt"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void acceptsPlainTextAndRejectsOfficeMacros() throws Exception {
        check("Hello\nمرحبا\t".getBytes(StandardCharsets.UTF_8), "txt");
        check(officeFile(false), "docx");
        assertThatThrownBy(() -> check(officeFile(true), "docx"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void check(byte[] bytes, String extension) throws Exception {
        validator.validate(new MockMultipartFile("file", "sample." + extension, null, bytes), extension);
    }

    private byte[] officeFile(boolean includeMacro) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (String name : new String[] {"[Content_Types].xml", "word/document.xml"}) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write("<document/>".getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            if (includeMacro) {
                zip.putNextEntry(new ZipEntry("word/vbaProject.bin"));
                zip.write(new byte[] {1});
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
}
