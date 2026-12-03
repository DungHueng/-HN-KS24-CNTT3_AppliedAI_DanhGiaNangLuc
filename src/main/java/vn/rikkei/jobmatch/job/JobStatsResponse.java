package vn.rikkei.jobmatch.job;

import java.util.List;

/** Kết quả GET /api/jobs/stats. */
public record JobStatsResponse(List<LevelStat> byLevel) {

    public record LevelStat(String level, long openJobs, long applications) {
    }
}
