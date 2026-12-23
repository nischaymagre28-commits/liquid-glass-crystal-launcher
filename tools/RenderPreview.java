import com.liquidglass.launcher.engine.LiquidGlassKernel;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;

public class RenderPreview {
    public static void main(String[] args) throws Exception {
        int iconSz = 192;
        int cols = 4, rows = 2;
        int pad = 28;
        int cell = iconSz + pad;
        int W = cols * cell + pad;
        int H = (rows * cell + pad) * 2 + 24;

        BufferedImage sheet = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Top half: bright pearl studio backdrop (like user's reference photo)
        GradientPaint lightBg = new GradientPaint(0, 0, new Color(235, 238, 245), W, H / 2f, new Color(210, 216, 228));
        g.setPaint(lightBg);
        g.fillRect(0, 0, W, H / 2);

        // Bottom half: deep Midnight Aqua dark backdrop
        GradientPaint darkBg = new GradientPaint(0, H / 2f, new Color(8, 24, 42), W, H, new Color(14, 72, 92));
        g.setPaint(darkBg);
        g.fillRect(0, H / 2, W, H / 2);

        String[] names = {"IG", "YT", "WA", "FB", "SC", "SP", "NF", "GG"};
        int[] seeds = {101, 202, 303, 404, 505, 606, 707, 808};

        long t0 = System.nanoTime();
        for (int i = 0; i < 8; i++) {
            BufferedImage src = makeSampleIcon(names[i], iconSz);
            int[] srcPx = src.getRGB(0, 0, iconSz, iconSz, null, 0, iconSz);
            LiquidGlassKernel.Params p = new LiquidGlassKernel.Params();
            p.bevelStyle = LiquidGlassKernel.BEVEL_WAVY_MOLTEN;
            p.seed = seeds[i];
            p.rimIntensity = 0.92f;
            p.causticStrength = 0.92f;
            p.domeGloss = 0.90f;
            p.bezelSize = 0.72f;
            p.borderColorMatch = 0.92f;
            LiquidGlassKernel.Output out = LiquidGlassKernel.render(srcPx, iconSz, p);

            BufferedImage res = new BufferedImage(iconSz, iconSz, BufferedImage.TYPE_INT_ARGB);
            res.setRGB(0, 0, iconSz, iconSz, out.pixels, 0, iconSz);

            int col = i % cols;
            int row = i / cols;
            int x = pad + col * cell;
            int yLight = pad + row * cell;
            int yDark = H / 2 + 12 + pad + row * cell;
            g.drawImage(res, x, yLight, null);
            g.drawImage(res, x, yDark, null);
        }
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
        System.out.println("Rendered 8 liquid glass v2.0 192x192 icons in " + elapsedMs + " ms (" + (elapsedMs / 8.0) + " ms/icon)");
        g.dispose();

        File outFile = new File("/home/antigravity/LiquidGlassLauncher/docs/preview_icons.png");
        ImageIO.write(sheet, "PNG", outFile);
        System.out.println("Saved: " + outFile.getAbsolutePath());
    }

    private static BufferedImage makeSampleIcon(String id, int sz) {
        BufferedImage img = new BufferedImage(sz, sz, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        float c = sz * 0.5f, cy = sz * 0.478f, r = sz * 0.34f;
        switch (id) {
            case "IG":
                g.setPaint(new LinearGradientPaint(c - r, cy + r, c + r, cy - r,
                        new float[]{0f, 0.45f, 1f},
                        new Color[]{new Color(255, 196, 46), new Color(235, 38, 120), new Color(128, 42, 215)}));
                g.fillRect(0, 0, sz, sz);
                g.setColor(Color.WHITE);
                g.setStroke(new BasicStroke(sz * 0.042f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new RoundRectangle2D.Float(c - sz * 0.145f, cy - sz * 0.145f, sz * 0.29f, sz * 0.29f, sz * 0.09f, sz * 0.09f));
                g.draw(new Ellipse2D.Float(c - sz * 0.068f, cy - sz * 0.068f, sz * 0.136f, sz * 0.136f));
                g.fill(new Ellipse2D.Float(c + sz * 0.065f, cy - sz * 0.098f, sz * 0.03f, sz * 0.03f));
                break;
            case "YT":
                g.setColor(new Color(238, 28, 22));
                g.fillRect(0, 0, sz, sz);
                g.setColor(Color.WHITE);
                g.fill(new RoundRectangle2D.Float(c - sz * 0.18f, cy - sz * 0.125f, sz * 0.36f, sz * 0.25f, sz * 0.08f, sz * 0.08f));
                g.setColor(new Color(238, 28, 22));
                Path2D tri = new Path2D.Float();
                tri.moveTo(c - sz * 0.045f, cy - sz * 0.058f);
                tri.lineTo(c + sz * 0.068f, cy);
                tri.lineTo(c - sz * 0.045f, cy + sz * 0.058f);
                tri.closePath();
                g.fill(tri);
                break;
            case "WA":
                g.setPaint(new GradientPaint(0, 0, new Color(64, 218, 96), 0, sz, new Color(26, 178, 60)));
                g.fillRect(0, 0, sz, sz);
                g.setColor(Color.WHITE);
                g.setStroke(new BasicStroke(sz * 0.045f));
                g.draw(new Ellipse2D.Float(c - sz * 0.14f, cy - sz * 0.14f, sz * 0.28f, sz * 0.28f));
                break;
            case "FB":
                g.setPaint(new GradientPaint(0, 0, new Color(46, 138, 255), 0, sz, new Color(18, 92, 228)));
                g.fillRect(0, 0, sz, sz);
                g.setColor(Color.WHITE);
                g.setFont(new Font("SansSerif", Font.BOLD, Math.round(sz * 0.44f)));
                g.drawString("f", c - sz * 0.09f, cy + sz * 0.16f);
                break;
            case "SC":
                g.setColor(new Color(255, 232, 16));
                g.fillRect(0, 0, sz, sz);
                g.setColor(Color.WHITE);
                g.fill(new Ellipse2D.Float(c - sz * 0.12f, cy - sz * 0.13f, sz * 0.24f, sz * 0.25f));
                g.setColor(Color.BLACK);
                g.setStroke(new BasicStroke(sz * 0.025f));
                g.draw(new Ellipse2D.Float(c - sz * 0.12f, cy - sz * 0.13f, sz * 0.24f, sz * 0.25f));
                break;
            case "SP":
                g.setPaint(new GradientPaint(0, 0, new Color(26, 198, 90), 0, sz, new Color(12, 118, 48)));
                g.fillRect(0, 0, sz, sz);
                g.setColor(Color.WHITE);
                g.setStroke(new BasicStroke(sz * 0.036f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Arc2D.Float(c - sz * 0.16f, cy - sz * 0.08f, sz * 0.32f, sz * 0.22f, 55, 70, Arc2D.OPEN));
                g.draw(new Arc2D.Float(c - sz * 0.13f, cy - sz * 0.02f, sz * 0.26f, sz * 0.19f, 55, 70, Arc2D.OPEN));
                g.draw(new Arc2D.Float(c - sz * 0.10f, cy + sz * 0.04f, sz * 0.20f, sz * 0.16f, 55, 70, Arc2D.OPEN));
                break;
            case "NF":
                g.setColor(new Color(14, 14, 18));
                g.fillRect(0, 0, sz, sz);
                g.setColor(new Color(229, 9, 20));
                g.setFont(new Font("SansSerif", Font.BOLD, Math.round(sz * 0.40f)));
                g.drawString("N", c - sz * 0.15f, cy + sz * 0.14f);
                break;
            case "GG":
                g.setColor(new Color(246, 248, 252));
                g.fillRect(0, 0, sz, sz);
                g.setStroke(new BasicStroke(sz * 0.075f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
                g.setColor(new Color(234, 67, 53));
                g.draw(new Arc2D.Float(c - sz * 0.14f, cy - sz * 0.14f, sz * 0.28f, sz * 0.28f, 45, 95, Arc2D.OPEN));
                g.setColor(new Color(251, 188, 5));
                g.draw(new Arc2D.Float(c - sz * 0.14f, cy - sz * 0.14f, sz * 0.28f, sz * 0.28f, 140, 85, Arc2D.OPEN));
                g.setColor(new Color(52, 168, 83));
                g.draw(new Arc2D.Float(c - sz * 0.14f, cy - sz * 0.14f, sz * 0.28f, sz * 0.28f, 225, 95, Arc2D.OPEN));
                g.setColor(new Color(66, 133, 244));
                g.draw(new Arc2D.Float(c - sz * 0.14f, cy - sz * 0.14f, sz * 0.28f, sz * 0.28f, -40, 48, Arc2D.OPEN));
                g.drawLine(Math.round(c), Math.round(cy), Math.round(c + sz * 0.15f), Math.round(cy));
                break;
        }
        g.dispose();
        return img;
    }
}
