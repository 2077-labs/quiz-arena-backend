package com.example.quizarenabackend.game;

import com.example.quizarenabackend.quiz.entities.Question;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScoringServiceTest {

    private final ScoringService scoring = new ScoringService();

    private Question question(int timeLimitSec, int points) {
        Question q = new Question();
        q.setTimeLimitSec(timeLimitSec);
        q.setPoints(points);
        return q;
    }

    @Test
    void wrongAnswer_scoresZero_regardlessOfSpeed() {
        assertEquals(0, scoring.calculateScore(question(20, 1000), 0, false));
        assertEquals(0, scoring.calculateScore(question(20, 1000), 19_000, false));
    }

    @ParameterizedTest(name = "answered after {0} ms -> {1} points")
    @CsvSource({
            "0,      1000",   // instant answer: full points
            "5000,   875",
            "10000,  750",    // half of the time
            "20000,  500",    // exactly at the limit: half of the points
            "25000,  500",    // above the limit is clamped
            "-100,   1000"    // a negative time is clamped
    })
    void correctAnswer_losesPointsLinearly_downToHalf(long elapsedMs, int expected) {
        assertEquals(expected, scoring.calculateScore(question(20, 1000), elapsedMs, true));
    }

    @Test
    void fasterCorrectAnswer_alwaysScoresMoreThanASlowerOne() {
        Question q = question(20, 1000);
        assertTrue(scoring.calculateScore(q, 2_000, true) > scoring.calculateScore(q, 15_000, true));
    }

    @Test
    void usesThePointsOfTheQuestion() {
        Question q = question(10, 400);
        assertEquals(400, scoring.calculateScore(q, 0, true));
        assertEquals(200, scoring.calculateScore(q, 10_000, true));
    }

    @Test
    void zeroTimeLimit_doesNotDivideByZero_andGivesHalfOfThePoints() {
        assertEquals(500, scoring.calculateScore(question(0, 1000), 0, true));
    }
}
