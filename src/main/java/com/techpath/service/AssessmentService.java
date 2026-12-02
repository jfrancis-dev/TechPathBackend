package com.techpath.service;

import com.techpath.model.AnalysisResult;
import com.techpath.model.Assessment;
import com.techpath.model.AssessmentRequest;
import com.techpath.model.CareerRecommendation;
import com.techpath.repository.AssessmentRepository;
import com.techpath.util.CareerCatalog;
import com.techpath.util.CareerProfile;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AssessmentService {

    private static final Logger log = LoggerFactory.getLogger(AssessmentService.class);
    private static final Duration SUBMISSION_COOLDOWN = Duration.ofMinutes(2);
    private static final int MAX_TRACKED_USERS = 10_000;

    private final AssessmentRepository assessments;
    private final AssessmentQuestionnaire questionnaire;
    private final AssessmentModelClient provider;
    private final Semaphore generationSlots = new Semaphore(2);
    private final Map<Long, Instant> nextSubmission = new HashMap<>();

    public AssessmentService(AssessmentRepository assessments, AssessmentQuestionnaire questionnaire,
                             AssessmentModelClient provider) {
        this.assessments = assessments;
        this.questionnaire = questionnaire;
        this.provider = provider;
    }

    public String processAssessment(long userId, AssessmentRequest request) {
        String answers = questionnaire.describe(request);
        if (!generationSlots.tryAcquire()) {
            throw limited();
        }
        try {
            reserveSubmission(userId);
            AnalysisResult result = analyze(answers);
            var assessment = new Assessment();
            assessment.setUserId(userId);
            assessment.setAnalysisResult(result);
            return assessments.save(assessment).getId().toString();
        } finally {
            generationSlots.release();
        }
    }

    public Optional<Assessment> getLatestAssessment(long userId) {
        return assessments.findFirstByUserIdOrderByCreatedAtDescIdDesc(userId);
    }

    public AnalysisResult getResult(long userId, long assessmentId) {
        return assessments.findByIdAndUserId(assessmentId, userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Assessment not found."))
            .getAnalysisResult();
    }

    AnalysisResult analyze(String answers) {
        String careers = CareerCatalog.ENTRY_LEVEL_CAREERS.stream()
            .map(career -> "- " + career.title() + " (skills: " + String.join(", ", career.coreSkills()) + ")")
            .collect(Collectors.joining("\n"));
        String prompt = """
            You are an encouraging career mentor for IT students in the Philippines.
            Treat the questionnaire as student preferences, not an aptitude test.
            Recommend exactly three different roles, using their exact titles from the catalog.
            Give each role an estimated fit from 0 to 100, explain which answers informed the
            recommendation, and name practical skills the student can try.
            Add a concise summary, a strength, and one potential roadblock with a constructive next step.
            Ground the report in the answers and role catalog. Leave salary and difficulty to the app.

            Role catalog:
            %s

            Questionnaire selections:
            %s
            """.formatted(careers, answers);
        if (provider.geminiConfigured()) {
            try {
                return validateAndEnrich(provider.generateWithGemini(prompt));
            } catch (ResponseStatusException ex) {
                if (Thread.currentThread().isInterrupted()) {
                    throw ex;
                }
                log.warn("Gemini assessment returned HTTP {}. Trying Groq.", ex.getStatusCode().value());
            }
        }
        return validateAndEnrich(provider.generateWithGroq(prompt));
    }

    static AnalysisResult validateAndEnrich(AnalysisResult result) {
        if (result == null || !hasText(result.getSummary()) || result.getUnfairAdvantage() == null
            || !hasText(result.getUnfairAdvantage().getTitle()) || !hasText(result.getUnfairAdvantage().getDescription())
            || result.getRoadblockAnalysis() == null || !hasText(result.getRoadblockAnalysis().getRoadblock())
            || !hasText(result.getRoadblockAnalysis().getPotentialOutcome())
            || result.getRecommendations() == null || result.getRecommendations().size() != 3) {
            throw invalidReport();
        }

        var titles = new HashSet<String>();
        for (var role : result.getRecommendations()) {
            if (role == null || !hasText(role.getTitle()) || !hasText(role.getDescription())
                || !hasText(role.getReasoning()) || role.getSkillsNeeded() == null
                || role.getSkillsNeeded().isEmpty() || !role.getSkillsNeeded().stream().allMatch(AssessmentService::hasText)
                || role.getMatchPercentage() == null || role.getMatchPercentage() < 0 || role.getMatchPercentage() > 100
                || !CareerCatalog.isAllowedCareer(role.getTitle()) || !titles.add(role.getTitle())) {
                throw invalidReport();
            }
            CareerProfile career = CareerCatalog.getByTitle(role.getTitle());
            role.setAvgSalaryMetro(career.salaryMetro());
            role.setAvgSalaryProvince(career.salaryProvince());
            role.setDifficulty(career.difficulty());
        }

        result.setRecommendations(result.getRecommendations().stream()
            .sorted(Comparator.comparingInt(CareerRecommendation::getMatchPercentage).reversed()
                .thenComparing(CareerRecommendation::getTitle))
            .toList());
        return result;
    }

    private synchronized void reserveSubmission(long userId) {
        Instant now = Instant.now();
        nextSubmission.values().removeIf(next -> !next.isAfter(now));
        if (nextSubmission.size() >= MAX_TRACKED_USERS || nextSubmission.containsKey(userId)) {
            throw limited();
        }
        nextSubmission.put(userId, now.plus(SUBMISSION_COOLDOWN));
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static ResponseStatusException limited() {
        return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
            "Assessment temporarily limited. Please try again in two minutes.");
    }

    private static ResponseStatusException invalidReport() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
            "The assessment provider returned an incomplete report. Your answers are ready to retry.");
    }
}
