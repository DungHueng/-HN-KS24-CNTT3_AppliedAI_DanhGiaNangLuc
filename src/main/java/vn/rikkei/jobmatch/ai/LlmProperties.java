package vn.rikkei.jobmatch.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cấu hình LLM, đọc từ application.properties (llm.*), giá trị lấy từ biến môi trường
 * LLM_BASE_URL, LLM_API_KEY, LLM_MODEL, LLM_TIMEOUT_SECONDS. Không ghi khoá API vào mã nguồn.
 */
@ConfigurationProperties(prefix = "llm")
public record LlmProperties(String baseUrl, String apiKey, String model, Integer timeoutSeconds) {

    public LlmProperties {
        if (timeoutSeconds == null || timeoutSeconds < 1) {
            timeoutSeconds = 20;
        }
    }

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    /** Không in khoá API khi log hoặc debug đối tượng cấu hình. */
    @Override
    public String toString() {
        return "LlmProperties[baseUrl=" + baseUrl + ", model=" + model + ", timeoutSeconds=" + timeoutSeconds
                + ", apiKey=" + (hasApiKey() ? "***" : "<chưa đặt>") + "]";
    }
}
