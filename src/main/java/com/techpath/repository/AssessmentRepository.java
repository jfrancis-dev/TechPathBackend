package com.techpath.repository;

import com.techpath.model.Assessment;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssessmentRepository extends JpaRepository<Assessment, Long> {

    Optional<Assessment> findByIdAndUserId(long id, long userId);

    Optional<Assessment> findFirstByUserIdOrderByCreatedAtDescIdDesc(long userId);
}
