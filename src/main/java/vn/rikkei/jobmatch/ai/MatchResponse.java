package vn.rikkei.jobmatch.ai;

import java.util.List;

/** Kết quả POST /api/ai/match. title, company lấy từ CSDL; model lấy từ llm.model. */
public record MatchResponse(List<String> skills, String level, List<JobMatch> matches, String model) {

    public record JobMatch(Long jobId, String title, String company, int score, String reason) {
    }
}
