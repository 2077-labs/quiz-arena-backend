package com.example.quizarenabackend.quiz.dtos;

import lombok.Data;

import java.time.Instant;

@Data
public class GameResultsSearchEntryDto {
    private Long id;
    private String roomCode;
    private Instant playedAt;
    private String nick;
    private int score;
    private String quizTitle;
}
