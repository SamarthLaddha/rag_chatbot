package com.documind.web;

import com.documind.document.DocumentService;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class HomeController {

    private final DocumentService documentService;

    public HomeController(DocumentService documentService) {
        this.documentService = documentService;
    }

    @GetMapping("/")
    public String index() {
        documentService.deleteAllDocuments();
        return "index";
    }
}
