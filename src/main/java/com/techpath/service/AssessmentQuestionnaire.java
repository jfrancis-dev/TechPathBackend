package com.techpath.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techpath.model.AssessmentRequest;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class AssessmentQuestionnaire {

    private final Questionnaire questionnaire;

    public AssessmentQuestionnaire() throws IOException {
        try (var source = getClass().getResourceAsStream("/questionnaire.json")) {
            questionnaire = new ObjectMapper().readValue(source, Questionnaire.class);
        }
    }

    public String describe(AssessmentRequest request) {
        if (!Boolean.TRUE.equals(request.adultConfirmed())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Confirm that you are at least 18 before starting the AI assessment.");
        }
        if (!questionnaire.yearLevels().contains(request.yearLevel()) || request.answers() == null
            || request.answers().size() != questionnaire.questions().size()) {
            throw invalidSelections();
        }

        Map<Integer, String> selections = new HashMap<>();
        for (var selection : request.answers()) {
            if (selection == null || selection.questionId() == null || selection.optionId() == null
                || selections.putIfAbsent(selection.questionId(), selection.optionId()) != null) {
                throw invalidSelections();
            }
        }

        StringBuilder answers = new StringBuilder("Student status: ").append(request.yearLevel());
        for (var question : questionnaire.questions()) {
            String selectedId = selections.get(question.id());
            var option = question.options().stream().filter(choice -> choice.id().equals(selectedId))
                .findFirst().orElseThrow(AssessmentQuestionnaire::invalidSelections);
            answers.append("\n- ").append(question.text()).append(": ").append(option.text());
        }
        return answers.toString();
    }

    private static ResponseStatusException invalidSelections() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select one option for each assessment question.");
    }

    public record Questionnaire(List<String> yearLevels, List<Question> questions) {}
    public record Question(int id, String text, List<Option> options) {}
    public record Option(String id, String text) {}
}
