package com.warmod.dynmap;

import com.warmod.domain.BannerData;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;

public final class BannerRenderer {
   static final int W = 20;
   static final int H = 40;
   static final int SCALE = 2;
   /**
    * Va en la URL de cada estandarte junto al hash del diseño. Se sube cuando cambia cómo se dibujan,
    * para que el navegador no se quede con la imagen vieja de un estandarte que no ha cambiado.
    */
   static final int VERSION = 2;
   private static final String TEXTURE_DIR = "texturepacks/standard/assets/minecraft/textures/entity/banner/";
   private static final Map<String, Optional<BufferedImage>> TEXTURE_CACHE = new ConcurrentHashMap<>();
   private static final Map<String, Color> DYES = Map.ofEntries(
      Map.entry("white", new Color(16383998)),
      Map.entry("orange", new Color(16351261)),
      Map.entry("magenta", new Color(13061821)),
      Map.entry("light_blue", new Color(3847130)),
      Map.entry("yellow", new Color(16701501)),
      Map.entry("lime", new Color(8439583)),
      Map.entry("pink", new Color(15961002)),
      Map.entry("gray", new Color(4673362)),
      Map.entry("light_gray", new Color(10329495)),
      Map.entry("cyan", new Color(1481884)),
      Map.entry("purple", new Color(8991416)),
      Map.entry("blue", new Color(3949738)),
      Map.entry("brown", new Color(8606770)),
      Map.entry("green", new Color(6192150)),
      Map.entry("red", new Color(11546150)),
      Map.entry("black", new Color(1908001))
   );

   private BannerRenderer() {
   }

