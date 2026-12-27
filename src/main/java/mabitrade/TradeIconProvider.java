package mabitrade;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.util.Locale;

final class TradeIconProvider {
    static final int SIZE = 46;
    enum Source { EXTERNAL, BUNDLED, FALLBACK }
    record Loaded(ImageIcon icon, Source source) {}

    static boolean validImagePath(String path) {
        if (path == null || !path.startsWith("img/") || path.contains("\\") || path.contains(":")) return false;
        for (String part : path.split("/", -1)) {
            if (part.isBlank() || part.equals(".") || part.equals("..")) return false;
        }
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg");
    }

    static Loaded load(TradeItem item) {
        return load(item, Path.of("."));
    }

    static Loaded load(TradeItem item, Path root) {
        String path = item.imagePath();
        if (validImagePath(path)) {
            BufferedImage image = external(root, path);
            if (image != null) return new Loaded(scale(image), Source.EXTERNAL);

            image = bundled(path);
            if (image != null) return new Loaded(scale(image), Source.BUNDLED);
        }

        return new Loaded(scale(bundled("img/fallback.png")), Source.FALLBACK);
    }

    private static BufferedImage external(Path root, String path) {
        try {
            Path file = root.resolve(path);
            return Files.isRegularFile(file) && Files.size(file) <= 10_000_000
                    ? ImageIO.read(file.toFile()) : null;
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    private static BufferedImage bundled(String path) {
        try (InputStream input = TradeIconProvider.class.getResourceAsStream("/" + path)) {
            return input == null ? null : ImageIO.read(input);
        } catch (IOException e) {
            return null;
        }
    }

    private static ImageIcon scale(BufferedImage source) {
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        double ratio = Math.min((double) SIZE / source.getWidth(), (double) SIZE / source.getHeight());
        int width = Math.max(1, (int) Math.round(source.getWidth() * ratio));
        int height = Math.max(1, (int) Math.round(source.getHeight() * ratio));
        g.drawImage(source, (SIZE - width) / 2, (SIZE - height) / 2, width, height, null);
        g.dispose();
        return new ImageIcon(image);
    }
}
