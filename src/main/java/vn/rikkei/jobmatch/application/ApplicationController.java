package vn.rikkei.jobmatch.application;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ApplicationController {

    private final ApplicationService applicationService;

    public ApplicationController(ApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @PostMapping("/api/jobs/{jobId}/applications")
    public ResponseEntity<ApplicationResponse> apply(@PathVariable Long jobId, @Valid @RequestBody ApplyRequest req) {
        ApplicationResponse res = applicationService.apply(jobId, req);
        return ResponseEntity.created(URI.create("/api/applications/" + res.id())).body(res);
    }

    /**
     * Hồ sơ của một tin, sắp appliedAt tăng dần (bằng nhau thì id). status không bắt buộc.
     * 400 BAD_REQUEST nếu status lạ; 404 NOT_FOUND nếu không có tin; tin chưa có hồ sơ: 200 [].
     */
    @GetMapping("/api/jobs/{jobId}/applications")
    public List<ApplicationResponse> listByJob(@PathVariable Long jobId,
                                               @RequestParam(required = false) String status) {
        return applicationService.listByJob(jobId, status);
    }

    /** Mục 4.2.1: chuyển trạng thái hồ sơ. 200 + hồ sơ; 400 VALIDATION_FAILED; 404 NOT_FOUND; 409 INVALID_TRANSITION. */
    @PatchMapping("/api/applications/{id}/status")
    public ApplicationResponse updateStatus(@PathVariable Long id, @Valid @RequestBody UpdateStatusRequest req) {
        return applicationService.updateStatus(id, req.status());
    }
}