   public static byte[] toPng(BannerData banner) {
      BufferedImage image = render(banner);

      try {
         byte[] var3;
         try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            var3 = out.toByteArray();
         }

         return var3;
      } catch (IOException var7) {
         throw new UncheckedIOException(var7);
      }
   }

   public static BufferedImage render(BannerData banner) {
      BufferedImage img = new BufferedImage(20, 40, 1);
      Graphics2D g = img.createGraphics();

      try {
         String baseColor = banner == null ? "white" : banner.baseColor();
         Optional<BufferedImage> baseTexture = texture("base");
         if (baseTexture.isPresent()) {
            compositeLayer(img, baseTexture.get(), dye(baseColor), true);
         } else {
            g.setColor(dye(baseColor));
            g.fillRect(0, 0, 20, 40);
         }

         if (banner != null) {
            for (BannerData.Layer layer : banner.layers()) {
               Optional<BufferedImage> tex = texture(layer.pattern());
               if (tex.isPresent()) {
                  compositeLayer(img, tex.get(), dye(layer.color()), false);
               } else {
                  drawPatternFallback(g, layer.pattern(), dye(layer.color()));
               }
            }
         }
      } finally {
         g.dispose();
      }

      return upscale(img);
   }

   private static BufferedImage upscale(BufferedImage img) {
      BufferedImage out = new BufferedImage(40, 80, 1);
      Graphics2D g = out.createGraphics();

      try {
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
         g.drawImage(img, 0, 0, 40, 80, null);
      } finally {
         g.dispose();
      }

      return out;
   }

   private static Optional<BufferedImage> texture(String pattern) {
      return pattern != null && pattern.matches("[a-z0-9_]+") ? TEXTURE_CACHE.computeIfAbsent(pattern, name -> {
         try {
            Optional var7;
            try (InputStream in = openDynmapTexture(name)) {
               if (in == null) {
                  return Optional.empty();
               }

               BufferedImage sheet = ImageIO.read(in);
               int scale = sheet.getWidth() / 64;
               if (scale < 1) {
                  return Optional.empty();
               }

               BufferedImage region = sheet.getSubimage(scale, scale, 20 * scale, 40 * scale);
               if (scale == 1) {
                  return Optional.of(region);
               }

               BufferedImage small = new BufferedImage(20, 40, 2);
               Graphics2D g = small.createGraphics();
               g.drawImage(region, 0, 0, 20, 40, null);
               g.dispose();
               var7 = Optional.of(small);
            }

            return var7;
         } catch (RuntimeException | IOException var10) {
            return Optional.empty();
         }
      }) : Optional.empty();
   }

   /**
    * Abre la textura de un patrón desde el jar de Dynmap, que trae las del juego en su pack «standard».
    *
    * <p>En Fabric bastaba con {@code getResourceAsStream}, porque todos los mods comparten un mismo
    * cargador de clases. En NeoForge cada mod es un módulo aparte y esa llamada solo busca dentro de
    * warMod: nunca encontraba las texturas y todos los estandartes salían con las formas de repuesto.
    */
   private static InputStream openDynmapTexture(String name) throws IOException {
      IModFileInfo dynmap = ModList.get().getModFileById("dynmap");
      if (dynmap == null) {
         return null;
      }

      Path file = dynmap.getFile().findResource(TEXTURE_DIR + name + ".png");
      return Files.isRegularFile(file) ? Files.newInputStream(file) : null;
   }

   private static void compositeLayer(BufferedImage dst, BufferedImage mask, Color color, boolean baseCoat) {
      for (int y = 0; y < 40; y++) {
         for (int x = 0; x < 20; x++) {
            int m = mask.getRGB(x, y);
            int alpha = m >>> 24 & 0xFF;
            if (alpha != 0 || baseCoat) {
               int gray = m & 0xFF;
               int r = color.getRed() * gray / 255;
               int g = color.getGreen() * gray / 255;
               int b = color.getBlue() * gray / 255;
               if (!baseCoat && alpha < 255) {
                  int prev = dst.getRGB(x, y);
                  r = lerp(prev >> 16 & 0xFF, r, alpha);
                  g = lerp(prev >> 8 & 0xFF, g, alpha);
                  b = lerp(prev & 0xFF, b, alpha);
               }

               dst.setRGB(x, y, r << 16 | g << 8 | b);
            }
         }
      }
   }

   private static int lerp(int from, int to, int alpha) {
      return from + (to - from) * alpha / 255;
   }

   private static Color dye(String name) {
      return DYES.getOrDefault(name == null ? "white" : name, Color.WHITE);
   }

   private static void drawPatternFallback(Graphics2D g, String pattern, Color color) {
      g.setColor(color);
      String var3 = pattern == null ? "" : pattern;
      switch (var3) {
         case "stripe_bottom":
            g.fillRect(0, 33, 20, 7);
            break;
         case "stripe_top":
            g.fillRect(0, 0, 20, 7);
            break;
         case "stripe_left":
            g.fillRect(0, 0, 6, 40);
            break;
         case "stripe_right":
            g.fillRect(14, 0, 6, 40);
            break;
         case "stripe_center":
            g.fillRect(7, 0, 6, 40);
            break;
         case "stripe_middle":
            g.fillRect(0, 16, 20, 8);
            break;
         case "stripe_downright":
            fillBand(g, 0, 0, 20, 40);
            break;
         case "stripe_downleft":
            fillBand(g, 20, 0, 0, 40);
            break;
         case "small_stripes":
            for (int x = 1; x < 20; x += 5) {
               g.fillRect(x, 0, 3, 40);
            }
            break;
         case "cross":
            fillBand(g, 0, 0, 20, 40);
            fillBand(g, 20, 0, 0, 40);
            break;
         case "straight_cross":
            g.fillRect(7, 0, 6, 40);
            g.fillRect(0, 16, 20, 8);
            break;
         case "diagonal_left":
            g.fillPolygon(poly(0, 0, 20, 0, 0, 40));
            break;
         case "diagonal_right":
            g.fillPolygon(poly(20, 0, 20, 40, 0, 40));
            break;
         case "diagonal_up_left":
            g.fillPolygon(poly(0, 0, 0, 40, 20, 40));
            break;
         case "diagonal_up_right":
            g.fillPolygon(poly(0, 0, 20, 0, 20, 40));
            break;
         case "half_vertical":
            g.fillRect(0, 0, 10, 40);
            break;
         case "half_vertical_right":
            g.fillRect(10, 0, 10, 40);
            break;
         case "half_horizontal":
            g.fillRect(0, 0, 20, 20);
            break;
         case "half_horizontal_bottom":
            g.fillRect(0, 20, 20, 20);
            break;
         case "square_bottom_left":
            g.fillRect(0, 31, 8, 9);
            break;
         case "square_bottom_right":
            g.fillRect(12, 31, 8, 9);
            break;
         case "square_top_left":
            g.fillRect(0, 0, 8, 9);
            break;
         case "square_top_right":
            g.fillRect(12, 0, 8, 9);
            break;
         case "triangle_bottom":
            g.fillPolygon(poly(2, 40, 18, 40, 10, 28));
            break;
         case "triangle_top":
            g.fillPolygon(poly(2, 0, 18, 0, 10, 12));
            break;
         case "triangles_bottom":
            for (int i = 0; i < 3; i++) {
               int x = i * 7;
               g.fillPolygon(poly(x, 40, x + 6, 40, x + 3, 34));
            }
            break;
         case "triangles_top":
            for (int i = 0; i < 3; i++) {
               int x = i * 7;
               g.fillPolygon(poly(x, 0, x + 6, 0, x + 3, 6));
            }
            break;
         case "border":
            g.setStroke(new BasicStroke(4.0F));
            g.drawRect(1, 1, 17, 37);
            break;
         case "curly_border":
            g.setStroke(new BasicStroke(3.0F, 0, 0, 10.0F, new float[]{3.0F, 2.0F}, 0.0F));
            g.drawRect(1, 1, 17, 37);
            break;
         case "gradient":
            g.setPaint(new GradientPaint(0.0F, 0.0F, color, 0.0F, 40.0F, new Color(color.getRed(), color.getGreen(), color.getBlue(), 0)));
            g.fillRect(0, 0, 20, 40);
            break;
         case "gradient_up":
            g.setPaint(new GradientPaint(0.0F, 40.0F, color, 0.0F, 0.0F, new Color(color.getRed(), color.getGreen(), color.getBlue(), 0)));
            g.fillRect(0, 0, 20, 40);
            break;
         case "bricks":
         case "field_masoned":
            for (int y = 0; y < 40; y += 5) {
               g.fillRect(0, y, 20, 2);
               int offset = y / 5 % 2 == 0 ? 0 : 5;

               for (int x = offset; x < 20; x += 10) {
                  g.fillRect(x, y, 2, 5);
               }
            }
            break;
         case "circle":
            g.fillOval(4, 14, 12, 12);
            break;
         case "rhombus":
            g.fillPolygon(poly(10, 11, 18, 20, 10, 29, 2, 20));
            break;
         case "creeper":
            g.fillRect(3, 12, 5, 5);
            g.fillRect(12, 12, 5, 5);
            g.fillRect(7, 17, 6, 8);
            g.fillRect(5, 21, 3, 6);
            g.fillRect(12, 21, 3, 6);
            break;
         case "skull":
            g.fillOval(4, 10, 12, 11);
            g.fillRect(6, 20, 8, 5);
            break;
         case "flower":
            g.fillOval(7, 17, 6, 6);
            g.drawOval(3, 13, 14, 14);
            break;
         case "mojang":
            g.setStroke(new BasicStroke(3.0F));
            g.drawArc(4, 12, 12, 14, -60, 270);
            break;
         case "globe":
            g.setStroke(new BasicStroke(2.0F));
            g.drawOval(3, 13, 14, 14);
            g.drawLine(3, 20, 17, 20);
            g.drawOval(7, 13, 6, 14);
            break;
         case "piglin":
            g.fillRect(5, 17, 10, 7);
            g.fillRect(3, 19, 2, 3);
            g.fillRect(15, 19, 2, 3);
            break;
         case "flow":
            g.setStroke(new BasicStroke(3.0F));
            g.drawArc(2, 12, 10, 10, 0, 200);
            g.drawArc(8, 18, 10, 10, 180, 200);
            break;
         case "guster":
            g.fillPolygon(poly(10, 11, 17, 27, 3, 27));
      }
   }

   private static void fillBand(Graphics2D g, int x1, int y1, int x2, int y2) {
      g.fillPolygon(poly(x1 - 4, y1, x1 + 4, y1, x2 + 4, y2, x2 - 4, y2));
   }

   private static Polygon poly(int... xy) {
      Polygon p = new Polygon();

      for (int i = 0; i < xy.length; i += 2) {
         p.addPoint(xy[i], xy[i + 1]);
      }

      return p;
   }
}
