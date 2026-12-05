package com.aditya.supporthub.dto;

public record AiAnalysisResponse(
        String category,
        String priority,
        String sentiment,
        String reply,
        boolean escalate,
        double confidence) {}
