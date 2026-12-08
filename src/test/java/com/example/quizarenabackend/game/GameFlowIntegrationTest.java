package com.example.quizarenabackend.game;

import com.example.quizarenabackend.game.dtos.CreateRoomResponse;
import com.example.quizarenabackend.quiz.GameResultRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Main game flow: host and players join, play a quiz, and the results are saved. Also tests some error cases.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GameFlowIntegrationTest extends AbstractWsIntegrationTest {

    @Autowired private GameResultRepository gameResultRepository;
    @Autowired
    private RoomService roomService;

    @Test
    void fullGame_hostAndTwoPlayers_twoQuestions_endsWithGameOverAndSavesResults() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(2, 10));
        var relatedRoomWithinService = roomService.getRoom(room.getRoomCode());
        assertTrue(relatedRoomWithinService.isPresent(), "The room should be present in the RoomService after creation");
        var relatedRoomSessionId = relatedRoomWithinService.get().getRoomSessionId();
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");
        TestClient bob = joinPlayer(room.getRoomCode(), "Bob");

        // Question 1
        host.send(Map.of("type", "start_game"));
        JsonNode q1 = ala.nextOfType("question").get("question");
        bob.nextOfType("question");
        host.nextOfType("question");

        assertEquals(0, q1.get("index").asInt());
        assertEquals(2, q1.get("totalQuestions").asInt());
        assertEquals(2, q1.get("options").size());
        for (JsonNode option : q1.get("options")) {
            assertNull(option.get("correct"), "Poprawna odpowiedź nie może być wysłana graczom przed końcem rundy");
        }

        answer(ala, q1, 0);  // correct
        answer(bob, q1, 1);  // wrong
        answer(host, q1, 1); // wrong; the round waits for the host as well
        ala.nextOfType("answer_ack");
        bob.nextOfType("answer_ack");
        host.nextOfType("answer_ack");

        // Everybody answered, so the round ends without waiting for the 10 s timer
        JsonNode alaResult = ala.nextOfType("round_result").get("roundResult");
        JsonNode bobResult = bob.nextOfType("round_result").get("roundResult");
        JsonNode hostResult = host.nextOfType("round_result").get("roundResult");

        long rightId = q1.get("options").get(0).get("id").asLong();
        long wrongId = q1.get("options").get(1).get("id").asLong();
        assertEquals(rightId, alaResult.get("correctOptionIds").get(0).asLong());
        assertTrue(alaResult.get("answeredCorrectly").asBoolean());
        assertTrue(alaResult.get("pointsEarned").asInt() >= 500);
        assertFalse(bobResult.get("answeredCorrectly").asBoolean());
        assertEquals(0, bobResult.get("pointsEarned").asInt());
        assertFalse(hostResult.get("answeredCorrectly").asBoolean());

        // The distribution tells who chose which option, though only options that have been chosen by at least one
        // participant are included.
        JsonNode distribution = alaResult.get("distribution");
        assertEquals(2, distribution.size());
        assertEquals(List.of("Ala"), choiceNicks(distribution.get(String.valueOf(rightId))));
        assertEquals(ala.playerId, distribution.get(String.valueOf(rightId)).get(0).get("id").asString());
        assertEquals(Set.of("Bob", "Host"), new HashSet<>(choiceNicks(distribution.get(String.valueOf(wrongId)))));

        // The host is in the ranking; Host and Bob are tied on 0 points and keep the join order (Host joined first)
        JsonNode board = alaResult.get("leaderboard");
        assertEquals(List.of("Ala", "Host", "Bob"), leaderboardNicks(board));
        assertTrue(board.get(0).get("score").asInt() > 0);
        assertEquals(0, board.get(1).get("score").asInt());
        assertEquals(0, board.get(2).get("score").asInt());

        // Question 2
        host.send(Map.of("type", "next_question"));
        JsonNode q2 = ala.nextOfType("question").get("question");
        bob.nextOfType("question");
        host.nextOfType("question");
        assertEquals(1, q2.get("index").asInt());

        answer(ala, q2, 0);
        answer(bob, q2, 0);
        answer(host, q2, 0);
        ala.nextOfType("round_result");
        bob.nextOfType("round_result");
        host.nextOfType("round_result");

        // The end
        host.send(Map.of("type", "next_question"));
        JsonNode over = ala.nextOfType("game_over");
        bob.nextOfType("game_over");
        host.nextOfType("game_over");

        assertEquals(3, over.get("leaderboard").size());
        assertEquals("Ala", over.get("leaderboard").get(0).get("nick").asString());

       var relatedGameResultCount = gameResultRepository.findAll().stream()
                .filter(r -> room.getRoomCode().equals(r.getRoomCode()) && relatedRoomSessionId.equals(r.getRoomSessionId()))
                .count();
        assertEquals(3, relatedGameResultCount, "Wyniki wszystkich uczestników (z hostem) powinny trafić do historii");
    }

    @Test
    void startGame_byNonHost_returnsNotHost() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");

        ala.send(Map.of("type", "start_game"));

        assertEquals("NOT_HOST", errorCode(ala.nextOfType("error")));
    }

    @Test
    void startGame_withNoOtherPlayers_works_becauseTheHostIsAParticipant() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        TestClient host = connectHost(room);

        host.send(Map.of("type", "start_game"));
        JsonNode q = host.nextOfType("question").get("question");
        answer(host, q, 0);

        JsonNode result = host.nextOfType("round_result").get("roundResult");
        assertTrue(result.get("answeredCorrectly").asBoolean());
        assertEquals(List.of("Host"), leaderboardNicks(result.get("leaderboard")));
    }

    @Test
    void gameAction_beforeJoiningAnyRoom_returnsRoomNotFound() throws Exception {
        TestClient stranger = connect();

        stranger.send(Map.of("type", "start_game"));

        assertEquals("ROOM_NOT_FOUND", errorCode(stranger.nextOfType("error")));
    }

    @Test
    void submitAnswer_inLobby_returnsInvalidRoomState() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");

        ala.send(Map.of("type", "submit_answer", "questionId", 1, "optionId", 1));

        assertEquals("INVALID_ROOM_STATE", errorCode(ala.nextOfType("error")));
    }

    @Test
    void submitAnswer_forDifferentQuestionOrOption_isRejected() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");
        host.send(Map.of("type", "start_game"));
        JsonNode q = ala.nextOfType("question").get("question");

        ala.send(Map.of("type", "submit_answer", "questionId", 987654321L, "optionId", 1));
        assertEquals("QUESTION_MISMATCH", errorCode(ala.nextOfType("error")));

        ala.send(Map.of("type", "submit_answer", "questionId", q.get("questionId").asLong(), "optionId", 987654321L));
        assertEquals("INVALID_OPTION", errorCode(ala.nextOfType("error")));
    }

    @Test
    void host_answersLikeAnyParticipant_andIsRanked() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");
        host.send(Map.of("type", "start_game"));
        JsonNode q = host.nextOfType("question").get("question");
        ala.nextOfType("question");

        answer(host, q, 0); // correct
        host.nextOfType("answer_ack");
        answer(ala, q, 1);  // wrong, the last answer ends the round

        JsonNode result = host.nextOfType("round_result").get("roundResult");
        assertTrue(result.get("answeredCorrectly").asBoolean());
        assertTrue(result.get("pointsEarned").asInt() > 0);
        assertEquals(List.of("Host", "Ala"), leaderboardNicks(result.get("leaderboard")));
    }

    @Test
    void duplicateAnswer_isAcknowledgedAgain_butScoredOnce() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");
        TestClient bob = joinPlayer(room.getRoomCode(), "Bob");
        host.send(Map.of("type", "start_game"));
        JsonNode q = ala.nextOfType("question").get("question");
        bob.nextOfType("question");

        answer(ala, q, 0);
        answer(ala, q, 0); // double click / retry
        ala.nextOfType("answer_ack");
        ala.nextOfType("answer_ack");
        answer(bob, q, 1);
        answer(host, q, 1); // the last participant answers, which ends the round

        JsonNode result = ala.nextOfType("round_result").get("roundResult");
        int earned = result.get("pointsEarned").asInt();
        assertTrue(earned > 0);

        int alaScore = -1;
        for (JsonNode entry : result.get("leaderboard")) {
            if ("Ala".equals(entry.get("nick").asString())) {
                alaScore = entry.get("score").asInt();
            }
        }
        assertEquals(earned, alaScore, "Punkty nie mogą się podwoić");

        long rightId = q.get("options").get(0).get("id").asLong();
        assertEquals(List.of("Ala"), choiceNicks(result.get("distribution").get(String.valueOf(rightId))),
                "Ala jest w rozkładzie tylko raz");
    }

    @Test
    void roundEndsByTimer_whenNobodyAnswers() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 1)); // 1 s question
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");
        host.send(Map.of("type", "start_game"));
        ala.nextOfType("question");

        JsonNode result = ala.nextOfType("round_result", 5).get("roundResult"); // 1 s + 0.5 s of tolerance

        assertTrue(result.get("answeredCorrectly") == null || result.get("answeredCorrectly").isNull());
        assertEquals(0, result.get("pointsEarned").asInt());
        assertEquals(0, result.get("distribution").size(), "Nikt nie odpowiedział, więc rozkład jest pusty");
        assertEquals(0, result.get("leaderboard").get(0).get("score").asInt());
    }

    @Test
    void roundEndsEarly_whenTheOnlyMissingParticipantDisconnects() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 30)); // the timer would need 30 s
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");
        TestClient bob = joinPlayer(room.getRoomCode(), "Bob");
        host.send(Map.of("type", "start_game"));
        JsonNode q = bob.nextOfType("question").get("question");
        ala.nextOfType("question");

        answer(host, q, 0);
        answer(bob, q, 0);
        host.nextOfType("answer_ack");
        bob.nextOfType("answer_ack");
        ala.session.close(); // the only participant who has not answered is gone

        JsonNode result = bob.nextOfType("round_result").get("roundResult");
        assertTrue(result.get("answeredCorrectly").asBoolean());
    }

    @Test
    void rejoinDuringQuestion_returnsSnapshotWithAnsweredFlag() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 30));
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");
        TestClient bob = joinPlayer(room.getRoomCode(), "Bob");
        host.send(Map.of("type", "start_game"));
        JsonNode q = ala.nextOfType("question").get("question");
        bob.nextOfType("question");
        answer(ala, q, 0);
        ala.nextOfType("answer_ack");

        ala.session.close();
        TestClient ala2 = connect();
        rejoinAs(ala2, ala, room.getRoomCode());

        JsonNode snapshot = ala2.nextOfType("rejoin_snapshot").get("snapshot");
        assertEquals("QUESTION", snapshot.get("roomState").asString());
        assertTrue(snapshot.get("alreadyAnswered").asBoolean());
        assertEquals(q.get("questionId").asLong(), snapshot.get("question").get("questionId").asLong());
        assertTrue(snapshot.get("hostConnected").asBoolean());
        for (JsonNode option : snapshot.get("question").get("options")) {
            assertNull(option.get("correct"));
        }
    }

    @Test
    void rejoinDuringResult_returnsLastRoundResult() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(2, 30));
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");
        host.send(Map.of("type", "start_game"));
        JsonNode q = ala.nextOfType("question").get("question");
        answer(ala, q, 0);
        answer(host, q, 1); // both participants answered -> RESULT
        ala.nextOfType("round_result");

        ala.session.close();
        TestClient ala2 = connect();
        rejoinAs(ala2, ala, room.getRoomCode());

        JsonNode snapshot = ala2.nextOfType("rejoin_snapshot").get("snapshot");
        assertEquals("RESULT", snapshot.get("roomState").asString());
        JsonNode last = snapshot.get("lastResult");
        assertNotNull(last);
        assertTrue(last.get("answeredCorrectly").asBoolean());
        assertEquals(snapshot.get("myScore").asInt(), last.get("pointsEarned").asInt());
    }
}
