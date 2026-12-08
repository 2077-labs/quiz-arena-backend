package com.example.quizarenabackend.quiz.dtos;

import lombok.Data;

import java.time.Instant;
import java.util.List;

@Data
public class GameResultDto {
    private Long id;
    private String roomCode;
    private Instant playedAt;
    private String nick;
    private String roomSessionId;
    private int score;
    private List<RoundLeaderboardEntryDto> leaderboard;
    private QuizDto quiz;
}
