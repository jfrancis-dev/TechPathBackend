package com.techpath.repository;

import com.techpath.model.Assessment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AssessmentRepository extends JpaRepository<Assessment, Long> {

    // Optional: find by userId if you want
    List<Assessment> findByUserId(Long userId);

    List<Assessment> findByUserIdOrderByCreatedAtDesc(Long userId);
}
