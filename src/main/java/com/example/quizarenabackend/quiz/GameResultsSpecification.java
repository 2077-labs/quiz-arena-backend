package com.example.quizarenabackend.quiz;

import com.example.quizarenabackend.quiz.entities.GameResult;
import org.springframework.data.jpa.domain.Specification;

public class GameResultsSpecification {
    public static Specification<GameResult> hasNickLike(String nick) {
        return (root, query, criteriaBuilder) -> {
            if (nick == null || nick.isEmpty()) {
                return criteriaBuilder.conjunction();
            }
            return criteriaBuilder.like(criteriaBuilder.lower(root.get("nick")), "%" + nick.toLowerCase() + "%");
        };
    }

    public static Specification<GameResult> hasRoomCodeLike(String roomCode) {
        return (root, query, criteriaBuilder) -> {
            if (roomCode == null || roomCode.isEmpty()) {
                return criteriaBuilder.conjunction();
            }
            return criteriaBuilder.like(criteriaBuilder.lower(root.get("roomCode")), "%" + roomCode.toLowerCase() + "%");
        };
    }

    public static Specification<GameResult> hasQuizTitleLike(String quizTitle) {
        return (root, query, criteriaBuilder) -> {
            if (quizTitle == null || quizTitle.isEmpty()) {
                return criteriaBuilder.conjunction();
            }
            return criteriaBuilder.like(criteriaBuilder.lower(root.get("quiz").get("title")), "%" + quizTitle.toLowerCase() + "%");
        };
    }

}
