package com.documind.document;

import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/documents")
public class DocumentController {

    private final DocumentService documentService;

    public DocumentController(DocumentService documentService) {
        this.documentService = documentService;
    }

    @PostMapping("/upload")
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentMetadata uploadDocument(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "topic", required = false) String topic) {

        if (file.isEmpty()) {
            throw new IllegalArgumentException("File must not be empty");
        }

        Resource resource = file.getResource();
        String filename = file.getOriginalFilename();
        if (filename == null || filename.isBlank()) {
            filename = "unknown-" + UUID.randomUUID();
        }

        return documentService.ingest(resource, filename, topic);
    }

    @GetMapping
    public List<DocumentMetadata> listDocuments() {
        return documentService.getAllDocuments();
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDocument(@PathVariable UUID id) {
        documentService.deleteDocument(id);
    }
}
