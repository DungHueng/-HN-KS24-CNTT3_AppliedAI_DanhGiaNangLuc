package vn.rikkei.jobmatch;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Test hồi quy cho B1, B2, B3 (Mục 4.1), dựa trên dữ liệu mẫu data.sql:
 * id1 Java,Spring Boot,SQL (OPEN) | id2 JavaScript,React,CSS (OPEN) | id3 Node.js... (OPEN)
 * id4 Docker,Kubernetes,AWS (CLOSED) | id5 Python,SQL,Power BI (OPEN).
 * @Transactional: mỗi test rollback, không làm bẩn dữ liệu của test khác.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BugFixTest {

    @Autowired
    private MockMvc mvc;

    // ---------- B1: lọc theo skill ----------

    @Test
    void b1_skillJavaChuThuong_timThayTinJava_khongKhopNhamJavaScript() throws Exception {
        mvc.perform(get("/api/jobs").param("skill", "java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[*].id", not(hasItem(2))));
    }

    @Test
    void b1_skillSql_khongPhanBietHoaThuong_tra2Tin() throws Exception {
        for (String s : new String[] {"sql", "SQL", " Sql "}) {
            mvc.perform(get("/api/jobs").param("skill", s))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[*].id", hasItem(1)))
                    .andExpect(jsonPath("$.content[*].id", hasItem(5)));
        }
    }

    @Test
    void b1_skillCoKhoangTrang_vaKetHopLevel() throws Exception {
        mvc.perform(get("/api/jobs").param("skill", "spring boot"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(1));
        mvc.perform(get("/api/jobs").param("skill", "sql").param("level", "fresher"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(5));
    }

    @Test
    void b1_kyTuDaiDienLike_khongKhopTatCa() throws Exception {
        mvc.perform(get("/api/jobs").param("skill", "%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/jobs").param("skill", "jav"))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    // ---------- B2: danh sách chỉ gồm tin OPEN ----------

    @Test
    void b2_danhSachKhongLoc_chiCoTinOpen() throws Exception {
        mvc.perform(get("/api/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.content[*].status", everyItem(is("OPEN"))))
                .andExpect(jsonPath("$.content[*].id", not(hasItem(4))));
    }

    @Test
    void b2_skillChiCoOTinClosed_traRong_nhungXemChiTietVanDuoc() throws Exception {
        mvc.perform(get("/api/jobs").param("skill", "docker"))
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/jobs/4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
    }

    // ---------- B3: không nộp hồ sơ vào tin CLOSED ----------

    @Test
    void b3_nopVaoTinClosed_bi409JobClosed() throws Exception {
        mvc.perform(post("/api/jobs/4/applications").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"moi@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("JOB_CLOSED"))
                .andExpect(jsonPath("$.path").value("/api/jobs/4/applications"));
    }

    @Test
    void b3_khongPhaChucNangCu_nopTinOpen201_trung409_khongTonTai404() throws Exception {
        mvc.perform(post("/api/jobs/1/applications").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"Moi@Example.com\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.jobId").value(1))
                .andExpect(jsonPath("$.candidateEmail").value("moi@example.com"))
                .andExpect(jsonPath("$.status").value("SUBMITTED"));
        mvc.perform(post("/api/jobs/1/applications").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"an.nguyen@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("ALREADY_APPLIED"));
        mvc.perform(post("/api/jobs/9999/applications").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"candidateEmail\":\"moi@example.com\"}"))
                .andExpect(status().isNotFound());
    }
}
