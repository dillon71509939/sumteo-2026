package kr.ac.kopo.sumteo.constant;

/** 발송 채널. 실운영은 부모님 SMS · 보호자 PUSH, 시연은 MOCK(콘솔 출력)·EMAIL */
public enum ChannelCode {
    SMS, PUSH, EMAIL, MOCK
}
