package com.example.quizarenabackend.game;

import com.example.quizarenabackend.game.dtos.CreateRoomRequest;
import com.example.quizarenabackend.game.dtos.CreateRoomResponse;
import com.example.quizarenabackend.quiz.QuizRepository;
import com.example.quizarenabackend.quiz.entities.AnswerOption;
import com.example.quizarenabackend.quiz.entities.Question;
import com.example.quizarenabackend.quiz.entities.Quiz;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

// Shared infrastructure for WebSocket integration tests.
@AutoConfigureTestRestTemplate
abstract class AbstractWsIntegrationTest {

    protected static final int DEFAULT_WAIT_SECONDS = 3;

    @LocalServerPort protected int port;
    @Autowired protected TestRestTemplate rest;
    @Autowired protected QuizRepository quizRepository;
    @Autowired protected ObjectMapper mapper;

    private final List<WebSocketSession> openSessions = new ArrayList<>();

    @AfterEach
    void closeSockets() {
        for (WebSocketSession s : openSessions) {
            try { s.close(); } catch (IOException ignored) { }
        }
    }

    protected Long createQuiz(int questionCount, int timeLimitSec) {
        Quiz quiz = new Quiz();
        quiz.setTitle("Quiz " + UUID.randomUUID());
        quiz.setDescription("Opis testowy");
        for (int i = 0; i < questionCount; i++) {
            Question question = new Question();
            question.setText("Pytanie " + i);
            question.setPosition(i);
            question.setTimeLimitSec(timeLimitSec);

            AnswerOption right = new AnswerOption();
            right.setText("Dobra");
            right.setCorrect(true);
            right.setPosition(0);

            AnswerOption wrong = new AnswerOption();
            wrong.setText("Zła");
            wrong.setPosition(1);

            question.addAnswerOption(right);
            question.addAnswerOption(wrong);
            quiz.addQuestion(question);
        }
        return quizRepository.save(quiz).getId();
    }

    protected CreateRoomResponse createRoom(Long quizId) {
        ResponseEntity<CreateRoomResponse> res = rest.postForEntity(
                "/api/rooms", new CreateRoomRequest(quizId, "Host"), CreateRoomResponse.class);
        assertEquals(HttpStatus.CREATED, res.getStatusCode());
        return res.getBody();
    }

    protected TestClient connect() throws Exception {
        TestClient client = new TestClient();
        client.session = new StandardWebSocketClient()
                .execute(client, "ws://localhost:" + port + "/ws")
                .get(5, TimeUnit.SECONDS);
        openSessions.add(client.session);
        return client;
    }

    // Connects as the host to the created room
    protected TestClient connectHost(CreateRoomResponse room) throws Exception {
        TestClient host = connect();
        host.playerId = room.getPlayerId();
        host.token = room.getToken();
        host.send(Map.of("type", "rejoin", "roomCode", room.getRoomCode(),
                "playerId", room.getPlayerId(), "token", room.getToken()));
        assertEquals("LOBBY", host.nextOfType("rejoin_snapshot").get("snapshot").get("roomState").asString());
        host.nextOfType("lobby_update");
        return host;
    }

    protected TestClient joinPlayer(String roomCode, String nick) throws Exception {
        TestClient client = connect();
        client.send(Map.of("type", "join", "roomCode", roomCode, "nick", nick));
        JsonNode joined = client.nextOfType("joined");
        client.playerId = joined.get("playerId").asString();
        client.token = joined.get("token").asString();
        client.nextOfType("lobby_update");
        return client;
    }

    protected void answer(TestClient client, JsonNode question, int optionIndex) throws IOException {
        client.send(Map.of(
                "type", "submit_answer",
                "questionId", question.get("questionId").asLong(),
                "optionId", question.get("options").get(optionIndex).get("id").asLong()));
    }

    // Sends "rejoin" on a NEW connection, using the credentials the player got earlier on another client.
    protected void rejoinAs(TestClient newConnection, TestClient previous, String roomCode) throws IOException {
        newConnection.send(Map.of("type", "rejoin", "roomCode", roomCode,
                "playerId", previous.playerId, "token", previous.token));
    }

    protected String errorCode(JsonNode errorMessage) {
        return errorMessage.get("error").get("code").asString();
    }

    // Retrieves number of messages of the given type in the client's inbox.
    protected int countOfType(TestClient client, String type) {
        return (int) client.inbox.stream()
                .filter(m -> type.equals(m.get("type").asString()))
                .count();
    }

    // A JSON array of strings (e.g. the "nicks" of lobby_update) as a list.
    protected List<String> strings(JsonNode array) {
        List<String> result = new ArrayList<>();
        for (JsonNode element : array) {
            result.add(element.asString());
        }
        return result;
    }

    // Nicks of a JSON array of { "nick": ..., "score": ... } leaderboard entries.
    protected List<String> leaderboardNicks(JsonNode leaderboard) {
        List<String> result = new ArrayList<>();
        for (JsonNode entry : leaderboard) {
            result.add(entry.get("nick").asString());
        }
        return result;
    }

    // Nicks of a JSON array of { "id": ..., "nick": ... } choices (one entry of the round distribution).
    protected List<String> choiceNicks(JsonNode choices) {
        return leaderboardNicks(choices);
    }

    protected class TestClient extends TextWebSocketHandler {
        final BlockingQueue<JsonNode> inbox = new LinkedBlockingQueue<>();
        WebSocketSession session;
        String playerId;
        String token;

        @Override
        protected void handleTextMessage(WebSocketSession s, TextMessage message) throws Exception {
            inbox.add(mapper.readTree(message.getPayload()));
        }

        void send(Map<String, ?> payload) throws IOException {
            session.sendMessage(new TextMessage(mapper.writeValueAsString(payload)));
        }

        // Sends the text as it is (for malformed-message tests).
        void sendRaw(String text) throws IOException {
            session.sendMessage(new TextMessage(text));
        }

        JsonNode nextOfType(String type) throws InterruptedException {
            return nextOfType(type, DEFAULT_WAIT_SECONDS);
        }

        JsonNode nextOfType(String type, long timeoutSeconds) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
            while (true) {
                long remaining = deadline - System.nanoTime();
                JsonNode message = remaining <= 0 ? null : inbox.poll(remaining, TimeUnit.NANOSECONDS);
                assertNotNull(message, "Nie doczekano się wiadomości typu '" + type + "' w ciągu " + timeoutSeconds + " s");
                if (type.equals(message.get("type").asString())) {
                    return message;
                }
            }
        }
    }
}
