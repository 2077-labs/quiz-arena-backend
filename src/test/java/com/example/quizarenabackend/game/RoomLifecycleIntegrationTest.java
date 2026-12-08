package com.example.quizarenabackend.game;

import com.example.quizarenabackend.game.dtos.CreateRoomResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

// Short timeouts, so the tests do not have to wait for minutes (the properties live under quizarena.ws.*).
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "quizarena.ws.host-grace=600ms",
                "quizarena.ws.host-first-connect=600ms",
                "quizarena.ws.room-idle-timeout=2s",
                "quizarena.ws.inactive-room-sweep-interval=150ms"
        })
class RoomLifecycleIntegrationTest extends AbstractWsIntegrationTest {

    @Test
    void hostNeverConnects_roomIsRemoved() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));

        Thread.sleep(1200); // > host-first-connect

        TestClient late = connect();
        late.send(Map.of("type", "join", "roomCode", room.getRoomCode(), "nick", "Ala"));
        assertEquals("ROOM_NOT_FOUND", errorCode(late.nextOfType("error")));
    }

    @Test
    void hostDisconnects_playersAreNotified_andRoomClosesAfterGracePeriod() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");

        host.session.close();

        JsonNode status = ala.nextOfType("host_status");
        assertFalse(status.get("connected").asBoolean());
        assertNotNull(status.get("closesAt"));
        assertFalse(status.get("closesAt").isNull());

        JsonNode closed = ala.nextOfType("room_closed", 5);
        assertEquals("HOST_LEFT", closed.get("reason").asString());
    }

    @Test
    void hostReturnsWithinGracePeriod_roomSurvives() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");

        host.session.close();
        assertFalse(ala.nextOfType("host_status").get("connected").asBoolean());

        TestClient host2 = connect();
        host2.send(Map.of("type", "rejoin", "roomCode", room.getRoomCode(),
                "playerId", room.getPlayerId(), "token", room.getToken()));
        host2.nextOfType("rejoin_snapshot");
        assertTrue(ala.nextOfType("host_status").get("connected").asBoolean());

        Thread.sleep(1000); // longer than the grace period (600 ms), shorter than the idle timeout (2 s)

        TestClient bob = joinPlayer(room.getRoomCode(), "Bob"); // would fail with ROOM_NOT_FOUND if the room was closed
        assertNotNull(bob.playerId);
    }

    @Test
    void idleRoom_isClosedBySweeper() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        TestClient host = connectHost(room);

        JsonNode closed = host.nextOfType("room_closed", 6); // ~2 s idle timeout + sweep interval

        assertEquals("IDLE", closed.get("reason").asString());
    }

    @Test
    void hostLeavingAfterGameOver_doesNotCloseTheRoom_soPlayersCanStillSeeTheRanking() throws Exception {
        CreateRoomResponse room = createRoom(createQuiz(1, 10));
        TestClient host = connectHost(room);
        TestClient ala = joinPlayer(room.getRoomCode(), "Ala");
        host.send(Map.of("type", "start_game"));
        JsonNode q = ala.nextOfType("question").get("question");
        answer(ala, q, 0);  // correct
        answer(host, q, 1); // wrong, the round waits for the host too
        ala.nextOfType("round_result");
        host.send(Map.of("type", "next_question"));
        ala.nextOfType("game_over");

        host.session.close();
        Thread.sleep(1500); // longer than the host grace period (600 ms)

        // A finished room lives by its own TTL (10 min by default), nobody waits for the host anymore.
        assertEquals(0, countOfType(ala, "room_closed"));
        assertEquals(0, countOfType(ala, "host_status"));

        TestClient ala2 = connect();
        rejoinAs(ala2, ala, room.getRoomCode());
        JsonNode snapshot = ala2.nextOfType("rejoin_snapshot").get("snapshot");
        assertEquals("FINISHED", snapshot.get("roomState").asString());
        assertEquals("Ala", snapshot.get("leaderboard").get(0).get("nick").asString());
    }
}
