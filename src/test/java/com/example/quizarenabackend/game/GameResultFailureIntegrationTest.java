package com.example.quizarenabackend.game;

import com.example.quizarenabackend.game.dtos.CreateRoomResponse;
import com.example.quizarenabackend.quiz.GameResultRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

/** Saving the game history is not necessary: a database failure must not break the end of the game. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GameResultFailureIntegrationTest extends AbstractWsIntegrationTest {

    @MockitoBean
    private GameResultRepository gameResultRepository;

    @Test
    void gameOver_isStillDelivered_whenSavingTheHistoryFails() throws Exception {
        doThrow(new RuntimeException("db down")).when(gameResultRepository).saveAll(any());

        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");
        host.send(Map.of("type", "start_game"));
        JsonNode q = ala.nextOfType("question").get("question");
        answer(ala, q, 0);
        answer(host, q, 1);
        ala.nextOfType("round_result");

        host.send(Map.of("type", "next_question"));

        JsonNode over = ala.nextOfType("game_over");
        assertEquals("Ala", over.get("leaderboard").get(0).get("nick").asString());
        host.nextOfType("game_over");
        verify(gameResultRepository).saveAll(any());
    }
}
