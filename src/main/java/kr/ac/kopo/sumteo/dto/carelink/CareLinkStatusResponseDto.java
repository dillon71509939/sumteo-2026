package kr.ac.kopo.sumteo.dto.carelink;

/** 연결 요청·해제·승인의 결과. status: WAITING_ADMIN(관리자 확인 대기) · RELEASED(해제) · ACTIVE(승인) */
public record CareLinkStatusResponseDto(Long careLinkId, String status) {}
