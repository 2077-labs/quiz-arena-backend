package com.example.quizarenabackend;

import com.example.quizarenabackend.quiz.GameResultRepository;
import com.example.quizarenabackend.quiz.QuizRepository;
import com.example.quizarenabackend.quiz.entities.AnswerOption;
import com.example.quizarenabackend.quiz.entities.GameResult;
import com.example.quizarenabackend.quiz.entities.Question;
import com.example.quizarenabackend.quiz.entities.Quiz;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Profile("!test")
public class DataSeeder implements CommandLineRunner {
    private final QuizRepository quizRepository;
    private final GameResultRepository gameResultRepository;

    @Override
    @Transactional
    public void run(String... args) throws Exception {
        if (quizRepository.count() != 0) {
            System.out.println("Quizy już istnieją w bazie danych, pomijam tworzenie testowego quizu.");
            return;
        }
        Quiz quiz = new Quiz();
        quiz.setTitle("Quiz Testowy (Live)");
        quiz.setDescription("To jest testowy quiz stworzony automatycznie przy starcie aplikacji. Możesz go usunąć lub edytować.");

        Question q1 = new Question();
        q1.setText("Ile to 2 + 2?");
        q1.setPosition(0);

        AnswerOption a1 = new AnswerOption();
        a1.setText("3");
        a1.setPosition(0);

        AnswerOption a2 = new AnswerOption();
        a2.setText("4");
        a2.setCorrect(true);
        a2.setPosition(1);

        List.of(a1, a2).forEach(q1::addAnswerOption);
        quiz.addQuestion(q1);

        quizRepository.save(quiz);
        System.out.println("Dodano testowy quiz o ID: " + quiz.getId());

        if (gameResultRepository.count() != 0) {
            System.out.println("Wyniki gier już istnieją w bazie danych, pomijam tworzenie testowego wyniku gry.");
            return;
        }

        Instant now = Instant.now();

        String s1Id = UUID.randomUUID().toString();
        Instant t1 = now.minus(1, ChronoUnit.HOURS);
        GameResult g1 = createResult(quiz, "ABCD", s1Id, t1, "Kuba", 1500);
        GameResult g2 = createResult(quiz, "ABCD", s1Id, t1, "Ala", 950);
        GameResult g3 = createResult(quiz, "ABCD", s1Id, t1, "Janek", 400);

        String s2Id = UUID.randomUUID().toString();
        Instant t2 = now.minus(2, ChronoUnit.DAYS);
        GameResult g4 = createResult(quiz, "XYZ1", s2Id, t2, "Kasia", 2100);
        GameResult g5 = createResult(quiz, "XYZ1", s2Id, t2, "Tomek", 1800);
        GameResult g6 = createResult(quiz, "XYZ1", s2Id, t2, "Marek", 1200);
        GameResult g7 = createResult(quiz, "XYZ1", s2Id, t2, "Zosia", 900);

        String s3Id = UUID.randomUUID().toString();
        Instant t3 = now.minus(5, ChronoUnit.DAYS);
        GameResult g8 = createResult(quiz, "QWER", s3Id, t3, "Adam", 3000);
        GameResult g9 = createResult(quiz, "QWER", s3Id, t3, "Ewa", 2500);
        GameResult g10 = createResult(quiz, "QWER", s3Id, t3, "Piotr", 100);

        gameResultRepository.saveAll(List.of(g1, g2, g3, g4, g5, g6, g7, g8, g9, g10));
    }

    private GameResult createResult(Quiz quiz, String code, String sessionId, Instant time, String nick, int score) {
        GameResult gr = new GameResult();
        gr.setQuiz(quiz);
        gr.setRoomCode(code);
        gr.setRoomSessionId(sessionId);
        gr.setPlayedAt(time);
        gr.setNick(nick);
        gr.setScore(score);
        return gr;
    }
}
