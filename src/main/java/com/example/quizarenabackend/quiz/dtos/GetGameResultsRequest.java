package com.example.quizarenabackend.quiz.dtos;

import com.example.quizarenabackend.game.RoomService;
import lombok.Data;
import org.hibernate.validator.constraints.Length;

@Data
public class GetGameResultsRequest {
    @Length(min = 1, max = RoomService.MAX_NICK_LENGTH, message = "Nick must be between 1 and " + RoomService.MAX_NICK_LENGTH + " characters long")
    private String nick;
    @Length(min = RoomService.CODE_LENGTH, max = RoomService.CODE_LENGTH, message = "Room code must be exactly " + RoomService.CODE_LENGTH + " characters long")
    private String roomCode;
    private String quizTitle;
}
