package com.twiggy.genie.dataset.exception;

/**
 * Raised when dataset content cannot be read, parsed or imported.
 *
 * <p>Messages identify the source file, row and record ID where possible. They
 * never include free-form dataset text such as restaurant descriptions.
 */
public class DatasetImportException extends RuntimeException {

    public DatasetImportException(String message) {
        super(message);
    }

    public DatasetImportException(String message, Throwable cause) {
        super(message, cause);
    }
}
