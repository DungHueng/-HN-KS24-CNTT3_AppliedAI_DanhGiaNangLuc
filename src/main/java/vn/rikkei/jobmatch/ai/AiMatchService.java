package vn.rikkei.jobmatch.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vn.rikkei.jobmatch.common.BusinessException;
import vn.rikkei.jobmatch.job.Job;
import vn.rikkei.jobmatch.job.JobRepository;

/**
 * Nghiệp vụ POST /api/ai/match:
 * 1. Lấy tin OPEN từ CSDL (tối đa 50, mới nhất). Tin CLOSED không bao giờ được gửi cho LLM.
 * 2. Gọi LLM một lần: tin system cố định (MatchPrompt.SYSTEM) + tin user chỉ chứa dữ liệu JSON.
 * 3. Không tin output của LLM: kiểm tra cấu trúc, loại phần tử sai, làm sạch chuỗi, sắp xếp, cắt theo limit.
 * 4. title, company lấy từ CSDL; model lấy từ cấu hình.
 */
@Service
public class AiMatchService {

    static final Set<String> LEVELS = Set.of("INTERN", "FRESHER", "JUNIOR", "MIDDLE");
    static final int MAX_SKILLS = 30;
    static final int MAX_SKILL_LEN = 60;
    static final int MAX_REASON_LEN = 300;

    private static final Logger log = LoggerFactory.getLogger(AiMatchService.class);

    private final JobRepository jobRepository;
    private final LlmClient llmClient;
    private final LlmProperties props;
    private final ObjectMapper objectMapper;

    public AiMatchService(JobRepository jobRepository, LlmClient llmClient, LlmProperties props, ObjectMapper objectMapper) {
        this.jobRepository = jobRepository;
        this.llmClient = llmClient;
        this.props = props;
        this.objectMapper = objectMapper;
    }

    public MatchResponse match(MatchRequest req) {
        int limit = req.limitOrDefault();
        List<Job> openJobs = jobRepository.findTop50ByStatusOrderByPostedAtDescIdDesc("OPEN");
        String content = llmClient.complete(MatchPrompt.SYSTEM,
                MatchPrompt.userMessage(objectMapper, req.cv(), limit, openJobs));
        return parseAndValidate(content, openJobs, limit);
    }

    MatchResponse parseAndValidate(String content, List<Job> openJobs, int limit) {
        JsonNode root = readJson(content);
        if (!root.isObject()) {
            throw badResponse("không phải đối tượng JSON");
        }

        // skills: bắt buộc là mảng; chỉ giữ phần tử chuỗi, làm sạch, bỏ trùng (không phân biệt hoa thường).
        JsonNode skillsNode = root.get("skills");
        if (skillsNode == null || !skillsNode.isArray()) {
            throw badResponse("thiếu mảng skills");
        }
        Map<String, String> skills = new LinkedHashMap<>();
        for (JsonNode s : skillsNode) {
            if (s.isTextual()) {
                String v = clean(s.asText(), MAX_SKILL_LEN);
                if (!v.isEmpty() && skills.size() < MAX_SKILLS) {
                    skills.putIfAbsent(v.toLowerCase(Locale.ROOT), v);
                }
            }
        }

        // level: bắt buộc thuộc 4 giá trị.
        JsonNode levelNode = root.get("level");
        String level = levelNode != null && levelNode.isTextual() ? levelNode.asText().trim().toUpperCase(Locale.ROOT) : "";
        if (!LEVELS.contains(level)) {
            throw badResponse("level không hợp lệ");
        }

        // matches: bắt buộc là mảng; phần tử sai (jobId lạ / không thuộc tin OPEN đã gửi, score ngoài 0..100,
        // reason rỗng) bị loại riêng, không làm hỏng cả kết quả.
        JsonNode matchesNode = root.get("matches");
        if (matchesNode == null || !matchesNode.isArray()) {
            throw badResponse("thiếu mảng matches");
        }
        Map<Long, Job> allowed = openJobs.stream().collect(Collectors.toMap(Job::getId, Function.identity()));
        Map<Long, MatchResponse.JobMatch> best = new LinkedHashMap<>();
        int dropped = 0;
        for (JsonNode m : matchesNode) {
            MatchResponse.JobMatch jm = toMatch(m, allowed);
            if (jm == null) {
                dropped++;
                continue;
            }
            best.merge(jm.jobId(), jm, (a, b) -> a.score() >= b.score() ? a : b);
        }
        if (dropped > 0) {
            log.warn("Loại {} phần tử matches không hợp lệ từ LLM", dropped);
        }
        List<MatchResponse.JobMatch> matches = new ArrayList<>(best.values());
        matches.sort(Comparator.comparingInt(MatchResponse.JobMatch::score).reversed()
                .thenComparing(MatchResponse.JobMatch::jobId));
        if (matches.size() > limit) {
            matches = matches.subList(0, limit);
        }
        return new MatchResponse(List.copyOf(new LinkedHashSet<>(skills.values())), level, List.copyOf(matches),
                props.model());
    }

    private MatchResponse.JobMatch toMatch(JsonNode m, Map<Long, Job> allowed) {
        if (m == null || !m.isObject()) {
            return null;
        }
        JsonNode idNode = m.get("jobId");
        JsonNode scoreNode = m.get("score");
        JsonNode reasonNode = m.get("reason");
        if (idNode == null || !idNode.isIntegralNumber() || !idNode.canConvertToLong()) {
            return null;
        }
        Job job = allowed.get(idNode.asLong());
        if (job == null) {
            return null; // jobId bịa hoặc tin không nằm trong danh sách OPEN đã gửi
        }
        if (scoreNode == null || !scoreNode.isNumber()) {
            return null;
        }
        double score = scoreNode.asDouble();
        if (Double.isNaN(score) || score < 0 || score > 100) {
            return null;
        }
        String reason = reasonNode != null && reasonNode.isTextual() ? clean(reasonNode.asText(), MAX_REASON_LEN) : "";
        if (reason.isEmpty()) {
            return null;
        }
        return new MatchResponse.JobMatch(job.getId(), job.getTitle(), job.getCompany(), (int) Math.round(score), reason);
    }

    private JsonNode readJson(String content) {
        String s = content == null ? "" : content.trim();
        // Phòng khi mô hình vẫn bọc ```json ... ``` dù đã yêu cầu JSON thuần.
        if (s.startsWith("```")) {
            s = s.replaceFirst("^```[a-zA-Z]*\\s*", "").replaceFirst("\\s*```\\s*$", "");
        }
        try {
            JsonNode n = objectMapper.readTree(s);
            if (n == null || n.isMissingNode()) {
                throw badResponse("rỗng");
            }
            return n;
        } catch (IOException e) {
            throw badResponse("không phải JSON hợp lệ");
        }
    }

    /** Bỏ ký tự điều khiển, gộp khoảng trắng, cắt độ dài. */
    static String clean(String s, int max) {
        String v = s.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s+", " ").trim();
        return v.length() > max ? v.substring(0, max).trim() : v;
    }

    private static BusinessException badResponse(String detail) {
        log.warn("Output LLM không hợp lệ: {}", detail);
        return new BusinessException(HttpStatus.BAD_GATEWAY, LlmClient.LLM_BAD_RESPONSE,
                "Dịch vụ AI trả kết quả sai định dạng (" + detail + ")");
    }
}
