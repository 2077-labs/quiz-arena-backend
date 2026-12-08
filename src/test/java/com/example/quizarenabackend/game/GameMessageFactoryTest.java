package com.example.quizarenabackend.game;

import com.example.quizarenabackend.game.dtos.CurrentQuestionDto;
import com.example.quizarenabackend.game.dtos.GameQuestionOptionDto;
import com.example.quizarenabackend.game.dtos.PlayerQuestionChoiceDto;
import com.example.quizarenabackend.game.dtos.RejoinSnapshotDto;
import com.example.quizarenabackend.game.dtos.RoundResultDto;
import com.example.quizarenabackend.game.entities.Answer;
import com.example.quizarenabackend.game.entities.Player;
import com.example.quizarenabackend.game.entities.Room;
import com.example.quizarenabackend.game.entities.RoomState;
import com.example.quizarenabackend.game.entities.Round;
import com.example.quizarenabackend.game.entities.RoundSummary;
import com.example.quizarenabackend.game.mappers.PlayerMapperImpl;
import com.example.quizarenabackend.quiz.QuizMapperImpl;
import com.example.quizarenabackend.quiz.dtos.RoundLeaderboardEntryDto;
import com.example.quizarenabackend.quiz.entities.AnswerOption;
import com.example.quizarenabackend.quiz.entities.Question;
import com.example.quizarenabackend.quiz.entities.Quiz;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit test without Spring: the factory gets the real (MapStruct generated) mappers.
 */
class GameMessageFactoryTest {

    private static final long QUESTION_ID = 100L;
    private static final long KRAKOW = 1001L;
    private static final long WARSAW = 1002L;   // the correct one
    private static final long GDANSK = 1003L;
    private static final long STARTED_AT = 1_000_000L;

    private final GameMessageFactory factory = new GameMessageFactory(new PlayerMapperImpl(), new QuizMapperImpl());

    private Question question;
    private Room room;
    private Player host;
    private Player ala;
    private Player bob;
    private Player cid;
    private Round round;

    @BeforeEach
    void setUp() {
        question = new Question();
        question.setId(QUESTION_ID);
        question.setText("Stolica Polski?");
        question.setTimeLimitSec(20);
        question.setPoints(1000);
        question.addAnswerOption(option(KRAKOW, "Kraków", false));
        question.addAnswerOption(option(WARSAW, "Warszawa", true));
        question.addAnswerOption(option(GDANSK, "Gdańsk", false));

        Quiz quiz = new Quiz();
        quiz.setTitle("Geografia");
        quiz.addQuestion(question);

        host = new Player("Host");
        ala = new Player("Ala");
        bob = new Player("Bob");
        cid = new Player("Cid");
        room = new Room("ABCD", quiz, host.getId());
        for (Player p : List.of(host, ala, bob, cid)) {
            room.getPlayers().put(p.getId(), p);
        }
        round = new Round(question, STARTED_AT);
    }

    @AfterEach
    void tearDown() {
        room.close();
    }

    private AnswerOption option(long id, String text, boolean correct) {
        AnswerOption option = new AnswerOption();
        option.setId(id);
        option.setText(text);
        option.setCorrect(correct);
        return option;
    }

    private List<String> nicks(List<PlayerQuestionChoiceDto> choices) {
        return choices.stream().map(PlayerQuestionChoiceDto::getNick).toList();
    }

    // participants and leaderboard

    @Test
    void participants_areEveryoneInTheRoom_includingTheHost_inJoinOrder() {
        assertEquals(List.of(host, ala, bob, cid), factory.participants(room));
    }

    @Test
    void leaderboard_isSortedByScoreDescending_tiesKeepTheJoinOrder_hostIncluded() {
        host.setScore(50);
        ala.setScore(100);
        bob.setScore(300);
        cid.setScore(100);

        List<RoundLeaderboardEntryDto> board = factory.leaderboard(room);

        assertEquals(List.of("Bob", "Ala", "Cid", "Host"), board.stream().map(RoundLeaderboardEntryDto::getNick).toList());
        assertEquals(List.of(300, 100, 100, 50), board.stream().map(RoundLeaderboardEntryDto::getScore).toList());
    }

    // question

    @Test
    void question_mapsTheRoundToTheDtoSentToPlayers() {
        room.setQuestionIndex(0);

        CurrentQuestionDto dto = factory.question(room, round, 1_000_500L);

        assertEquals(QUESTION_ID, dto.getQuestionId());
        assertEquals(0, dto.getIndex());
        assertEquals(1, dto.getTotalQuestions());
        assertEquals("Stolica Polski?", dto.getText());
        assertEquals(List.of(KRAKOW, WARSAW, GDANSK),
                dto.getOptions().stream().map(GameQuestionOptionDto::getId).toList());
        assertEquals(List.of("Kraków", "Warszawa", "Gdańsk"),
                dto.getOptions().stream().map(GameQuestionOptionDto::getText).toList());
        assertEquals(STARTED_AT + 20_000, dto.getEndsAt());
        assertEquals(1_000_500L, dto.getServerNow());
    }

