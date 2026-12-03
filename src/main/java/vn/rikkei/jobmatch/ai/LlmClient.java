package vn.rikkei.jobmatch.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vn.rikkei.jobmatch.common.BusinessException;

/**
 * Mục 4.3.2 – gọi LLM qua API Chat Completions kiểu OpenAI:
 * POST {llm.base-url}/chat/completions, Authorization: Bearer {llm.api-key}, Content-Type: application/json.
 * Trả về chuỗi choices[0].message.content (chưa kiểm tra nội dung; AiMatchService kiểm tra).
 *
 * Lỗi được đổi sang BusinessException (định dạng ApiError chung):
 * 504 LLM_TIMEOUT – quá llm.timeout-seconds; 502 LLM_ERROR – chưa cấu hình khoá, lỗi kết nối, HTTP 4xx/5xx/429;
 * 502 LLM_BAD_RESPONSE – phản hồi không có choices[0].message.content dạng chuỗi.
 * Không bao giờ ghi khoá API hay nội dung CV vào log/thông báo lỗi.
 */
@Component
public class LlmClient {

    public static final String LLM_TIMEOUT = "LLM_TIMEOUT";
    public static final String LLM_ERROR = "LLM_ERROR";
    public static final String LLM_BAD_RESPONSE = "LLM_BAD_RESPONSE";

    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);

    private final LlmProperties props;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public LlmClient(LlmProperties props, ObjectMapper objectMapper) {
        this.props = props;
        this.objectMapper = objectMapper;
        int timeoutMs = props.timeoutSeconds() * 1000;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeoutMs);
        factory.setReadTimeout(timeoutMs);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    /**
     * Gửi một tin system (vai trò, quy tắc, định dạng) và một tin user (dữ liệu người dùng).
     * Dữ liệu người dùng chỉ được nằm trong userContent.
     */
    public String complete(String systemPrompt, String userContent) {
        if (!props.hasApiKey()) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY, LLM_ERROR,
                    "Dịch vụ AI chưa được cấu hình (thiếu biến môi trường LLM_API_KEY)");
        }
        Map<String, Object> body = Map.of(
                "model", props.model(),
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userContent)),
                "temperature", 0,
                "response_format", Map.of("type", "json_object"));

        String raw;
        try {
            raw = restClient.post()
                    .uri(chatCompletionsUrl())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + props.apiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        int code = res.getStatusCode().value();
                        log.warn("LLM trả HTTP {}", code);
                        throw new BusinessException(HttpStatus.BAD_GATEWAY, LLM_ERROR, code == 429
                                ? "Dịch vụ AI đang quá tải hoặc hết hạn mức (HTTP 429), thử lại sau"
                                : "Dịch vụ AI trả lỗi HTTP " + code);
                    })
                    .body(String.class);
        } catch (BusinessException e) {
            throw e;
        } catch (ResourceAccessException e) {
            if (isTimeout(e)) {
                log.warn("LLM quá thời gian chờ {} giây", props.timeoutSeconds());
                throw new BusinessException(HttpStatus.GATEWAY_TIMEOUT, LLM_TIMEOUT,
                        "Dịch vụ AI không phản hồi trong " + props.timeoutSeconds() + " giây");
            }
            log.warn("Không kết nối được LLM: {}", e.getClass().getSimpleName());
            throw new BusinessException(HttpStatus.BAD_GATEWAY, LLM_ERROR, "Không kết nối được dịch vụ AI");
        } catch (RestClientException e) {
            log.warn("Lỗi khi gọi LLM: {}", e.getClass().getSimpleName());
            throw new BusinessException(HttpStatus.BAD_GATEWAY, LLM_ERROR, "Lỗi khi gọi dịch vụ AI");
        }
        return extractContent(raw);
    }

    String chatCompletionsUrl() {
        String base = props.baseUrl() == null ? "" : props.baseUrl().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/chat/completions";
    }

    /** Đọc choices[0].message.content (mẫu Phụ lục 3). */
    private String extractContent(String raw) {
        JsonNode content;
        try {
            content = objectMapper.readTree(raw == null ? "" : raw)
                    .path("choices").path(0).path("message").path("content");
        } catch (IOException e) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY, LLM_BAD_RESPONSE, "Dịch vụ AI trả dữ liệu không phải JSON");
        }
        if (!content.isTextual() || content.asText().isBlank()) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY, LLM_BAD_RESPONSE,
                    "Dịch vụ AI trả thiếu choices[0].message.content");
        }
        return content.asText();
    }

    private static boolean isTimeout(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SocketTimeoutException || t instanceof HttpTimeoutException) {
                return true;
            }
        }
        return false;
    }
}
