package vn.rikkei.jobmatch;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.jobmatch.application.ApplicationRepository;
import vn.rikkei.jobmatch.application.JobApplication;
import vn.rikkei.jobmatch.job.JobRepository;

/**
 * GET /api/jobs/{id}/applications?status=  Dữ liệu mẫu data.sql:
 * tin 1: hồ sơ 1 (SUBMITTED, -20h); tin 2: hồ sơ 2 (REVIEWING, -50h), hồ sơ 3 (SUBMITTED, -10h);
 * tin 3, 4 (CLOSED), 5: chưa có hồ sơ.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class JobApplicationsListTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ApplicationRepository applicationRepository;
    @Autowired
    private JobRepository jobRepository;

    @Test
    void khongLoc_traMangSapTheoAppliedAtTang() throws Exception {
        mvc.perform(get("/api/jobs/2/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(2))
                .andExpect(jsonPath("$[1].id").value(3))
                .andExpect(jsonPath("$[0].jobId").value(2))
                .andExpect(jsonPath("$[0].jobTitle").value("Fresher Frontend React"))
                .andExpect(jsonPath("$[0].candidateEmail").value("an.nguyen@example.com"))
                .andExpect(jsonPath("$[0].status").value("REVIEWING"))
                .andExpect(jsonPath("$[0].appliedAt").exists());
    }

    @Test
    void appliedAtQuyetDinhThuTu_khongPhaiId() throws Exception {
        // Hồ sơ mới (id lớn nhất) nhưng appliedAt sớm nhất -> phải đứng đầu.
        JobApplication a = new JobApplication();
        a.setJob(jobRepository.findById(2L).orElseThrow());
        a.setCandidateEmail("som.nhat@example.com");
        a.setStatus("SUBMITTED");
        a.setAppliedAt(LocalDateTime.now().minusDays(10).withNano(0));
        long newId = applicationRepository.saveAndFlush(a).getId();

        mvc.perform(get("/api/jobs/2/applications"))
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].id").value((int) newId))
                .andExpect(jsonPath("$[1].id").value(2))
                .andExpect(jsonPath("$[2].id").value(3));
    }

    @Test
    void appliedAtBangNhau_sapTheoIdTang() throws Exception {
        LocalDateTime same = LocalDateTime.now().minusHours(1).withNano(0);
        long[] ids = new long[3];
        for (int i = 0; i < 3; i++) {
            JobApplication a = new JobApplication();
            a.setJob(jobRepository.findById(5L).orElseThrow());
            a.setCandidateEmail("tie" + i + "@example.com");
            a.setStatus("SUBMITTED");
            a.setAppliedAt(same);
            ids[i] = applicationRepository.saveAndFlush(a).getId();
        }
        mvc.perform(get("/api/jobs/5/applications"))
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].id").value((int) ids[0]))
                .andExpect(jsonPath("$[1].id").value((int) ids[1]))
                .andExpect(jsonPath("$[2].id").value((int) ids[2]));
    }

    @Test
    void locTheoStatus() throws Exception {
        mvc.perform(get("/api/jobs/2/applications").param("status", "SUBMITTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(3));
        mvc.perform(get("/api/jobs/2/applications").param("status", "REVIEWING"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(2));
        mvc.perform(get("/api/jobs/2/applications").param("status", "HIRED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void locTheoStatus_khongPhanBietHoaThuong_vaRongLaKhongLoc() throws Exception {
        mvc.perform(get("/api/jobs/2/applications").param("status", " reviewing "))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[*].status", everyItem(is("REVIEWING"))));
        mvc.perform(get("/api/jobs/2/applications").param("status", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "OPEN", "CLOSED", "abc", "SUBMITTED,REVIEWING"})
    void statusLa_400BadRequest(String value) throws Exception {
        mvc.perform(get("/api/jobs/2/applications").param("status", value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.path").value("/api/jobs/2/applications"));
    }

    @Test
    void tinKhongTonTai_404() throws Exception {
        mvc.perform(get("/api/jobs/9999/applications"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
        mvc.perform(get("/api/jobs/9999/applications").param("status", "SUBMITTED"))
                .andExpect(status().isNotFound());
    }

    @Test
    void idKhongPhaiSo_400() throws Exception {
        mvc.perform(get("/api/jobs/abc/applications"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void tinChuaCoHoSo_200MangRong() throws Exception {
        mvc.perform(get("/api/jobs/3/applications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/jobs/4/applications")) // tin CLOSED vẫn xem được hồ sơ
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/jobs/3/applications").param("status", "SUBMITTED"))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void hoSoMoiNop_xuatHienCuoiDanhSach() throws Exception {
        mvc.perform(post("/api/jobs/2/applications").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"moi@example.com\"}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/jobs/2/applications"))
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[2].candidateEmail").value("moi@example.com"));
    }
}
