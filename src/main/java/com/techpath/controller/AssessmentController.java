package com.techpath.controller;

import com.techpath.model.AnalysisResult;
import com.techpath.model.Assessment;
import com.techpath.model.AssessmentRequest;
import com.techpath.service.AssessmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/assessments")
@RequiredArgsConstructor
@CrossOrigin(
    origins = {
        "https://tptechpath.netlify.app",
        "http://localhost:3000"
    },
    allowedHeaders = "*",
    allowCredentials = "true",
    methods = {
        RequestMethod.GET,
        RequestMethod.POST,
        RequestMethod.OPTIONS
    }
)
public class AssessmentController {

    private final AssessmentService assessmentService;

    @PostMapping
    public ResponseEntity<Map<String, String>> submit(@RequestBody AssessmentRequest request) {
        String sessionId = assessmentService.processAssessment(request);
        return ResponseEntity.ok(Map.of("sessionId", sessionId));
    }

    /**
     * Endpoint to get the latest result for a user.
     * Usage: GET /api/assessments/latest?userId=1
     */
    @GetMapping("/latest")
    public ResponseEntity<Assessment> getLatest(@RequestParam Long userId) {
        Assessment assessment = assessmentService.getLatestAssessment(userId);
        if (assessment == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(assessment);
    }

    @GetMapping("/{id}")
    public ResponseEntity<AnalysisResult> getResult(@PathVariable String id) {
        return ResponseEntity.ok(assessmentService.getResult(id));
    }
}
