package com.techpath.model;

import lombok.Data;

import java.util.List;


@Data
public class AssessmentRequest {
    private UserProfile profile;
    private List<Answer> answers;
}
