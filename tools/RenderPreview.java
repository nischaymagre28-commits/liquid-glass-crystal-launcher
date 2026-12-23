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

        GradientPaint lightBg = new GradientPaint(0, 0, new Color(235, 238, 245), W, H / 2f, new Color(210, 216, 228));
        g.setPaint(lightBg);
        g.fillRect(0, 0, W, H / 2);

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
            p.domeGloss = 0.92f;
            p.bezelSize = 0.74f;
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
        System.out.println("Rendered 8 liquid glass v3.0 192x192 icons in " + elapsedMs + " ms (" + (elapsedMs / 8.0) + " ms/icon)");
        g.dispose();

        File outFile = new File("/home/antigravity/LiquidGlassLauncher/docs/preview_icons.png");
        ImageIO.write(sheet, "PNG", outFile);
    }

    private static void compositeEmbossed(BufferedImage bg, BufferedImage fg, int bounceRgb, int sz) {
        int[] fgPx = fg.getRGB(0, 0, sz, sz, null, 0, sz);
        LiquidGlassKernel.embossForeground3D(fgPx, sz, bounceRgb);
        BufferedImage emb = new BufferedImage(sz, sz, BufferedImage.TYPE_INT_ARGB);
        emb.setRGB(0, 0, sz, sz, fgPx, 0, sz);

        // Soft cast drop shadow beneath embossed 3D glyph
        BufferedImage sh = new BufferedImage(sz, sz, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < sz; y++) {
            for (int x = 0; x < sz; x++) {
                int a = (fgPx[y * sz + x] >>> 24) & 0xFF;
                if (a > 0) sh.setRGB(x, y, ((int) (a * 0.34f) << 24));
            }
        }
        Graphics2D g = bg.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(sh, Math.round(sz * 0.01f), Math.round(sz * 0.028f), null);
        g.drawImage(sh, -Math.round(sz * 0.005f), Math.round(sz * 0.016f), null);
        g.drawImage(emb, 0, 0, null);
        g.dispose();
    }

    private static BufferedImage makeSampleIcon(String id, int sz) {
        BufferedImage bg = new BufferedImage(sz, sz, BufferedImage.TYPE_INT_ARGB);
        BufferedImage fg = new BufferedImage(sz, sz, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = bg.createGraphics();
        Graphics2D gf = fg.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        gf.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        float c = sz * 0.5f, cy = sz * 0.474f, r = sz * 0.34f;
        int bounce = 0xFF3A98FF;

        switch (id) {
            case "IG":
                g.setPaint(new LinearGradientPaint(c - r, cy + r, c + r, cy - r,
                        new float[]{0f, 0.45f, 1f},
                        new Color[]{new Color(255, 196, 46), new Color(235, 38, 120), new Color(128, 42, 215)}));
                g.fillRect(0, 0, sz, sz);
                bounce = 0xFFEB2678;
                gf.setColor(Color.WHITE);
                gf.setStroke(new BasicStroke(sz * 0.044f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                gf.draw(new RoundRectangle2D.Float(c - sz * 0.145f, cy - sz * 0.145f, sz * 0.29f, sz * 0.29f, sz * 0.09f, sz * 0.09f));
                gf.draw(new Ellipse2D.Float(c - sz * 0.068f, cy - sz * 0.068f, sz * 0.136f, sz * 0.136f));
                gf.fill(new Ellipse2D.Float(c + sz * 0.062f, cy - sz * 0.098f, sz * 0.032f, sz * 0.032f));
                break;
            case "YT":
                g.setColor(new Color(238, 28, 22));
                g.fillRect(0, 0, sz, sz);
                bounce = 0xFFEE1C16;
                gf.setColor(Color.WHITE);
                gf.fill(new RoundRectangle2D.Float(c - sz * 0.185f, cy - sz * 0.13f, sz * 0.37f, sz * 0.26f, sz * 0.085f, sz * 0.085f));
                gf.setComposite(AlphaComposite.Clear);
                Path2D tri = new Path2D.Float();
                tri.moveTo(c - sz * 0.045f, cy - sz * 0.058f);
                tri.lineTo(c + sz * 0.070f, cy);
                tri.lineTo(c - sz * 0.045f, cy + sz * 0.058f);
                tri.closePath();
                gf.fill(tri);
                gf.setComposite(AlphaComposite.SrcOver);
                break;
            case "WA":
                g.setPaint(new GradientPaint(0, 0, new Color(64, 218, 96), 0, sz, new Color(26, 178, 60)));
                g.fillRect(0, 0, sz, sz);
                bounce = 0xFF28C852;
                gf.setColor(Color.WHITE);
                gf.setStroke(new BasicStroke(sz * 0.048f));
                gf.draw(new Ellipse2D.Float(c - sz * 0.14f, cy - sz * 0.14f, sz * 0.28f, sz * 0.28f));
                break;
            case "FB":
                g.setPaint(new GradientPaint(0, 0, new Color(46, 138, 255), 0, sz, new Color(18, 92, 228)));
                g.fillRect(0, 0, sz, sz);
                bounce = 0xFF2272FF;
                gf.setColor(Color.WHITE);
                gf.setFont(new Font("SansSerif", Font.BOLD, Math.round(sz * 0.44f)));
                gf.drawString("f", c - sz * 0.09f, cy + sz * 0.16f);
                break;
            case "SC":
                g.setPaint(new GradientPaint(0, 0, new Color(255, 240, 12), 0, sz, new Color(255, 212, 0)));
                g.fillRect(0, 0, sz, sz);
                bounce = 0xFFFFDC08;
                // Cute plump ghost silhouette matching attached reference!
                Path2D ghost = new Path2D.Float();
                ghost.moveTo(c, cy - sz * 0.15f);
                ghost.curveTo(c + sz * 0.095f, cy - sz * 0.15f, c + sz * 0.105f, cy - sz * 0.02f, c + sz * 0.155f, cy + sz * 0.02f);
                ghost.curveTo(c + sz * 0.12f, cy + sz * 0.055f, c + sz * 0.14f, cy + sz * 0.09f, c + sz * 0.17f, cy + sz * 0.11f);
                ghost.curveTo(c + sz * 0.08f, cy + sz * 0.12f, c + sz * 0.055f, cy + sz * 0.165f, c, cy + sz * 0.16f);
                ghost.curveTo(c - sz * 0.055f, cy + sz * 0.165f, c - sz * 0.08f, cy + sz * 0.12f, c - sz * 0.17f, cy + sz * 0.11f);
                ghost.curveTo(c - sz * 0.14f, cy + sz * 0.09f, c - sz * 0.12f, cy + sz * 0.055f, c - sz * 0.155f, cy + sz * 0.02f);
                ghost.curveTo(c - sz * 0.105f, cy - sz * 0.02f, c - sz * 0.095f, cy - sz * 0.15f, c, cy - sz * 0.15f);
                ghost.closePath();
                gf.setColor(Color.WHITE);
                gf.fill(ghost);
                // Glossy bead eyes
                gf.setColor(new Color(28, 16, 8));
                gf.fill(new Ellipse2D.Float(c - sz * 0.055f, cy - sz * 0.055f, sz * 0.036f, sz * 0.054f));
                gf.fill(new Ellipse2D.Float(c + sz * 0.019f, cy - sz * 0.055f, sz * 0.036f, sz * 0.054f));
                break;
            case "SP":
                g.setPaint(new GradientPaint(0, 0, new Color(26, 198, 90), 0, sz, new Color(12, 118, 48)));
                g.fillRect(0, 0, sz, sz);
                bounce = 0xFF1CC65A;
                gf.setColor(Color.WHITE);
                gf.setStroke(new BasicStroke(sz * 0.042f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                gf.draw(new Arc2D.Float(c - sz * 0.16f, cy - sz * 0.08f, sz * 0.32f, sz * 0.22f, 55, 70, Arc2D.OPEN));
                gf.draw(new Arc2D.Float(c - sz * 0.13f, cy - sz * 0.02f, sz * 0.26f, sz * 0.19f, 55, 70, Arc2D.OPEN));
                gf.draw(new Arc2D.Float(c - sz * 0.10f, cy + sz * 0.04f, sz * 0.20f, sz * 0.16f, 55, 70, Arc2D.OPEN));
                break;
            case "NF":
                g.setColor(new Color(14, 14, 18));
                g.fillRect(0, 0, sz, sz);
                bounce = 0xFFE50914;
                gf.setColor(new Color(229, 9, 20));
                gf.setFont(new Font("SansSerif", Font.BOLD, Math.round(sz * 0.40f)));
                gf.drawString("N", c - sz * 0.15f, cy + sz * 0.14f);
                break;
            case "GG":
                g.setColor(new Color(246, 248, 252));
                g.fillRect(0, 0, sz, sz);
                bounce = 0xFF4285F4;
                gf.setStroke(new BasicStroke(sz * 0.075f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
                gf.setColor(new Color(234, 67, 53));
                gf.draw(new Arc2D.Float(c - sz * 0.14f, cy - sz * 0.14f, sz * 0.28f, sz * 0.28f, 45, 95, Arc2D.OPEN));
                gf.setColor(new Color(251, 188, 5));
                gf.draw(new Arc2D.Float(c - sz * 0.14f, cy - sz * 0.14f, sz * 0.28f, sz * 0.28f, 140, 85, Arc2D.OPEN));
                gf.setColor(new Color(52, 168, 83));
                gf.draw(new Arc2D.Float(c - sz * 0.14f, cy - sz * 0.14f, sz * 0.28f, sz * 0.28f, 225, 95, Arc2D.OPEN));
                gf.setColor(new Color(66, 133, 244));
                gf.draw(new Arc2D.Float(c - sz * 0.14f, cy - sz * 0.14f, sz * 0.28f, sz * 0.28f, -40, 48, Arc2D.OPEN));
                gf.drawLine(Math.round(c), Math.round(cy), Math.round(c + sz * 0.15f), Math.round(cy));
                break;
        }
        g.dispose();
        gf.dispose();
        compositeEmbossed(bg, fg, bounce, sz);
        return bg;
    }
}
