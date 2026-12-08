package com.example.quizarenabackend.quiz;

import com.example.quizarenabackend.quiz.dtos.GameResultDto;
import com.example.quizarenabackend.quiz.dtos.GameResultsSearchEntryDto;
import com.example.quizarenabackend.quiz.entities.GameResult;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        uses = {QuizMapper.class}
)
public interface GameResultMapper {
    @Mapping(target = "quizTitle", source = "quiz.title")
    GameResultsSearchEntryDto toSearchEntryDto(GameResult gameResult);
    GameResultDto toDto(GameResult gameResult);
}
