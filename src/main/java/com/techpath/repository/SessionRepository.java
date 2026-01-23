package com.techpath.repository;

import com.techpath.model.AssessmentSession;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class SessionRepository {

    private final Map<String, AssessmentSession> store = new ConcurrentHashMap<>();

    public void save(AssessmentSession session) {
        store.put(session.getId(), session);
    }

    public Optional<AssessmentSession> find(String id) {
        return Optional.ofNullable(store.get(id));
    }
}
