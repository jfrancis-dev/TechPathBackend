package com.techpath.model;

import lombok.Data;

@Data
public class Answer {
    private String questionId;
    private String questionText;
    private String selectedOptionText;
    private String selectedOptionValue;
}
