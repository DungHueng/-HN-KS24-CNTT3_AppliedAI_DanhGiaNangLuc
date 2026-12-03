package vn.rikkei.jobmatch.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import vn.rikkei.jobmatch.common.BusinessException;

/**
 * Mục 4.3.2 – LlmClient với một HTTP server giả (com.sun.net.httpserver có sẵn trong JDK), không gọi LLM thật.
 * Kiểm tra: URL, header, body gửi đi; đọc choices[0].message.content; timeout thật; lỗi HTTP/429; phản hồi sai.
 */
class LlmClientTest {

    private static final String KEY = "test-secret-key-123";
    private final ObjectMapper om = new ObjectMapper();
    private HttpServer server;
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<String> auth = new AtomicReference<>();
    private final AtomicReference<String> contentType = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicInteger hits = new AtomicInteger();
    private volatile int status = 200;
    private volatile String reply = "";
    private volatile long delayMs = 0;
    private int port;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            hits.incrementAndGet();
            path.set(ex.getRequestURI().getPath());
            auth.set(ex.getRequestHeaders().getFirst("Authorization"));
            contentType.set(ex.getRequestHeaders().getFirst("Content-Type"));
            body.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] out = reply.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, out.length == 0 ? -1 : out.length);
            if (out.length > 0) {
                try (OutputStream os = ex.getResponseBody()) {
                    os.write(out);
                }
            }
            ex.close();
        });
        server.start();
        port = server.getAddress().getPort();
    }

    private boolean stopped;

    @AfterEach
    void stop() {
        if (!stopped) {
            server.stop(0);
        }
    }

    private LlmClient client(String key, int timeoutSeconds) {
        String base = "http://127.0.0.1:" + port + "/v1beta/openai/";
        return new LlmClient(new LlmProperties(base, key, "gemini-2.5-flash", timeoutSeconds), om);
    }

    private static String completion(String content) {
        return "{\"id\":\"x\",\"object\":\"chat.completion\",\"model\":\"gemini-2.5-flash\",\"choices\":[{\"index\":0,"
                + "\"message\":{\"role\":\"assistant\",\"content\":" + new ObjectMapper().valueToTree(content) + "},"
                + "\"finish_reason\":\"stop\"}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5}}";
    }

    @Test
    void guiDungUrlHeaderBody_vaDocChoices0MessageContent() throws Exception {
        reply = completion("{\"skills\":[],\"level\":\"INTERN\",\"matches\":[]}");
        String out = client(KEY, 5).complete("SYSTEM PROMPT", "{\"cv\":\"du lieu nguoi dung\"}");

        assertThat(out).isEqualTo("{\"skills\":[],\"level\":\"INTERN\",\"matches\":[]}");
        assertThat(path.get()).isEqualTo("/v1beta/openai/chat/completions"); // bỏ "/" thừa cuối base-url
        assertThat(auth.get()).isEqualTo("Bearer " + KEY);
        assertThat(contentType.get()).startsWith("application/json");

        JsonNode sent = om.readTree(body.get());
        assertThat(sent.get("model").asText()).isEqualTo("gemini-2.5-flash");
        assertThat(sent.get("messages")).hasSize(2);
        assertThat(sent.at("/messages/0/role").asText()).isEqualTo("system");
        assertThat(sent.at("/messages/0/content").asText()).isEqualTo("SYSTEM PROMPT");
        assertThat(sent.at("/messages/1/role").asText()).isEqualTo("user");
        assertThat(sent.at("/messages/1/content").asText()).isEqualTo("{\"cv\":\"du lieu nguoi dung\"}");
        assertThat(sent.at("/response_format/type").asText()).isEqualTo("json_object");
        assertThat(sent.get("temperature").asInt()).isZero();
    }

    @Test
    void quaThoiGianCho_504LlmTimeout_dungTimeoutCauHinh() {
        delayMs = 3000;
        reply = completion("{}");
        long t0 = System.nanoTime();
        BusinessException e = assertThrows(BusinessException.class, () -> client(KEY, 1).complete("s", "u"));
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000;

        assertThat(e.getStatus()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT);
        assertThat(e.getCode()).isEqualTo("LLM_TIMEOUT");
        assertThat(elapsedMs).isLessThan(2900); // cắt ở ~1 giây, không đợi đủ 3 giây
    }

    @Test
    void http429_502LlmError() {
        status = 429;
        reply = "{\"error\":{\"message\":\"Resource exhausted\"}}";
        BusinessException e = assertThrows(BusinessException.class, () -> client(KEY, 5).complete("s", "u"));
        assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(e.getCode()).isEqualTo("LLM_ERROR");
        assertThat(e.getMessage()).contains("429");
    }

    @Test
    void http401Va500_502LlmError_khongLoKhoa() {
        for (int code : new int[] {401, 500, 503}) {
            status = code;
            reply = "{\"error\":{\"message\":\"API key " + KEY + " invalid\"}}";
            BusinessException e = assertThrows(BusinessException.class, () -> client(KEY, 5).complete("s", "u"));
            assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
            assertThat(e.getCode()).isEqualTo("LLM_ERROR");
            assertThat(e.getMessage()).doesNotContain(KEY);
        }
    }

    @Test
    void phanHoiKhongPhaiJson_502LlmBadResponse() {
        reply = "<html>Bad gateway</html>";
        BusinessException e = assertThrows(BusinessException.class, () -> client(KEY, 5).complete("s", "u"));
        assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(e.getCode()).isEqualTo("LLM_BAD_RESPONSE");
    }

    @Test
    void thieuChoicesHoacContent_502LlmBadResponse() {
        for (String r : new String[] {"{}", "{\"choices\":[]}", "{\"choices\":[{\"message\":{\"content\":null}}]}",
                "{\"choices\":[{\"message\":{\"content\":\"   \"}}]}"}) {
            reply = r;
            BusinessException e = assertThrows(BusinessException.class, () -> client(KEY, 5).complete("s", "u"));
            assertThat(e.getCode()).as(r).isEqualTo("LLM_BAD_RESPONSE");
        }
    }

    @Test
    void khongKetNoiDuoc_502LlmError() {
        server.stop(0);
        stopped = true;
        BusinessException e = assertThrows(BusinessException.class, () -> client(KEY, 2).complete("s", "u"));
        assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(e.getCode()).isEqualTo("LLM_ERROR");
    }

    @Test
    void chuaCauHinhKhoa_502_khongGoiMang() {
        for (String k : new String[] {null, "", "   "}) {
            BusinessException e = assertThrows(BusinessException.class, () -> client(k, 5).complete("s", "u"));
            assertThat(e.getCode()).isEqualTo("LLM_ERROR");
        }
        assertThat(hits.get()).isZero();
    }

    @Test
    void toStringCauHinh_khongInKhoa() {
        assertThat(new LlmProperties("u", KEY, "m", 5).toString()).doesNotContain(KEY).contains("***");
    }
}
