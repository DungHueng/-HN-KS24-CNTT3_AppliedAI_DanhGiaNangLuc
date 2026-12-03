package vn.rikkei.jobmatch.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Body của PATCH /api/applications/{id}/status. Sai giá trị -> 400 VALIDATION_FAILED (GlobalExceptionHandler). */
public record UpdateStatusRequest(
        @NotBlank(message = "status là bắt buộc")
        @Pattern(regexp = "SUBMITTED|REVIEWING|REJECTED|HIRED",
                message = "status chỉ nhận SUBMITTED, REVIEWING, REJECTED, HIRED")
        String status) {
}
