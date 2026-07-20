package com.documind.exception;

import com.google.genai.errors.ClientException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<String> handleMaxSizeException(MaxUploadSizeExceededException exc) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body("File size exceeds the configured maximum.");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<String> handleIllegalArgument(IllegalArgumentException exc) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(exc.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<String> handleIllegalState(IllegalStateException exc) {
        // e.g. for DuplicateDocumentException which extends RuntimeException/IllegalStateException
        return ResponseEntity.status(HttpStatus.CONFLICT).body(exc.getMessage());
    }
    
    @ExceptionHandler(ClientException.class)
    public ResponseEntity<String> handleClientException(ClientException exc) {
        if (exc.getMessage() != null && exc.getMessage().contains("429")) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body("AI Rate limit exceeded. Please try again later.");
        }
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("AI Provider Error: " + exc.getMessage());
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<String> handleRuntimeException(RuntimeException exc) {
        if (exc.getCause() instanceof ClientException clientExc) {
            return handleClientException(clientExc);
        }
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Internal Server Error: " + exc.getMessage());
    }
}
