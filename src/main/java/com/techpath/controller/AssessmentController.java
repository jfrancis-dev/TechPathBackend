package com.techpath.controller;

import com.techpath.model.AnalysisResult;
import com.techpath.model.Assessment;
import com.techpath.model.AssessmentRequest;
import com.techpath.service.AssessmentService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/assessments")
@RequiredArgsConstructor
public class AssessmentController {

    private final AssessmentService assessmentService;

    @PostMapping
    public Map<String, String> submit(@AuthenticationPrincipal Long userId, @RequestBody AssessmentRequest request) {
        return Map.of("sessionId", assessmentService.processAssessment(userId, request));
    }

    @GetMapping("/latest")
    public ResponseEntity<Assessment> getLatest(@AuthenticationPrincipal Long userId) {
        return assessmentService.getLatestAssessment(userId)
            .map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/{id}")
    public AnalysisResult getResult(@AuthenticationPrincipal Long userId, @PathVariable long id) {
        return assessmentService.getResult(userId, id);
    }
}
