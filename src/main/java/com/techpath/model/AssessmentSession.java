package com.techpath.model;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.Instant;

@Data
@AllArgsConstructor
public class AssessmentSession {
    private String id;
    private Instant createdAt;
    private UserProfile profile;
    private AnalysisResult result;
}
