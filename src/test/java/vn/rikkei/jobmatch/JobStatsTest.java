package vn.rikkei.jobmatch;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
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
 * Mục 4.2.3 – GET /api/jobs/stats. Dữ liệu mẫu data.sql:
 * INTERN: tin 1 OPEN (1 hồ sơ); FRESHER: tin 2, 5 OPEN (tin 2 có 2 hồ sơ); JUNIOR: tin 3 OPEN; MIDDLE: tin 4 CLOSED.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class JobStatsTest {

    private static final String EXPECTED_SAMPLE = """
            {"byLevel":[
              {"level":"INTERN","openJobs":1,"applications":1},
              {"level":"FRESHER","openJobs":2,"applications":2},
              {"level":"JUNIOR","openJobs":1,"applications":0},
              {"level":"MIDDLE","openJobs":0,"applications":0}]}""";

    private static final String EXPECTED_EMPTY = """
            {"byLevel":[
              {"level":"INTERN","openJobs":0,"applications":0},
              {"level":"FRESHER","openJobs":0,"applications":0},
              {"level":"JUNIOR","openJobs":0,"applications":0},
              {"level":"MIDDLE","openJobs":0,"applications":0}]}""";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ApplicationRepository applicationRepository;
    @Autowired
    private JobRepository jobRepository;

    @Test
    void duLieuMau_dungYNguyenResponseMongMuon() throws Exception {
        // strict = true: đúng tên trường, đúng thứ tự phần tử mảng, không thừa trường.
        mvc.perform(get("/api/jobs/stats"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json(EXPECTED_SAMPLE, true));
    }

    @Test
    void cauTruc_duBonCapDo_dungThuTu_khongThuaTruong() throws Exception {
        mvc.perform(get("/api/jobs/stats"))
                .andExpect(jsonPath("$.*", hasSize(1)))
                .andExpect(jsonPath("$.byLevel", hasSize(4)))
                .andExpect(jsonPath("$.byLevel[0].level").value("INTERN"))
                .andExpect(jsonPath("$.byLevel[1].level").value("FRESHER"))
                .andExpect(jsonPath("$.byLevel[2].level").value("JUNIOR"))
                .andExpect(jsonPath("$.byLevel[3].level").value("MIDDLE"))
                .andExpect(jsonPath("$.byLevel[0].*", hasSize(3)))
                .andExpect(jsonPath("$.byLevel[0].openJobs").isNumber())
                .andExpect(jsonPath("$.byLevel[0].applications").isNumber());
    }

    @Test
    void khongCoDuLieu_vanDuBonCapDo_giaTri0() throws Exception {
        applicationRepository.deleteAllInBatch();
        jobRepository.deleteAllInBatch();
        mvc.perform(get("/api/jobs/stats"))
                .andExpect(status().isOk())
                .andExpect(content().json(EXPECTED_EMPTY, true));
    }

    @Test
    void coTinNhungKhongCoHoSo_applicationsLa0() throws Exception {
        applicationRepository.deleteAllInBatch();
        mvc.perform(get("/api/jobs/stats"))
                .andExpect(jsonPath("$.byLevel[*].applications", containsInAnyOrder(0, 0, 0, 0)))
                .andExpect(jsonPath("$.byLevel[1].openJobs").value(2));
    }

    @Test
    void hoSoCuaTinClosed_vanDuocTinh_openJobsKhongDoi() throws Exception {
        JobApplication a = new JobApplication();
        a.setJob(jobRepository.findById(4L).orElseThrow()); // MIDDLE, CLOSED
        a.setCandidateEmail("closed@example.com");
        a.setStatus("REJECTED");
        a.setAppliedAt(LocalDateTime.now().withNano(0));
        applicationRepository.saveAndFlush(a);
        mvc.perform(get("/api/jobs/stats"))
                .andExpect(jsonPath("$.byLevel[3].level").value("MIDDLE"))
                .andExpect(jsonPath("$.byLevel[3].openJobs").value(0))
                .andExpect(jsonPath("$.byLevel[3].applications").value(1));
    }

    @Test
    void nopHoSo_tangApplications_hiredDongTin_giamOpenJobs_khongGiamApplications() throws Exception {
        mvc.perform(post("/api/jobs/3/applications").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"junior@example.com\"}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/jobs/stats"))
                .andExpect(jsonPath("$.byLevel[2].openJobs").value(1))
                .andExpect(jsonPath("$.byLevel[2].applications").value(1));

        // hồ sơ 2 (tin 2, FRESHER, REVIEWING) -> HIRED: tin 2 CLOSED
        mvc.perform(patch("/api/applications/2/status").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"HIRED\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/jobs/stats"))
                .andExpect(jsonPath("$.byLevel[1].level").value("FRESHER"))
                .andExpect(jsonPath("$.byLevel[1].openJobs").value(1))
                .andExpect(jsonPath("$.byLevel[1].applications").value(2));
    }

    @Test
    void statsKhongBiHieuNhamLaId_vaRouteIdVanChay() throws Exception {
        mvc.perform(get("/api/jobs/stats")).andExpect(status().isOk());
        mvc.perform(get("/api/jobs/1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }
}
