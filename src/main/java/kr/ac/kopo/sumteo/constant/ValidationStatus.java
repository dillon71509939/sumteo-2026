package kr.ac.kopo.sumteo.constant;

/** 수집 원문·시간표의 검사 결과. OK 정상 / REVIEW 확인필요(올리되 문제 값은 미상) / REJECTED 격리(올리지 않음) */
public enum ValidationStatus {
    OK, REVIEW, REJECTED
}
