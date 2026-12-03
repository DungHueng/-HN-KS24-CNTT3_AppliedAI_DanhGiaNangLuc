package vn.rikkei.jobmatch.job;

/** Một dòng kết quả "group by level" của JPQL (constructor expression). */
public record LevelCount(String level, Long count) {
}
