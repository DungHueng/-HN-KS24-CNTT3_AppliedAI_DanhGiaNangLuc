package vn.rikkei.jobmatch.job;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.jobmatch.common.BadRequestException;
import vn.rikkei.jobmatch.common.PageResponse;
import vn.rikkei.jobmatch.common.ResourceNotFoundException;

@Service
@Transactional(readOnly = true)
public class JobService {

    /** Thứ tự cố định của thống kê; luôn đủ 4 cấp độ. */
    static final List<String> LEVELS = List.of("INTERN", "FRESHER", "JUNIOR", "MIDDLE");

    private final JobRepository jobRepository;

    public JobService(JobRepository jobRepository) {
        this.jobRepository = jobRepository;
    }

    public PageResponse<JobResponse> search(String level, String skill, int page, int size) {
        if (page < 0 || size < 1 || size > 50) {
            throw new BadRequestException("page phải >= 0, size từ 1 đến 50");
        }
        String lv = level == null || level.isBlank() ? null : level.trim().toUpperCase();
        String skillPattern = skill == null || skill.isBlank() ? null : toSkillPattern(skill);
        PageRequest p = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "postedAt", "id"));
        return PageResponse.from(jobRepository.search(lv, skillPattern, p).map(JobResponse::from));
    }

    /**
     * "SQL" -> "%,sql,%". Escape ! % _ bằng '!' để ký tự người dùng nhập không thành ký tự đại diện của LIKE.
     * Dùng '!' thay cho '\' vì trong MySQL chuỗi '\' là literal chưa đóng.
     */
    static String toSkillPattern(String skill) {
        String s = skill.trim().toLowerCase(Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return "%," + s + ",%";
    }

    /**
     * Mục 4.2.3: 2 truy vấn group by (không tải toàn bộ bản ghi), rồi ghép vào danh sách 4 cấp độ cố định;
     * cấp độ không có dòng nào trong kết quả group by thì nhận 0.
     */
    public JobStatsResponse stats() {
        Map<String, Long> open = toMap(jobRepository.countOpenJobsByLevel());
        Map<String, Long> apps = toMap(jobRepository.countApplicationsByLevel());
        return new JobStatsResponse(LEVELS.stream()
                .map(lv -> new JobStatsResponse.LevelStat(lv, open.getOrDefault(lv, 0L), apps.getOrDefault(lv, 0L)))
                .toList());
    }

    private static Map<String, Long> toMap(List<LevelCount> rows) {
        return rows.stream().filter(r -> r.level() != null)
                .collect(Collectors.toMap(r -> r.level().trim().toUpperCase(Locale.ROOT), LevelCount::count, Long::sum));
    }

    public JobResponse getById(Long id) {
        return jobRepository.findById(id).map(JobResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng id=" + id));
    }
}
