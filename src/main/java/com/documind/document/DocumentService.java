package com.documind.document;

import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;

@Service
public class DocumentService {

    private final VectorStore vectorStore;
    private final DocumentMetadataRepository documentMetadataRepository;

    public DocumentService(VectorStore vectorStore, DocumentMetadataRepository documentMetadataRepository) {
        this.vectorStore = vectorStore;
        this.documentMetadataRepository = documentMetadataRepository;
    }

    @Transactional
    public DocumentMetadata ingest(Resource resource, String filename, String topic) {
        // 0. Check for duplicates
        if (documentMetadataRepository.findByFilename(filename).isPresent()) {
            throw new DuplicateDocumentException("Document with filename '" + filename + "' already exists.");
        }

        // 1. Read the document using Tika
        TikaDocumentReader documentReader = new TikaDocumentReader(resource);
        List<Document> documents = documentReader.get();

        // 2. Split the text into chunks
        TokenTextSplitter splitter = new TokenTextSplitter();
        List<Document> chunks = splitter.apply(documents);

        // 3. Attach metadata to each chunk
        for (Document chunk : chunks) {
            chunk.getMetadata().put("filename", filename);
            if (topic != null && !topic.trim().isEmpty()) {
                chunk.getMetadata().put("topic", topic);
            }
            chunk.getMetadata().put("uploadedAt", Instant.now().toString());
        }

        // 4. Save to VectorStore (generates embeddings automatically)
        vectorStore.add(chunks);

        // 5. Save metadata to relational database
        DocumentMetadata metadata = new DocumentMetadata();
        metadata.setFilename(filename);
        metadata.setTopic(topic);
        metadata.setUploadedAt(Instant.now());
        metadata.setChunkCount(chunks.size());
        return documentMetadataRepository.save(metadata);
    }

    public List<DocumentMetadata> getAllDocuments() {
        return documentMetadataRepository.findAll();
    }

    @Transactional
    public void deleteDocument(UUID id) {
        DocumentMetadata metadata = documentMetadataRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Document not found"));

        // Delete from VectorStore using filter
        vectorStore.delete(new FilterExpressionBuilder().eq("filename", metadata.getFilename()).build());

        // Delete from relational database
        documentMetadataRepository.delete(metadata);
    }

    @Transactional
    public void deleteAllDocuments() {
        List<DocumentMetadata> allDocs = documentMetadataRepository.findAll();
        for (DocumentMetadata metadata : allDocs) {
            try {
                vectorStore.delete(new FilterExpressionBuilder().eq("filename", metadata.getFilename()).build());
            } catch (Exception e) {
                // Ignore if vectorstore delete fails for a specific doc
            }
        }
        documentMetadataRepository.deleteAll();
    }
}
