package com.example.quizarenabackend.quiz.entities;

import com.example.quizarenabackend.quiz.dtos.RoundLeaderboardEntryDto;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.List;

@Entity
@Getter
@Setter
public class GameResult {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @NotBlank
    private String roomCode;
    @ManyToOne(optional = false)
    @JoinColumn(name="quiz_id")
    private Quiz quiz;
    @NotNull
    private Instant playedAt;
    @NotBlank
    private String nick;
    @NotBlank
    private String roomSessionId;
    private int score;

    public static List<RoundLeaderboardEntryDto> buildLeaderboard(List<GameResult> gameResults) {
        return gameResults.stream()
                .map(gr -> new RoundLeaderboardEntryDto(gr.getNick(), gr.getScore()))
                .sorted((a, b) -> Integer.compare(b.getScore(), a.getScore()))
                .toList();
    }
}