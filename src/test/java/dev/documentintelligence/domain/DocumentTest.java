package dev.documentintelligence.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class DocumentTest {

    @Test
    void create_initializeUploadedDocumentWithTrimmedFields(){
        Document doc = Document.create(
                " Q4 Report ",
                "  q4.pdf ",
                " application/pdf ",
                1024L,
                " docs/q4.pdf "
        );

        assertThat(doc.getTitle()).isEqualTo("Q4 Report");
        assertThat(doc.getOriginalFilename()).isEqualTo("q4.pdf");
        assertThat(doc.getContentType()).isEqualTo("application/pdf");
        assertThat(doc.getFileSizeBytes()).isEqualTo(1024L);
        assertThat(doc.getStorageKey()).isEqualTo("docs/q4.pdf");
        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.UPLOADED);
        assertThat(doc.getFailureReason()).isNull();
    }

    @Test
    void create_rejectInvalidInputs(){
        assertThatThrownBy(() -> Document.create(" ", "a.pdf", "application/pdf", 10L, null))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> Document.create("Title", "a.pdf", "application/pdf", -1L, null))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> Document.create("Title", "a.pdf", "application/pdf", 10L, "   "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void happyPath_transitionsFromUploadedToProcessingToProcessed() {
        Document doc = sampleDocument();

        doc.markProcessing();
        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.PROCESSING);

        doc.markProcessed();
        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.PROCESSED);
    }

    @Test
    void failureAndRetry_setsAndClearsFailureReason() {
        Document doc = sampleDocument();
        doc.markProcessing();

        doc.markFailed("OCR timeout");
        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.FAILED);
        assertThat(doc.getFailureReason()).isEqualTo("OCR timeout");

        doc.retry();
        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.PROCESSING);
        assertThat(doc.getFailureReason()).isNull();
    }

    @Test
    void illegalTransitions_throwInvalidDocumentStateTransitionException() {
        Document uploaded = sampleDocument();

        assertThatThrownBy(uploaded::markProcessed)
                .isInstanceOf(InvalidDocumentStateTransitionException.class)
                .hasMessageContaining("UPLOADED")
                .hasMessageContaining("PROCESSED");

        assertThatThrownBy(uploaded::retry)
                .isInstanceOf(InvalidDocumentStateTransitionException.class)
                .hasMessageContaining("UPLOADED")
                .hasMessageContaining("PROCESSING");
    }

    private static Document sampleDocument() {
        return Document.create("Architecture Spec", "spec.pdf", "application/pdf", 2048L, "s3://bucket/spec.pdf");
    }
}
