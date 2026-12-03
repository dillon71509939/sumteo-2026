package kr.ac.kopo.sumteo.constant;

/** 안내 건의 상태. CREATED → SENT → OPENED 또는 ESCALATED, 어느 상태에서든 → CLOSED */
public enum CaseStatus {
    CREATED, SENT, OPENED, ESCALATED, CLOSED
}
