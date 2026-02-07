package com.techpath.model;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

import com.techpath.util.JsonConverter; // we will create this

@Entity
@Table(name = "assessments")
@Data
public class Assessment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Link to User
    @Column(nullable = false)
    private Long userId;

    // Store AnalysisResult as JSON
    @Convert(converter = JsonConverter.class)
    @Column(columnDefinition = "json", nullable = false)
    private AnalysisResult analysisResult;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
