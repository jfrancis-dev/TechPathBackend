package com.techpath.util;

import java.util.List;

public record CareerProfile(
        String title,
        String salaryMetro,
        String salaryProvince,
        String difficulty,
        String demandPH,
        List<String> coreSkills
) {}
