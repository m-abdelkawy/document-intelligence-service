package dev.documentintelligence.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.UuidGenerator;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "documents")
public class Document {
    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "title", nullable = false, length = 255)
    private String title;

    @Column(name = "original_filename", nullable = false, length = 255)
    private String originalFilename;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "file_size_bytes", nullable = false)
    private long fileSizeBytes;

    @Column(name = "storage_key", length = 512)
    private String storageKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private DocumentStatus status;

    @Column(name = "failure_reason", columnDefinition = "TEXT")
    private String failureReason;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // required by jpa
    protected Document(){}

    private Document(String title, String originalFilename, String contentType, long fileSizeBytes, String storageKey){
        this.title = requireNonBlank(title, "title");
        this.originalFilename = requireNonBlank(originalFilename, "originalFilename");
        this.contentType = requireNonBlank(contentType, "contentType");
        if(fileSizeBytes < 0){
            throw new IllegalArgumentException("fileSizeBytes must be non-negative");
        }
        if(storageKey != null && storageKey.isBlank()){
            throw new IllegalArgumentException("storageKey must not be blank when provided");
        }
        this.fileSizeBytes = fileSizeBytes;
        this.storageKey = storageKey != null? storageKey.trim() : null;
        this.status = DocumentStatus.UPLOADED;
    }

    public static Document create(String title, String originalFilename, String contentType, long fileSizeBytes, String storageKey){
        return new Document(title, originalFilename, contentType, fileSizeBytes, storageKey);
    }

    public void markProcessing(){
        if(this.status != DocumentStatus.UPLOADED){
            throw new InvalidDocumentStateTransitionException(this.status, DocumentStatus.PROCESSING);
        }
        this.status = DocumentStatus.PROCESSING;
    }

    public void markProcessed(){
        if (this.status != DocumentStatus.PROCESSING) {
            throw new InvalidDocumentStateTransitionException(this.status, DocumentStatus.PROCESSED);
        }
        this.status = DocumentStatus.PROCESSED;
    }

    public void markFailed(String reason) {
        if (this.status != DocumentStatus.PROCESSING) {
            throw new InvalidDocumentStateTransitionException(this.status, DocumentStatus.FAILED);
        }
        this.failureReason = requireNonBlank(reason, "failureReason");
        this.status = DocumentStatus.FAILED;
    }

    public void retry(){
        if(this.status != DocumentStatus.FAILED){
            throw new InvalidDocumentStateTransitionException(this.status, DocumentStatus.PROCESSING);
        }
        this.failureReason = null;
        this.status = DocumentStatus.PROCESSING;
    }

    public void updateStorageKey(String storageKey){
        this.storageKey = requireNonBlank(storageKey, "storageKey");
    }

    @PrePersist
    void onCreate(){
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate(){
        this.updatedAt = Instant.now();
    }

    private static String requireNonBlank(String value, String fieldName){
        if(value == null || value.isBlank()){
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value.trim();
    }

    public UUID getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public String getContentType() {
        return contentType;
    }

    public long getFileSizeBytes() {
        return fileSizeBytes;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public DocumentStatus getStatus() {
        return status;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    @Override
    public boolean equals(Object o){
        if(this == o) return true;
        if(!(o instanceof Document other)) return false;
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode(){
        return getClass().hashCode();
    }
}
