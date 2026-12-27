package mabitrade;

import java.util.*;

// Direct production methods; verified against the current recipe listings and
// Nexon's 2025-12-11 living-season recipe notice. Unknown future items stay visible.
final class MaterialSkills {
    static final String ALL="전체", UNKNOWN="미분류";
    private static final Map<String,String> METHODS = new LinkedHashMap<>();
    static {
        add("방직","고급 실크","최고급 실크","고급 옷감","최고급 옷감","매듭끈","질긴 끈","질긴 실","튼튼한 고리","고급 가죽끈","최고급 가죽끈");
        add("목공","중급 나무장작","고급 나무장작","최고급 나무장작","특급 나무장작");
        add("제련","금판","은판","동판","미스릴판","미스릴 대못","남동판","적철판","백연판");
        add("포션 조제","스태미나 500 포션","마나 500 포션","생명력 500 포션","마리오네트 500 포션","정령의 리큐르","루멘 시럽");
        add("매직 크래프트","실리엔","마력이 깃든 나무장작","정화된 토끼의 발","끈끈이 풀","신비한 허브 가루","뮤턴트");
        add("힐웬 공학","힐웬 합금","스핀 기어","에너지 증폭 장치","에너지 컨버터","에메랄드 퓨즈","월광 기어");
        add("핸디크래프트","쿠션용 솜","건초 더미","최고급 바닐라 향초","인조 잔디","발리스타용 독 묻은 와이번 볼트","월광 여울 이삭빵 박스","산딸기 크림 소스 박스","희귀 버섯 볶음 박스");
        add("요리","새우 조련 미끼");
        add("제분","밀가루","보릿가루");
        add("필기구 크래프트","마법의 양피지","마법의 깃털펜");
        add("핀즈 크래프트","펫 놀이세트","조화의 코스모스 퍼퓸");
        add("합성","빤짝이 종이");
    }
    private static void add(String category,String... materials) {
        for(String name:materials) if(METHODS.putIfAbsent(name,category)!=null)
            throw new IllegalStateException("Duplicate recipe classification: "+name);
    }
    static String skill(String material) {
        if(material.startsWith("탈틴 농장 ")) return "탈틴 농장";
        return METHODS.getOrDefault(material,UNKNOWN);
    }
    static List<String> choices(List<TradeItem> items) {
        Set<String> seen=new TreeSet<>(java.text.Collator.getInstance(Locale.KOREAN));
        for(TradeItem i:items) for(TradeItem.Material m:i.materials()) seen.add(skill(m.name()));
        List<String> out=new ArrayList<>();
        out.add(ALL);
        boolean unknown=seen.remove(UNKNOWN);
        out.addAll(seen);
        if(unknown) out.add(UNKNOWN);
        return List.copyOf(out);
    }
}
