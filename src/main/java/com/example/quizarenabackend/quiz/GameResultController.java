package com.example.quizarenabackend.quiz;

import com.example.quizarenabackend.dtos.ErrorDto;
import com.example.quizarenabackend.dtos.PageableResponse;
import com.example.quizarenabackend.quiz.dtos.GameResultDto;
import com.example.quizarenabackend.quiz.dtos.GameResultsSearchEntryDto;
import com.example.quizarenabackend.quiz.dtos.GetGameResultsRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/game-results")
@Tag(name = "Wyniki gier", description = "Zarządzanie wynikami gier")
public class GameResultController {
    private final GameResultService gameResultService;

    private static class GameResultsSearchEntryPageableResponse extends PageableResponse<GameResultsSearchEntryDto> {
    }
    @GetMapping
    @Operation(summary = "Pobieranie wyników gier", description = "Zwraca wyniki gier na podstawie przesłanych parametrów. Wyniki są stronicowane.")
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "Wyniki gier zostały pomyślnie pobrane",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = GameResultsSearchEntryPageableResponse.class))
            )
    })
    public ResponseEntity<PageableResponse<GameResultsSearchEntryDto>> getGameResults(
            @ParameterObject Pageable pageable,
            @Valid GetGameResultsRequest request
            ) {
        return ResponseEntity.ok(gameResultService.getGameResults(request, pageable));
    }

    @Operation(summary = "Pobieranie wyniku gry po ID", description = "Zwraca wynik gry na podstawie przesłanego ID.")
    @ApiResponses(value = {
            @ApiResponse(
                    responseCode = "200",
                    description = "Wynik gry został pomyślnie pobrany",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = GameResultDto.class))
            ),
            @ApiResponse(
                    responseCode = "404",
                    description = "Nie znaleziono wyniku gry o podanym ID",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorDto.class))
            )
    })
    @GetMapping("/{id}")
    public ResponseEntity<GameResultDto> getGameResultById(@PathVariable Long id) {
        return ResponseEntity.ok(gameResultService.getGameResultById(id));
    }
}