    @Test
    void optionSentToPlayers_hasNoFieldRevealingTheCorrectAnswer() {
        // A structural guard: if somebody adds "correct" to the DTO, players would see the answer before the round ends.
        assertThrows(NoSuchFieldException.class, () -> GameQuestionOptionDto.class.getDeclaredField("correct"));
    }

    // round summary (shared by everybody)

    @Test
    void summarize_groupsPlayersByTheOptionTheyChose_andOmitsOptionsNobodyChose() {
        round.submit(ala.getId(), new Answer(WARSAW, STARTED_AT + 2_000, true, 900));
        round.submit(bob.getId(), new Answer(KRAKOW, STARTED_AT + 3_000, false, 0));
        // Cid and the host did not answer

        RoundSummary summary = factory.summarize(room, round);

        assertEquals(QUESTION_ID, summary.questionId());
        assertEquals(List.of(WARSAW), summary.correctOptionIds());
        assertEquals(Set.of(KRAKOW, WARSAW), summary.distribution().keySet(), "Gdańsk: nikt go nie wybrał, więc go nie ma");
        assertEquals(List.of("Ala"), nicks(summary.distribution().get(WARSAW)));
        assertEquals(ala.getId(), summary.distribution().get(WARSAW).get(0).getId());
        assertEquals(List.of("Bob"), nicks(summary.distribution().get(KRAKOW)));
    }

    @Test
    void summarize_countsTheHostsAnswerLikeAnyoneElses() {
        round.submit(host.getId(), new Answer(WARSAW, STARTED_AT + 1_000, true, 950));
        round.submit(ala.getId(), new Answer(WARSAW, STARTED_AT + 2_000, true, 900));

        RoundSummary summary = factory.summarize(room, round);

        assertEquals(Set.of("Host", "Ala"), Set.copyOf(nicks(summary.distribution().get(WARSAW))));
    }

    @Test
    void summarize_ignoresAnswersOfPlayersWhoAreNotInTheRoom() {
        round.submit("ghost-id", new Answer(WARSAW, STARTED_AT + 2_000, true, 900));
        round.submit(ala.getId(), new Answer(KRAKOW, STARTED_AT + 3_000, false, 0));

        RoundSummary summary = factory.summarize(room, round);

        assertEquals(Set.of(KRAKOW), summary.distribution().keySet());
    }

    @Test
    void summarize_listsEveryCorrectOption_whenTheQuizHasMoreThanOne() {
        question.getAnswerOptions().get(2).setCorrect(true); // Gdańsk is correct as well

        RoundSummary summary = factory.summarize(room, round);

        assertEquals(List.of(WARSAW, GDANSK), summary.correctOptionIds());
    }

    @Test
    void summarize_leaderboardReflectsTheCurrentScores() {
        ala.setScore(900);
        bob.setScore(1200);

        RoundSummary summary = factory.summarize(room, round);

        assertEquals("Bob", summary.leaderboard().get(0).getNick());
        assertEquals(1200, summary.leaderboard().get(0).getScore());
        assertEquals("Ala", summary.leaderboard().get(1).getNick());
    }

    // result for one recipient

    @Test
    void resultFor_isPersonalisedForEveryRecipient() {
        round.submit(ala.getId(), new Answer(WARSAW, STARTED_AT + 2_000, true, 900));
        round.submit(bob.getId(), new Answer(KRAKOW, STARTED_AT + 3_000, false, 0));
        round.submit(host.getId(), new Answer(WARSAW, STARTED_AT + 1_000, true, 950));
        RoundSummary summary = factory.summarize(room, round);

        RoundResultDto forAla = factory.resultFor(summary, round, ala);
        RoundResultDto forBob = factory.resultFor(summary, round, bob);
        RoundResultDto forCid = factory.resultFor(summary, round, cid);
        RoundResultDto forHost = factory.resultFor(summary, round, host);

        assertEquals(Boolean.TRUE, forAla.getAnsweredCorrectly());
        assertEquals(900, forAla.getPointsEarned());
        assertEquals(Boolean.FALSE, forBob.getAnsweredCorrectly());
        assertEquals(0, forBob.getPointsEarned());
        assertNull(forCid.getAnsweredCorrectly(), "Cid nie odpowiedział");
        assertEquals(0, forCid.getPointsEarned());
        assertEquals(Boolean.TRUE, forHost.getAnsweredCorrectly(), "Host odpowiadał jak każdy uczestnik");
        assertEquals(950, forHost.getPointsEarned());
    }

