package vn.rikkei.jobmatch;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mục 4.2.1 – PATCH /api/applications/{id}/status. Dữ liệu mẫu data.sql:
 * hồ sơ 1 (job 1, SUBMITTED), hồ sơ 2 (job 2, REVIEWING), hồ sơ 3 (job 2, SUBMITTED).
 * @Transactional: rollback sau mỗi test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ApplicationStatusTest {

    @Autowired
    private MockMvc mvc;

    private ResultActions patchStatus(Object id, String body) throws Exception {
        return mvc.perform(patch("/api/applications/" + id + "/status")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions patchStatus(Object id, String status, boolean quoted) throws Exception {
        return patchStatus(id, "{\"status\":" + (quoted ? "\"" + status + "\"" : status) + "}");
    }

    // ---------- 400 VALIDATION_FAILED ----------

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "hired", "", " ", "CLOSED"})
    void giaTriKhongHopLe_400ValidationFailed(String value) throws Exception {
        patchStatus(1, value, true)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("status"));
    }

    @Test
    void thieuStatusHoacNull_400ValidationFailed() throws Exception {
        patchStatus(1, "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
        patchStatus(1, "null", false).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
    }

    @Test
    void giaTriSai_vaHoSoKhongTonTai_validationDuocKiemTraTruoc() throws Exception {
        patchStatus(9999, "PENDING", true).andExpect(status().isBadRequest());
    }

    // ---------- 404 NOT_FOUND ----------

    @Test
    void hoSoKhongTonTai_404() throws Exception {
        patchStatus(9999, "REVIEWING", true)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"))
                .andExpect(jsonPath("$.path").value("/api/applications/9999/status"));
    }

    // ---------- 4 bước chuyển hợp lệ: 200 + hồ sơ ----------

    @Test
    void submittedSangReviewing_200() throws Exception {
        patchStatus(1, "REVIEWING", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.jobId").value(1))
                .andExpect(jsonPath("$.jobTitle").value("Thực tập sinh Java"))
                .andExpect(jsonPath("$.candidateEmail").value("an.nguyen@example.com"))
                .andExpect(jsonPath("$.status").value("REVIEWING"))
                .andExpect(jsonPath("$.appliedAt").exists());
        mvc.perform(get("/api/jobs/1")).andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void submittedSangRejected_200() throws Exception {
        patchStatus(3, "REJECTED", true).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        mvc.perform(get("/api/jobs/2")).andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void reviewingSangRejected_200() throws Exception {
        patchStatus(2, "REJECTED", true).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }

    @Test
    void reviewingSangHired_200_vaTinTuyenDungTuDong() throws Exception {
        patchStatus(2, "HIRED", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2))
                .andExpect(jsonPath("$.jobId").value(2))
                .andExpect(jsonPath("$.status").value("HIRED"));
        mvc.perform(get("/api/jobs/2")).andExpect(jsonPath("$.status").value("CLOSED"));
        mvc.perform(get("/api/jobs")).andExpect(jsonPath("$.content[*].id", not(hasItem(2))));
        mvc.perform(post("/api/jobs/2/applications").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"moi@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("JOB_CLOSED"));
    }

    // ---------- 409 INVALID_TRANSITION ----------

    @ParameterizedTest
    @ValueSource(strings = {"SUBMITTED", "HIRED"})
    void tuSubmitted_buocKhongHopLe_409(String target) throws Exception {
        patchStatus(1, target, true)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));
        mvc.perform(get("/api/jobs/1")).andExpect(jsonPath("$.status").value("OPEN"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SUBMITTED", "REVIEWING"})
    void tuReviewing_buocKhongHopLe_409(String target) throws Exception {
        patchStatus(2, target, true).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SUBMITTED", "REVIEWING", "REJECTED", "HIRED"})
    void tuTrangThaiCuoi_moiBuocDeu409(String target) throws Exception {
        patchStatus(3, "REJECTED", true).andExpect(status().isOk());
        patchStatus(3, target, true).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));
    }

    @Test
    void tuHired_khongChuyenTiepDuoc_409() throws Exception {
        patchStatus(2, "HIRED", true).andExpect(status().isOk());
        patchStatus(2, "REJECTED", true).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_TRANSITION"));
    }

    // ---------- Đi trọn luồng với hồ sơ mới tạo ----------

    @Test
    void luongDayDu_submitted_reviewing_hired() throws Exception {
        String body = mvc.perform(post("/api/jobs/5/applications").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"luong@example.com\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));
        patchStatus(id, "REVIEWING", true).andExpect(status().isOk());
        patchStatus(id, "HIRED", true).andExpect(status().isOk()).andExpect(jsonPath("$.jobId").value(5));
        mvc.perform(get("/api/jobs/5")).andExpect(jsonPath("$.status").value("CLOSED"));
    }
}
