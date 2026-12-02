package com.techpath.model;

import lombok.Data;

import java.util.List;

@Data
public class CareerRecommendation {
    private String title;
    private Integer matchPercentage;
    private String description;
    private String reasoning;
    private String avgSalaryMetro;
    private String avgSalaryProvince;
    private String difficulty;
    private List<String> skillsNeeded;
}
