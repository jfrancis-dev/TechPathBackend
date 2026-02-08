package com.techpath.model;

import lombok.Data;

import java.util.List;


@Data
public class AssessmentRequest {
    private Long userId;
    private UserProfile profile;
    private List<Answer> answers;
}
