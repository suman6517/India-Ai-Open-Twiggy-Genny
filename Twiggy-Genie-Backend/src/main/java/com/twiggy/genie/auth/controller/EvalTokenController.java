package com.twiggy.genie.auth.controller;

import com.twiggy.genie.auth.dto.EvalTokenRequest;
import com.twiggy.genie.auth.dto.EvalTokenResponse;
import com.twiggy.genie.auth.dto.EvalSessionResponse;
import com.twiggy.genie.auth.service.EvalTokenService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/eval")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "twiggy.eval.enabled", havingValue = "true")
public class EvalTokenController {

    private final EvalTokenService evalTokenService;

    @PostMapping("/token")
    public ResponseEntity<EvalTokenResponse> issue(@Valid @RequestBody EvalTokenRequest request) {
        return ResponseEntity.ok(evalTokenService.issue(request));
    }

    @PostMapping("/session")
    public ResponseEntity<EvalSessionResponse> issueSession(@Valid @RequestBody EvalTokenRequest request) {
        return ResponseEntity.ok(evalTokenService.issueSession(request));
    }
}
