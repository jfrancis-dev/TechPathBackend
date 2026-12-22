package com.techpath.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techpath.model.AssessmentRequest;
import com.techpath.util.CareerCatalog;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AssessmentPromptTests {

    /** The expected text was captured from the inline prompt before it moved to assessment-prompt.txt. */
    @Test
    void sendsTheSamePromptAsBeforeTheTemplateWasExtracted() throws Exception {
        var request = new ObjectMapper().readValue(resource("/prompt/fixed-questionnaire.json"), AssessmentRequest.class);
        var questionnaire = new AssessmentQuestionnaire();
        var provider = mock(GroqAssessmentClient.class);
        when(provider.generate(anyString())).thenReturn(AssessmentContractTests.report());

        new AssessmentService(null, questionnaire, provider).analyze(questionnaire.describe(request));

        var sent = ArgumentCaptor.forClass(String.class);
        verify(provider).generate(sent.capture());
        // Git may check the expected file out with CRLF. Only that side is normalized: the sent prompt must be LF.
        assertEquals(resource("/prompt/fixed-questionnaire.prompt.txt").replace("\r\n", "\n"), sent.getValue());
    }

    @Test
    void loadsACompleteCareerCatalog() {
        var titles = new HashSet<String>();
        for (var career : CareerCatalog.ENTRY_LEVEL_CAREERS) {
            assertTrue(titles.add(career.title()), "Duplicate title: " + career.title());
            for (var value : new String[] {career.title(), career.salaryMetro(), career.salaryProvince(),
                career.difficulty(), career.demandPH()}) {
                assertTrue(value != null && !value.isBlank(), "Missing value for " + career.title());
            }
            assertFalse(career.coreSkills().isEmpty(), "Missing skills for " + career.title());
        }
        assertEquals(9, titles.size());
    }

    private static String resource(String path) throws IOException {
        try (var source = AssessmentPromptTests.class.getResourceAsStream(path)) {
            return new String(source.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
