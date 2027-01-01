package com.mamashop.traffic.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * 某一天某個來源的造訪次數（V7__visit_sources.sql）。只用來查詢；新增與加一用 native 的 upsert，見 VisitSourceRepository。
 */
@Entity
@Table(name = "visit_sources")
public class VisitSource {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "visit_date", nullable = false)
    private LocalDate visitDate;

    @Column(nullable = false, length = 30)
    private String source;

    @Column(nullable = false)
    private int visits;

    protected VisitSource() {
    }

    public LocalDate getVisitDate() {
        return visitDate;
    }

    public String getSource() {
        return source;
    }

    public int getVisits() {
        return visits;
    }
}
