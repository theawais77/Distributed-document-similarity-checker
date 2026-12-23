package similarity;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;

/** Turns a .txt, .java, .pdf, .doc or .docx file into plain text. Runs on the workers. */
final class TextExtractor {

    static final List<String> EXTENSIONS = List.of(".txt", ".java", ".pdf", ".doc", ".docx");

    /** A page with fewer letters and digits than this is treated as having no text. */
    private static final int MIN_PAGE_CHARACTERS = 25;

    private TextExtractor() {
    }

    static boolean supports(String fileName) {
        String name = fileName.toLowerCase(Locale.ROOT);
        return EXTENSIONS.stream().anyMatch(name::endsWith);
    }

    /** Never throws for a bad file: one damaged document must not stop the whole job. */
    static ExtractedText extract(String fileName, byte[] content) {
        try {
            String name = fileName.toLowerCase(Locale.ROOT);
            if (name.endsWith(".pdf")) {
                return readPdf(content);
            }
            if (name.endsWith(".doc") || name.endsWith(".docx")) {
                return readWord(content);
            }
            return ExtractedText.read(readPlainText(content));
        } catch (InvalidPasswordException e) {
            return ExtractedText.failed(ExtractedText.Status.UNREADABLE, "password-protected");
        } catch (OutOfMemoryError e) {
            return ExtractedText.failed(ExtractedText.Status.UNREADABLE, "too large for this worker's memory");
        } catch (Exception | StackOverflowError e) {
            return ExtractedText.failed(ExtractedText.Status.UNREADABLE, "damaged or password-protected");
        }
    }

    private static ExtractedText readPdf(byte[] content) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(content)) {
            StringBuilder text = new StringBuilder();
            List<Integer> imageOnlyPages = new ArrayList<>();
            int pageCount = pdf.getNumberOfPages();
            for (int page = 1; page <= pageCount; page++) {
                PDFTextStripper stripper = new PDFTextStripper();
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String pageText = stripper.getText(pdf);
                text.append(pageText);
                // A page with neither text nor pictures is simply blank, not scanned.
                if (countLettersAndDigits(pageText) < MIN_PAGE_CHARACTERS && hasPicture(pdf, page)) {
                    imageOnlyPages.add(page);
                }
            }
            if (imageOnlyPages.isEmpty()) {
                return ExtractedText.read(text.toString());
            }
            if (countLettersAndDigits(text) < MIN_PAGE_CHARACTERS) {
                return ExtractedText.failed(ExtractedText.Status.NEEDS_OCR, "scanned pages contain no text");
            }
            return new ExtractedText(ExtractedText.Status.PARTLY_READ, text.toString(),
                    "no text on page(s) " + imageOnlyPages + " of " + pageCount);
        }
    }

    private static boolean hasPicture(PDDocument pdf, int page) {
        var resources = pdf.getPage(page - 1).getResources();
        return resources != null && resources.getXObjectNames().iterator().hasNext();
    }

    /** Checks the real content type, because .doc files are sometimes .docx files that were renamed. */
    private static ExtractedText readWord(byte[] content) throws IOException {
        FileMagic type = FileMagic.valueOf(content);
        if (type == FileMagic.OOXML) {
            try (var word = new XWPFWordExtractor(new XWPFDocument(new ByteArrayInputStream(content)))) {
                return ExtractedText.read(word.getText());
            }
        }
        if (type == FileMagic.OLE2) {
            try (var word = new WordExtractor(new ByteArrayInputStream(content))) {
                return ExtractedText.read(WordExtractor.stripFields(word.getText()));
            }
        }
        return ExtractedText.failed(ExtractedText.Status.UNREADABLE, "not a Word document");
    }

    private static String readPlainText(byte[] content) {
        if (startsWith(content, 0xFF, 0xFE) || startsWith(content, 0xFE, 0xFF)) {
            return new String(content, StandardCharsets.UTF_16);
        }
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content)).toString();
        } catch (CharacterCodingException e) {
            return new String(content, Charset.forName("windows-1252"));
        }
    }

    private static boolean startsWith(byte[] content, int first, int second) {
        return content.length >= 2 && (content[0] & 0xFF) == first && (content[1] & 0xFF) == second;
    }

    private static long countLettersAndDigits(CharSequence text) {
        return text.chars().filter(Character::isLetterOrDigit).count();
    }
}
