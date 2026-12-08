package com.example.quizarenabackend.game;

import com.example.quizarenabackend.game.dtos.CreateRoomResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Edge cases of the game protocol: timing, idempotence, wrong states, bad input, session replacement.
*/
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GameEdgeCasesIntegrationTest extends AbstractWsIntegrationTest {

    // Late answers and the idempotence of ending the round

    @Test
    void lateAnswer_afterTheRoundEnded_isRejected() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 1)); // 1 s question
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");
        host.send(Map.of("type", "start_game"));
        JsonNode q = ala.nextOfType("question").get("question");
        ala.nextOfType("round_result", 5); // nobody answered, the timer ended the round

        answer(ala, q, 0);

        assertEquals("INVALID_ROOM_STATE", errorCode(ala.nextOfType("error")));
    }

    @Test
    void roundResult_isSentExactlyOnce_evenThoughTheTimerWasScheduled() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 1)); // the timer would fire after ~1.5 s
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");
        TestClient bob = joinPlayer(room.getRoomCode(), "Bob");
        host.send(Map.of("type", "start_game"));
        JsonNode q = ala.nextOfType("question").get("question");
        bob.nextOfType("question");

        answer(ala, q, 0);
        answer(bob, q, 0);
        answer(host, q, 0); // the last answer ends the round immediately
        ala.nextOfType("round_result");
        bob.nextOfType("round_result");
        host.nextOfType("round_result");

        Thread.sleep(2500); // well after the moment the timer would have fired

        assertEquals(0, countOfType(ala, "round_result"), "Drugi round_result dla Ali");
        assertEquals(0, countOfType(bob, "round_result"), "Drugi round_result dla Boba");
        assertEquals(0, countOfType(host, "round_result"), "Drugi round_result dla hosta");
    }

    // Wrong states

    @Test
    void join_whileTheGameIsRunning_isRejected() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");
        host.send(Map.of("type", "start_game"));
        ala.nextOfType("question");

        TestClient late = connect();
        late.send(Map.of("type", "join", "roomCode", room.getRoomCode(), "nick", "Cid"));

        assertEquals("INVALID_ROOM_STATE", errorCode(late.nextOfType("error")));
    }

    @Test
    void nextQuestion_whileAQuestionIsRunning_isRejected() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(2, 10));
        TestClient host = connectHost(room);
        joinPlayer(room.getRoomCode(), "Ala");
        host.send(Map.of("type", "start_game"));
        host.nextOfType("question");

        host.send(Map.of("type", "next_question"));

        assertEquals("INVALID_ROOM_STATE", errorCode(host.nextOfType("error")));
    }

    @Test
    void startGame_twice_theSecondOneIsRejected() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        TestClient host = connectHost(room);
        joinPlayer(room.getRoomCode(), "Ala");

        host.send(Map.of("type", "start_game"));
        host.nextOfType("question");
        host.send(Map.of("type", "start_game"));

        assertEquals("INVALID_ROOM_STATE", errorCode(host.nextOfType("error")));
    }

    @Test
    void join_twiceOnTheSameConnection_isRejected() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");

        ala.send(Map.of("type", "join", "roomCode", room.getRoomCode(), "nick", "Ala2"));

        assertEquals("OCCUPIED_SESSION", errorCode(ala.nextOfType("error")));
    }

    @Test
    void rejoin_onAConnectionThatAlreadyJoined_isRejected() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");

        rejoinAs(ala, ala, room.getRoomCode());

        assertEquals("OCCUPIED_SESSION", errorCode(ala.nextOfType("error")));
    }

    // Input validation

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "123456789012345678901"}) // empty, blank, 21 characters
    void join_withInvalidNick_isRejected(String nick) throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        TestClient c = connect();

        c.send(Map.of("type", "join", "roomCode", room.getRoomCode(), "nick", nick));

        assertEquals("INVALID_NICK", errorCode(c.nextOfType("error")));
    }

    @Test
    void join_acceptsTheRoomCodeInAnyCaseAndTrimsTheNick() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        connectHost(room);
        TestClient c = connect();

        c.send(Map.of("type", "join",
                "roomCode", " " + room.getRoomCode().toLowerCase(Locale.ROOT) + " ",
                "nick", "  Ala  "));

        assertEquals(room.getRoomCode(), c.nextOfType("joined").get("roomCode").asString());
        // the host is listed first, then the new player with the trimmed nick
        assertEquals(List.of("Host", "Ala"), strings(c.nextOfType("lobby_update").get("nicks")));
    }

    @Test
    void join_withoutRoomCode_returnsRoomNotFound() throws Exception {
        TestClient c = connect();

        c.sendRaw("{\"type\":\"join\",\"nick\":\"Ala\"}");

        assertEquals("ROOM_NOT_FOUND", errorCode(c.nextOfType("error")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "this is not json",
            "{\"type\":\"fly_to_moon\"}",
            "{\"nick\":\"Ala\"}",
            "{\"type\":\"submit_answer\",\"questionId\":\"abc\",\"optionId\":1}"
    })
    void malformedMessage_returnsAnErrorAndKeepsTheConnectionOpen(String raw) throws Exception {
        TestClient c = connect();

        c.sendRaw(raw);

        assertEquals("MALFORMED_MESSAGE", errorCode(c.nextOfType("error")));

        // The connection is still usable
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        c.send(Map.of("type", "join", "roomCode", room.getRoomCode(), "nick", "Ala"));
        c.nextOfType("joined");
    }

    // Replacing a live session with rejoin

    @Test
    void rejoinWhileTheOldConnectionIsAlive_replacesItWithoutRemovingThePlayer() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");

        TestClient ala2 = connect();
        rejoinAs(ala2, ala, room.getRoomCode());
        assertEquals("LOBBY", ala2.nextOfType("rejoin_snapshot").get("snapshot").get("roomState").asString());

        await().atMost(3, TimeUnit.SECONDS).until(() -> !ala.session.isOpen()); // the server closed the old one
        Thread.sleep(300);

        // Closing the old connection must not be treated as Ala leaving the lobby: every lobby_update the host
        // received lists both the host and Ala.
        for (JsonNode message : host.inbox) {
            if ("lobby_update".equals(message.get("type").asString())) {
                assertEquals(2, message.get("nicks").size(), "Ala nie może zniknąć po zamknięciu starej sesji");
            }
        }
    }

    @Test
    void afterSessionReplacement_thePlayerStaysActive_andCanAnswerOnTheNewConnection() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 30));
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");
        TestClient bob = joinPlayer(room.getRoomCode(), "Bob");
        host.send(Map.of("type", "start_game"));
        JsonNode q = ala.nextOfType("question").get("question");
        bob.nextOfType("question");

        TestClient ala2 = connect();
        rejoinAs(ala2, ala, room.getRoomCode());
        ala2.nextOfType("rejoin_snapshot");
        await().atMost(3, TimeUnit.SECONDS).until(() -> !ala.session.isOpen());

        // If closing the old connection wrongly marked Ala as disconnected, the round would end right now
        answer(host, q, 0);
        answer(bob, q, 0);
        host.nextOfType("answer_ack");
        bob.nextOfType("answer_ack");
        Thread.sleep(700);
        assertEquals(0, countOfType(bob, "round_result"), "Runda nie powinna się skończyć, Ala nadal gra");

        answer(ala2, q, 0);
        ala2.nextOfType("answer_ack");
        assertTrue(bob.nextOfType("round_result").get("roundResult").get("answeredCorrectly").asBoolean());
    }

    // Isolation of rooms

    @Test
    void rooms_areIsolated_andNicksAreUniqueOnlyWithinARoom() throws Exception {
        Long quizId = createQuiz(1, 10);
        CreateRoomResponse roomA = createRoom(quizId);
        CreateRoomResponse roomB = createRoom(quizId);
        assertNotEquals(roomA.getRoomCode(), roomB.getRoomCode());

        TestClient hostA = connectHost(roomA);
        TestClient hostB = connectHost(roomB);
        TestClient alaA = joinPlayer(roomA.getRoomCode(), "Ala");
        TestClient alaB = joinPlayer(roomB.getRoomCode(), "Ala"); // the same nick in another room is fine

        hostA.send(Map.of("type", "start_game"));
        alaA.nextOfType("question");
        Thread.sleep(300);

        assertEquals(0, countOfType(hostB, "question"), "Pytanie z pokoju A dotarło do hosta pokoju B");
        assertEquals(0, countOfType(alaB, "question"), "Pytanie z pokoju A dotarło do gracza z pokoju B");
    }
}
