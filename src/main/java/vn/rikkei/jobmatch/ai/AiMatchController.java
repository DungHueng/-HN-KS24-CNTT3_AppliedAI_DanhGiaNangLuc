package vn.rikkei.jobmatch.ai;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai")
public class AiMatchController {

    private final AiMatchService aiMatchService;

    public AiMatchController(AiMatchService aiMatchService) {
        this.aiMatchService = aiMatchService;
    }

    /** Mục 4.3: @Valid chạy trước khi vào service -> request sai không bao giờ gọi LLM. */
    @PostMapping("/match")
    public MatchResponse match(@Valid @RequestBody MatchRequest req) {
        return aiMatchService.match(req);
    }
}
