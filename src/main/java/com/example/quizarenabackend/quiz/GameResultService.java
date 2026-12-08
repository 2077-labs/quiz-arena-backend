package com.example.quizarenabackend.quiz;

import com.example.quizarenabackend.dtos.PageableResponse;
import com.example.quizarenabackend.quiz.dtos.GameResultDto;
import com.example.quizarenabackend.quiz.dtos.GameResultsSearchEntryDto;
import com.example.quizarenabackend.quiz.dtos.GetGameResultsRequest;
import com.example.quizarenabackend.quiz.entities.GameResult;
import com.example.quizarenabackend.quiz.exceptons.GameResultNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GameResultService {
    private final GameResultRepository gameResultRepository;
    private final GameResultMapper gameResultMapper;

    public PageableResponse<GameResultsSearchEntryDto> getGameResults(GetGameResultsRequest request, Pageable pageable) {
        Specification<GameResult> spec = Specification.unrestricted();
        spec = spec.and(GameResultsSpecification.hasNickLike(request.getNick()));
        spec = spec.and(GameResultsSpecification.hasRoomCodeLike(request.getRoomCode()));
        spec = spec.and(GameResultsSpecification.hasQuizTitleLike(request.getQuizTitle()));

        var page = gameResultRepository.findAll(spec, pageable);
        return PageableResponse.of(page.map(gameResultMapper::toSearchEntryDto));
    }

    public GameResultDto getGameResultById(Long id) {
        var gameResult = gameResultRepository.findByIdWithQuizData(id)
                .orElseThrow(() -> new GameResultNotFoundException(id));
        var allParticipantsGameResults = gameResultRepository.findByRoomSessionId(gameResult.getRoomSessionId())
                .stream()
                .toList();
        var leaderboard = GameResult.buildLeaderboard(allParticipantsGameResults);
        var mappedDto = gameResultMapper.toDto(gameResult);
        mappedDto.setLeaderboard(leaderboard);

        return mappedDto;
    }
}
