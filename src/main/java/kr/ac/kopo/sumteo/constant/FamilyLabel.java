package kr.ac.kopo.sumteo.constant;

/**
 * 부모님 호칭과 "나와의 관계"는 정해 둔 것 중에서만 고른다 (자유 입력이면 아무 글자나 들어와 문자·관리 화면이 지저분해진다).
 * 화면(app/index.html 의 ELDER_TITLES · RELATIONSHIPS)의 선택 상자와 같은 목록이다. 한쪽을 고치면 다른 쪽도 고친다.
 * DB 칸은 그대로 글자(VARCHAR)다 — 예전에 자유롭게 적은 값은 남아 있고, 다음에 고칠 때 목록에서 다시 고르게 된다.
 */
public final class FamilyLabel {

    /** 호칭 — 문자에 "어머니, …" 처럼 그대로 쓰인다. 목록에 없으면 "어르신" */
    public static final String ELDER_TITLES = "어머니|아버지|할머니|할아버지|외할머니|외할아버지|시어머니|시아버지|장모님|장인어른|이모|고모|삼촌|어르신";

    /** 보호자가 그분의 무엇인가. 목록에 없으면 "기타" */
    public static final String RELATIONSHIPS = "자녀|아들|딸|며느리|사위|손자|손녀|조카|형제자매|배우자|친척|이웃·지인|돌봄 종사자|기타";

    public static final String ELDER_TITLE_MESSAGE = "호칭은 목록에서 골라 주세요. (어머니 · 아버지 · 할머니 · … · 어르신)";
    public static final String RELATIONSHIP_MESSAGE = "관계는 목록에서 골라 주세요. (자녀 · 아들 · 딸 · … · 기타)";

    private FamilyLabel() {
    }
}
