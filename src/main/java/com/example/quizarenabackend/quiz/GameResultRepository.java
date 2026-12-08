package com.example.quizarenabackend.quiz;

import com.example.quizarenabackend.quiz.entities.GameResult;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface GameResultRepository extends JpaRepository<GameResult, Long>, JpaSpecificationExecutor<GameResult> {
    @Override
    @EntityGraph(attributePaths = {"quiz"})
    Page<GameResult> findAll(Specification<GameResult> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"quiz", "quiz.questions"})
    @Query("""
        SELECT gr FROM GameResult gr
        WHERE gr.id = :id
    """)
    Optional<GameResult> findByIdWithQuizData(Long id);

    @Query("""
        SELECT gr FROM GameResult gr
        WHERE gr.roomSessionId = :roomSessionId
    """)
    List<GameResult> findByRoomSessionId(String roomSessionId);
}