package com.techpath.util;

import java.util.List;

public class CareerCatalog {

    public static final List<CareerProfile> ENTRY_LEVEL_CAREERS = List.of(
            new CareerProfile("IT Support Specialist / Helpdesk", "₱20k–30k","₱15k–28k" ,"Low", "Very High",
                    List.of("Troubleshooting", "Customer Support", "OS Basics")),

            new CareerProfile("Technical Support (BPO / SaaS Support)", "₱22k–35k","₱16k - ₱25k", "Low", "Very High",
                    List.of("Communication", "Problem Solving", "Product Support")),

            new CareerProfile("Junior Web Developer", "₱25k–40k","₱18k - ₱28k", "Medium", "Very High",
                    List.of("HTML", "JavaScript", "React")),

            new CareerProfile("Software Engineer (Entry-Level)", "₱30k–45k","₱20k - ₱30k" , "High", "High",
                    List.of("Java", "Python", "Databases")),

            new CareerProfile("Junior QA Tester / QA Engineer", "₱22k–32k", "₱16k - ₱24k", "Low", "High",
                    List.of("Testing", "Attention to Detail")),

            new CareerProfile("Junior Data Analyst", "₱25k–38k","₱18k - ₱26k", "Medium", "High",
                    List.of("Excel", "SQL", "Analytics")),

            new CareerProfile("Junior Network Technician / Infrastructure Technician", "₱20k–30k","₱15k - ₱22k", "Medium", "Medium",
                    List.of("Networking", "Hardware")),

            new CareerProfile("Junior Mobile Developer", "₱25k–40k","₱18k - ₱28k" , "High", "High",
                    List.of("Android/iOS", "APIs")),

            new CareerProfile("Cybersecurity Analyst / SOC Analyst (Entry-Level)", "₱30k–50k","₱22k - ₱35k", "High", "Very High",
                    List.of("Security", "Linux", "Monitoring"))
    );

    public static boolean isAllowedCareer(String title) {
        return ENTRY_LEVEL_CAREERS.stream()
                .anyMatch(c -> c.title().equals(title));
    }

    public static CareerProfile getByTitle(String title) {
        return ENTRY_LEVEL_CAREERS.stream()
                .filter(c -> c.title().equals(title))
                .findFirst()
                .orElseThrow();
    }
}

