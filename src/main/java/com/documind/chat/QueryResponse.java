package com.documind.chat;

import java.util.List;

public class QueryResponse {
    private String answer;
    private List<Citation> citations;
    private String conversationId;

    public QueryResponse() {
    }

    public QueryResponse(String answer, List<Citation> citations, String conversationId) {
        this.answer = answer;
        this.citations = citations;
        this.conversationId = conversationId;
    }

    public String getAnswer() {
        return answer;
    }

    public void setAnswer(String answer) {
        this.answer = answer;
    }

    public List<Citation> getCitations() {
        return citations;
    }

    public void setCitations(List<Citation> citations) {
        this.citations = citations;
    }

    public String getConversationId() {
        return conversationId;
    }

    public void setConversationId(String conversationId) {
        this.conversationId = conversationId;
    }

    public static class Citation {
        private String filename;
        private String chunkId;

        public Citation() {
        }

        public Citation(String filename, String chunkId) {
            this.filename = filename;
            this.chunkId = chunkId;
        }

        public String getFilename() {
            return filename;
        }

        public void setFilename(String filename) {
            this.filename = filename;
        }

        public String getChunkId() {
            return chunkId;
        }

        public void setChunkId(String chunkId) {
            this.chunkId = chunkId;
        }
    }
}
