package vn.rikkei.jobmatch.application;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.jobmatch.common.BadRequestException;
import vn.rikkei.jobmatch.common.BusinessException;
import vn.rikkei.jobmatch.common.ResourceNotFoundException;
import vn.rikkei.jobmatch.job.Job;
import vn.rikkei.jobmatch.job.JobRepository;

@Service
@Transactional
public class ApplicationService {

    /** Mục 4.2.1: các bước chuyển hợp lệ. Trạng thái không có trong map (REJECTED, HIRED) là trạng thái cuối. */
    private static final Map<String, Set<String>> ALLOWED_TRANSITIONS = Map.of(
            "SUBMITTED", Set.of("REVIEWING", "REJECTED"),
            "REVIEWING", Set.of("REJECTED", "HIRED"));

    private static final Set<String> VALID_STATUSES = Set.of("SUBMITTED", "REVIEWING", "REJECTED", "HIRED");

    private final ApplicationRepository applicationRepository;
    private final JobRepository jobRepository;

    public ApplicationService(ApplicationRepository applicationRepository, JobRepository jobRepository) {
        this.applicationRepository = applicationRepository;
        this.jobRepository = jobRepository;
    }

    public ApplicationResponse apply(Long jobId, ApplyRequest req) {
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng id=" + jobId));
        // B3: chỉ tin đang mở mới nhận hồ sơ.
        if (!"OPEN".equalsIgnoreCase(job.getStatus())) {
            throw new BusinessException(HttpStatus.CONFLICT, "JOB_CLOSED", "Tin tuyển dụng đã đóng, không nhận hồ sơ");
        }
        String email = req.candidateEmail().trim().toLowerCase();
        if (applicationRepository.existsByJobIdAndCandidateEmailIgnoreCase(jobId, email)) {
            throw new BusinessException(HttpStatus.CONFLICT, "ALREADY_APPLIED", "Ứng viên đã nộp hồ sơ cho tin này");
        }
        JobApplication a = new JobApplication();
        a.setJob(job);
        a.setCandidateEmail(email);
        a.setStatus("SUBMITTED");
        a.setAppliedAt(LocalDateTime.now().withNano(0));
        return ApplicationResponse.from(applicationRepository.save(a));
    }

    /**
     * Chuyển trạng thái hồ sơ. Chuyển sang HIRED thì tin tuyển dụng của hồ sơ tự chuyển CLOSED
     * (cùng transaction: lỗi giữa chừng thì cả hai cùng rollback).
     */
    public ApplicationResponse updateStatus(Long id, String newStatus) {
        JobApplication a = applicationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hồ sơ id=" + id));
        String current = a.getStatus();
        if (!ALLOWED_TRANSITIONS.getOrDefault(current, Set.of()).contains(newStatus)) {
            throw new BusinessException(HttpStatus.CONFLICT, "INVALID_TRANSITION",
                    "Không thể chuyển hồ sơ từ " + current + " sang " + newStatus);
        }
        a.setStatus(newStatus);
        if ("HIRED".equals(newStatus)) {
            a.getJob().setStatus("CLOSED");
        }
        return ApplicationResponse.from(a);
    }

    /**
     * Hồ sơ của tin jobId, appliedAt tăng dần, bằng nhau thì id tăng dần.
     * status null/rỗng: không lọc; có giá trị thì trim + không phân biệt hoa thường (giống tham số level của /api/jobs).
     * Kiểm tra status trước (400) rồi mới tới tin (404).
     */
    @Transactional(readOnly = true)
    public List<ApplicationResponse> listByJob(Long jobId, String status) {
        String st = null;
        if (status != null && !status.isBlank()) {
            st = status.trim().toUpperCase(Locale.ROOT);
            if (!VALID_STATUSES.contains(st)) {
                throw new BadRequestException("status chỉ nhận SUBMITTED, REVIEWING, REJECTED, HIRED");
            }
        }
        if (!jobRepository.existsById(jobId)) {
            throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng id=" + jobId);
        }
        List<JobApplication> apps = st == null
                ? applicationRepository.findByJobIdOrderByAppliedAtAscIdAsc(jobId)
                : applicationRepository.findByJobIdAndStatusOrderByAppliedAtAscIdAsc(jobId, st);
        return apps.stream().map(ApplicationResponse::from).toList();
    }
}
