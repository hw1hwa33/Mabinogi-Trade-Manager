package mabitrade;

import java.util.List;

public record TradeItem(String region, int tier, String name, int weeklyLimit,
                        List<Material> materials, String rotationMonth, String imagePath) {
    public TradeItem {
        materials = List.copyOf(materials);
    }

    public static String defaultImagePath(String region, int tier, String name) {
        return "img/" + region + "_" + tier + (tier == 6 ? "_" + name : "") + ".png";
    }

    public String id() {
        return region + "|" + tier + "|" + name + "|" + rotationMonth;
    }

    public record Material(String name, int quantity) {}
}
