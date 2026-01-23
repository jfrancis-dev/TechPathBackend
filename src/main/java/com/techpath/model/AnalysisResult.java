    package com.techpath.model;

    import lombok.Data;

    import java.util.List;

    @Data
    public class AnalysisResult {
        private String summary;
        private UnfairAdvantage unfairAdvantage;
        private RoadblockAnalysis roadblockAnalysis;
        private List<CareerRecommendation> recommendations;
    }
