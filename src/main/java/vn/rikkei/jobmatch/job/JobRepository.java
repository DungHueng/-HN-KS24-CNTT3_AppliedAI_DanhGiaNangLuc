package vn.rikkei.jobmatch.job;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobRepository extends JpaRepository<Job, Long> {

    /**
     * Chỉ lấy tin OPEN (B2). level null = không lọc.
     * skillPattern null = không lọc; nếu có, dạng "%,java,%" (chữ thường, đã escape) do JobService tạo:
     * so khớp TRỌN MỘT kỹ năng trong chuỗi "Java,Spring Boot,SQL", không phân biệt hoa thường (B1).
     * Bọc dấu phẩy hai đầu để "java" không khớp nhầm "JavaScript"; bỏ khoảng trắng quanh dấu phẩy.
     */
    @Query("select j from Job j where j.status = 'OPEN' "
            + "and (:level is null or j.level = :level) "
            + "and (:skillPattern is null or concat(',', lower(replace(replace(j.skills, ', ', ','), ' ,', ',')), ',') "
            + "like :skillPattern escape '!')")
    Page<Job> search(@Param("level") String level, @Param("skillPattern") String skillPattern, Pageable pageable);

    List<Job> findByStatusOrderByIdAsc(String status);

    /** Mục 4.3: tối đa 50 tin theo trạng thái, mới đăng trước (giới hạn độ dài prompt gửi LLM). */
    List<Job> findTop50ByStatusOrderByPostedAtDescIdDesc(String status);

    /** Thống kê: số tin OPEN theo cấp độ. */
    @Query("select new vn.rikkei.jobmatch.job.LevelCount(j.level, count(j)) from Job j "
            + "where j.status = 'OPEN' group by j.level")
    List<LevelCount> countOpenJobsByLevel();

    /** Thống kê: số hồ sơ theo cấp độ của tin, mọi trạng thái hồ sơ và mọi trạng thái tin. */
    @Query("select new vn.rikkei.jobmatch.job.LevelCount(j.level, count(a)) "
            + "from JobApplication a join a.job j group by j.level")
    List<LevelCount> countApplicationsByLevel();
}
