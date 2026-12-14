package dev.documentintelligence.domain;

public class InvalidDocumentStateTransitionException extends RuntimeException{
    public InvalidDocumentStateTransitionException(DocumentStatus from, DocumentStatus to){
        super("Cannot transition document status from " + from + " to " + to);
    }
}
