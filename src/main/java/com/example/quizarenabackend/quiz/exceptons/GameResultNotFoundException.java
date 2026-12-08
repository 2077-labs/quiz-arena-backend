package com.example.quizarenabackend.quiz.exceptons;

import com.example.quizarenabackend.exceptions.FriendlyException;
import org.springframework.http.HttpStatus;

public class GameResultNotFoundException extends FriendlyException {
    private static final String CODE = "GAME_RESULT_NOT_FOUND";

    public GameResultNotFoundException(Long id) {
        super(CODE, "Nie znaleziono wyniku gry o id: " + id, HttpStatus.NOT_FOUND);
    }
}
