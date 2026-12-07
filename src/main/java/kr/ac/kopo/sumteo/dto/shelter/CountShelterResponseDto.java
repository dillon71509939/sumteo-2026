package kr.ac.kopo.sumteo.dto.shelter;

/** 쉼터 목록의 조건에 맞는 전체 수(total)와 한 쪽의 크기(size) — 화면이 쪽 넘김을 그리는 데 쓴다 */
public record CountShelterResponseDto(long total, int size) {
}
