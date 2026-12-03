package vn.rikkei.jobmatch.ai;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body của POST /api/ai/match. Sai -> 400 VALIDATION_FAILED, kiểm tra trước khi gọi LLM.
 * cv: bắt buộc, không chỉ khoảng trắng, 50..6000 ký tự; độ dài tối thiểu tính sau khi bỏ khoảng trắng đầu/cuối.
 * limit: không bắt buộc (mặc định 3), 1..5.
 */
public record MatchRequest(
        @NotBlank(message = "cv là bắt buộc và không được chỉ chứa khoảng trắng")
        @Size(max = 6000, message = "cv tối đa 6000 ký tự")
        @Pattern(regexp = "(?s)\\s*\\S.{48,}\\S\\s*",
                message = "cv phải có ít nhất 50 ký tự (không tính khoảng trắng đầu/cuối)")
        String cv,
        @Min(value = 1, message = "limit nhỏ nhất là 1")
        @Max(value = 5, message = "limit lớn nhất là 5")
        Integer limit) {

    public static final int DEFAULT_LIMIT = 3;

    public int limitOrDefault() {
        return limit == null ? DEFAULT_LIMIT : limit;
    }
}
