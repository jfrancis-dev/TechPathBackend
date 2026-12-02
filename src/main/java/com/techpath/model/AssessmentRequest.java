package com.techpath.model;

import java.util.List;

public record AssessmentRequest(String yearLevel, Boolean adultConfirmed, List<Selection> answers) {

    public record Selection(Integer questionId, String optionId) {}
}
