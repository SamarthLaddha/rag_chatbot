package com.documind.chat;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import java.util.UUID;

@Service
public class ChatService {

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;

    public ChatService(ChatClient.Builder chatClientBuilder, VectorStore vectorStore, ChatMemory chatMemory) {
        this.chatMemory = chatMemory;
        // Build the advisor
        var documentRetriever = VectorStoreDocumentRetriever.builder()
                .vectorStore(vectorStore)
                .build();
        
        var ragAdvisor = RetrievalAugmentationAdvisor.builder()
                .documentRetriever(documentRetriever)
                .build();

        // Build the ChatClient with the required system prompt and advisor
        this.chatClient = chatClientBuilder
                .defaultSystem("You are a helpful assistant answering questions about the uploaded documents. " +
                        "If the context does not contain the answer, say you don't have enough information — do not use outside knowledge. " +
                        "Format your answers to be highly readable and human-friendly. Use bullet points and concise point-to-point answers where possible. " +
                        "Only provide long explanations if the user explicitly asks for an explanation.")
                .defaultAdvisors(ragAdvisor, MessageChatMemoryAdvisor.builder(chatMemory).build())
                .build();
    }

    public QueryResponse query(QueryRequest request) {
        String conversationId = request.getConversationId();
        if (conversationId == null || conversationId.trim().isEmpty()) {
            conversationId = UUID.randomUUID().toString();
        }
        final String finalConversationId = conversationId;

        ChatResponse response = chatClient.prompt()
                .user(request.getQuestion())
                .advisors(a -> a.param("chat_memory_conversation_id", finalConversationId))
                .call()
                .chatResponse();

        String answer = response.getResult().getOutput().getText();
        
        List<QueryResponse.Citation> citations = new ArrayList<>();
        
        // Extract retrieved documents from the advisor context
        Object retrievedDocsObj = response.getMetadata().get(org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT);
        if (retrievedDocsObj == null) {
            retrievedDocsObj = response.getMetadata().get("org.springframework.ai.chat.client.advisor.RetrievalAugmentationAdvisor_RETRIEVED_DOCUMENTS");
        }
        if (retrievedDocsObj == null) {
            retrievedDocsObj = response.getMetadata().get("retrieved_documents");
        }
        
        if (retrievedDocsObj instanceof List) {
            List<?> docsList = (List<?>) retrievedDocsObj;
            for (Object obj : docsList) {
                if (obj instanceof Document doc) {
                    Map<String, Object> meta = doc.getMetadata();
                    String filename = meta.containsKey("filename") ? meta.get("filename").toString() : "Unknown";
                    citations.add(new QueryResponse.Citation(filename, doc.getId()));
                }
            }
        }

        return new QueryResponse(answer, citations, conversationId);
    }
}
