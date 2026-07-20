package com.documind.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Configuration
public class ChatMemoryConfig {

    @Bean
    public ChatMemory chatMemory() {
        return new ChatMemory() {
            private final Map<String, List<Message>> memory = new ConcurrentHashMap<>();

            @Override
            public void add(String conversationId, List<Message> messages) {
                memory.computeIfAbsent(conversationId, k -> new ArrayList<>()).addAll(messages);
            }

            @Override
            public List<Message> get(String conversationId) {
                int lastN = 100;
                List<Message> messages = memory.getOrDefault(conversationId, new ArrayList<>());
                if (messages.size() > lastN) {
                    return messages.subList(messages.size() - lastN, messages.size());
                }
                return messages;
            }

            @Override
            public void clear(String conversationId) {
                memory.remove(conversationId);
            }
        };
    }
}
