package com.mamashop.traffic.repository;

import com.mamashop.traffic.dto.SourceCount;
import com.mamashop.traffic.entity.VisitSource;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VisitSourceRepository extends JpaRepository<VisitSource, Long> {

    /**
     * 這一天這個來源 +1，沒有這一列就新增（PostgreSQL 的 upsert）。
     *
     * <p>為什麼不用「先查、再 save」：兩個訪客同時進來時，兩邊都查到「沒有」、都新增 → 違反 UNIQUE；
     * 或都查到 5、都存 6 → 少算一次。INSERT ... ON CONFLICT DO UPDATE 在資料庫裡一次做完，
     * 資料庫會自己排隊，不用在程式裡加鎖
     */
    @Modifying
    @Query(value = "INSERT INTO visit_sources (visit_date, source, visits) VALUES (:date, :source, 1) "
            + "ON CONFLICT (visit_date, source) DO UPDATE SET visits = visit_sources.visits + 1",
            nativeQuery = true)
    void increment(@Param("date") LocalDate date, @Param("source") String source);

    boolean existsByVisitDateAndSource(LocalDate visitDate, String source);

    long countByVisitDate(LocalDate visitDate);

    @Query("SELECT new com.mamashop.traffic.dto.SourceCount(v.source, SUM(v.visits)) FROM VisitSource v "
            + "WHERE v.visitDate BETWEEN :from AND :to GROUP BY v.source ORDER BY SUM(v.visits) DESC, v.source")
    List<SourceCount> sumBySource(@Param("from") LocalDate from, @Param("to") LocalDate to);

    List<VisitSource> findByVisitDateBetweenOrderByVisitDateDesc(LocalDate from, LocalDate to);
}