    @Test
    void resultFor_sharesTheSummaryDataBetweenRecipients() {
        round.submit(ala.getId(), new Answer(WARSAW, STARTED_AT + 2_000, true, 900));
        RoundSummary summary = factory.summarize(room, round);

        RoundResultDto forAla = factory.resultFor(summary, round, ala);
        RoundResultDto forBob = factory.resultFor(summary, round, bob);

        assertEquals(QUESTION_ID, forAla.getQuestionId());
        assertSame(summary.leaderboard(), forAla.getLeaderboard(), "Ranking liczony raz dla wszystkich");
        assertSame(forAla.getLeaderboard(), forBob.getLeaderboard());
        assertSame(forAla.getDistribution(), forBob.getDistribution());
        assertEquals(forAla.getCorrectOptionIds(), forBob.getCorrectOptionIds());
    }

    // rejoin snapshot

    @Test
    void snapshot_inLobby_hasNoQuestionNoResultAndAnEmptyLeaderboard() {
        host.setConnected(true);

        RejoinSnapshotDto snapshot = factory.snapshot(room, ala);

        assertEquals(RoomState.LOBBY, snapshot.getRoomState());
        assertNull(snapshot.getQuestion());
        assertNull(snapshot.getLastResult());
        assertFalse(snapshot.isAlreadyAnswered());
        assertTrue(snapshot.getLeaderboard().isEmpty());
        assertTrue(snapshot.isHostConnected());
    }

    @Test
    void snapshot_duringAQuestion_containsTheQuestion_andFlagsWhoAlreadyAnswered() {
        room.setState(RoomState.QUESTION);
        room.setQuestionIndex(0);
        room.setRound(round);
        round.submit(ala.getId(), new Answer(WARSAW, STARTED_AT + 2_000, true, 900));

        RejoinSnapshotDto forAla = factory.snapshot(room, ala);
        RejoinSnapshotDto forBob = factory.snapshot(room, bob);

        assertEquals(RoomState.QUESTION, forAla.getRoomState());
        assertNotNull(forAla.getQuestion());
        assertEquals(QUESTION_ID, forAla.getQuestion().getQuestionId());
        assertNull(forAla.getLastResult());
        assertTrue(forAla.isAlreadyAnswered());
        assertFalse(forBob.isAlreadyAnswered());
        assertEquals(4, forAla.getLeaderboard().size(), "W rankingu są wszyscy uczestnicy, z hostem");
    }

    @Test
    void snapshot_inResultState_containsThePersonalisedResultOfTheLastRound() {
        room.setState(RoomState.RESULT);
        room.setQuestionIndex(0);
        room.setRound(round);
        round.submit(ala.getId(), new Answer(WARSAW, STARTED_AT + 2_000, true, 900));
        ala.setScore(900); // as if endRound already added the points
        round.setRoundSummary(factory.summarize(room, round)); // endRound stores the summary in the round

        RejoinSnapshotDto snapshot = factory.snapshot(room, ala);

        assertEquals(RoomState.RESULT, snapshot.getRoomState());
        assertNull(snapshot.getQuestion());
        assertNotNull(snapshot.getLastResult());
        assertEquals(Boolean.TRUE, snapshot.getLastResult().getAnsweredCorrectly());
        assertEquals(900, snapshot.getLastResult().getPointsEarned());
        assertEquals(900, snapshot.getMyScore());
        assertSame(round.getRoundSummary().leaderboard(), snapshot.getLastResult().getLeaderboard(),
                "Snapshot pokazuje dokładnie ten sam wynik, który dostali pozostali");
    }

    @Test
    void snapshot_afterTheGame_hasTheFinalLeaderboard() {
        room.setState(RoomState.FINISHED);
        ala.setScore(500);
        bob.setScore(800);

        RejoinSnapshotDto snapshot = factory.snapshot(room, ala);

        assertEquals(RoomState.FINISHED, snapshot.getRoomState());
        assertNull(snapshot.getQuestion());
        assertNull(snapshot.getLastResult());
        assertEquals("Bob", snapshot.getLeaderboard().get(0).getNick());
    }

    @Test
    void snapshot_ofTheHost_carriesHisOwnScoreAndAnsweredFlag() {
        room.setState(RoomState.QUESTION);
        room.setQuestionIndex(0);
        room.setRound(round);
        round.submit(host.getId(), new Answer(WARSAW, STARTED_AT + 1_000, true, 950));
        host.setScore(300);

        RejoinSnapshotDto snapshot = factory.snapshot(room, host);

        assertTrue(snapshot.isAlreadyAnswered());
        assertEquals(300, snapshot.getMyScore());
    }

    @Test
    void snapshot_reportsWhetherTheHostIsConnected() {
        host.setConnected(false);
        assertFalse(factory.snapshot(room, ala).isHostConnected());

        host.setConnected(true);
        assertTrue(factory.snapshot(room, ala).isHostConnected());
    }
}
