package com.example.quizarenabackend.game.entities;

import com.example.quizarenabackend.quiz.entities.Question;
import com.example.quizarenabackend.quiz.entities.Quiz;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class RoomTest {

    private Room room;

    @BeforeEach
    void setUp() {
        Quiz quiz = new Quiz();
        quiz.getQuestions().add(new Question());
        quiz.getQuestions().add(new Question());
        room = new Room("ABCD", quiz, "host-id");
    }

    @AfterEach
    void tearDown() {
        room.close();
    }

    @Test
    void execute_runsOnADedicatedThreadNamedAfterTheRoom() throws Exception {
        AtomicReference<String> threadName = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);

        room.execute(() -> {
            threadName.set(Thread.currentThread().getName());
            done.countDown();
        });

        assertTrue(done.await(2, TimeUnit.SECONDS));
        assertEquals("room-ABCD", threadName.get());
    }

    @Test
    void execute_runsTasksInSubmissionOrder_onASingleThread() throws Exception {
        List<Integer> order = new ArrayList<>();      // not thread-safe on purpose: only the room thread touches it
        Set<String> threads = new HashSet<>();
        CountDownLatch done = new CountDownLatch(20);

        for (int i = 0; i < 20; i++) {
            int n = i;
            room.execute(() -> {
                order.add(n);
                threads.add(Thread.currentThread().getName());
                done.countDown();
            });
        }

        assertTrue(done.await(2, TimeUnit.SECONDS));
        assertEquals(java.util.stream.IntStream.range(0, 20).boxed().toList(), order);
        assertEquals(1, threads.size());
    }

    @Test
    void execute_exceptionInATask_doesNotKillTheRoomThread() throws Exception {
        CountDownLatch secondTaskRan = new CountDownLatch(1);

        room.execute(() -> {
            throw new IllegalStateException("boom");
        });
        room.execute(secondTaskRan::countDown);

        assertTrue(secondTaskRan.await(2, TimeUnit.SECONDS), "Kolejne zadanie musi się wykonać mimo błędu poprzedniego");
    }

    @Test
    void schedule_runsTheTaskAfterTheDelay() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        long start = System.nanoTime();

        room.schedule(done::countDown, 150);

        assertTrue(done.await(2, TimeUnit.SECONDS));
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        assertTrue(elapsedMs >= 100, "Zadanie wykonało się za wcześnie: " + elapsedMs + " ms");
    }

    @Test
    void schedule_aCancelledTimerNeverRuns() throws Exception {
        AtomicBoolean ran = new AtomicBoolean();

        ScheduledFuture<?> timer = room.schedule(() -> ran.set(true), 200);
        Room.cancel(timer);
        Thread.sleep(500);

        assertTrue(timer.isCancelled());
        assertFalse(ran.get());
    }

    @Test
    void cancel_acceptsNull() {
        assertDoesNotThrow(() -> Room.cancel(null));
    }

    @Test
    void close_dropsTimersThatAreStillPending() throws Exception {
        AtomicBoolean ran = new AtomicBoolean();

        room.schedule(() -> ran.set(true), 300);
        room.close();
        Thread.sleep(600);

        assertFalse(ran.get(), "Po zamknięciu pokoju timery nie mogą się odpalać");
    }

    @Test
    void afterClose_scheduleReturnsNull_andExecuteDoesNotThrow() {
        room.close();

        assertNull(room.schedule(() -> { }, 10));
        assertDoesNotThrow(() -> room.execute(() -> { }));
    }

    @Test
    void hasNextQuestion_followsTheQuestionIndex() {
        assertTrue(room.hasNextQuestion());   // index -1, 2 questions
        room.setQuestionIndex(0);
        assertTrue(room.hasNextQuestion());
        room.setQuestionIndex(1);
        assertFalse(room.hasNextQuestion());
    }

    @Test
    void isHost_comparesThePlayerIdWithTheHostId() {
        Player host = new Player("Host");
        Player other = new Player("Ala");
        Room hosted = new Room("WXYZ", new Quiz(), host.getId());

        assertTrue(hosted.isHost(host));
        assertFalse(hosted.isHost(other));
        hosted.close();
    }

    @Test
    void touch_movesTheLastActivityForward() throws Exception {
        long before = room.getLastActivityAt();
        Thread.sleep(5);

        room.touch();

        assertTrue(room.getLastActivityAt() > before);
    }
}
