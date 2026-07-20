package com.documind.web;

import com.documind.chat.ChatService;
import com.documind.chat.QueryRequest;
import com.documind.chat.QueryResponse;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.UUID;

@Controller
@RequestMapping("/chat")
public class ChatViewController {

    private final ChatService chatService;
    private final ChatMemory chatMemory;

    public ChatViewController(ChatService chatService, ChatMemory chatMemory) {
        this.chatService = chatService;
        this.chatMemory = chatMemory;
    }

    @GetMapping
    public String chatPage(@RequestParam(value = "conversationId", required = false) String conversationId, Model model) {
        if (conversationId == null || conversationId.trim().isEmpty()) {
            conversationId = UUID.randomUUID().toString();
        } else {
            // Load history
            List<Message> history = chatMemory.get(conversationId);
            model.addAttribute("messages", history);
        }
        
        model.addAttribute("conversationId", conversationId);
        return "chat";
    }

    @PostMapping
    public String askQuestion(@RequestParam("conversationId") String conversationId, 
                              @RequestParam("question") String question, 
                              Model model) {
        if (question != null && !question.trim().isEmpty()) {
            QueryRequest request = new QueryRequest();
            request.setQuestion(question);
            request.setConversationId(conversationId);
            
            chatService.query(request);
        }
        
        return "redirect:/chat?conversationId=" + conversationId;
    }
}
