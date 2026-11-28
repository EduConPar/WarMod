package com.warmod.dynmap;

import com.warmod.WarMod;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class WebResources {
   private static final String BEGIN = "/* warmod:begin - auto-generated, do not edit this block */";
   private static final String END = "/* warmod:end */";
   private static final String CSS_BLOCK = "/* warmod:begin - auto-generated, do not edit this block */\n@font-face {\n    font-family: 'monocraft';\n    src: url('../warmod/Monocraft.ttf?v=1') format('truetype');\n    font-display: swap;\n}\nbody, body * {\n    font-family: 'monocraft', monospace !important;\n}\nimg[src*=\"tiles/faces\"], img[src*=\"warmod/banners\"] {\n    image-rendering: pixelated;\n}\n/* warmod:end */\n";

   private WebResources() {
   }

   public static void install(Path webRoot) {
      try {
         copyResource("/assets/warmod/web/Monocraft.ttf", webRoot.resolve("warmod/Monocraft.ttf"));
         copyResource("/assets/warmod/web/Monocraft-LICENSE.txt", webRoot.resolve("warmod/Monocraft-LICENSE.txt"));
         copyResource("/assets/warmod/web/war.js", webRoot.resolve("warmod/war.js"));
         copyResource("/assets/warmod/web/views.js", webRoot.resolve("warmod/views.js"));
         installCssBlock(webRoot.resolve("css/override.css"));
         patchIndexHtml(webRoot.resolve("index.html"));
      } catch (IOException var2) {
         WarMod.LOGGER.warn("Could not install web resources under {} — popups will fall back to the browser's monospace font", webRoot, var2);
      }
   }

   private static void patchIndexHtml(Path index) throws IOException {
      if (!Files.exists(index)) {
         WarMod.LOGGER.warn("Dynmap index.html not found at {} — the web war notice is disabled (external web server? point dynmapWebPath at its root)", index);
      } else {
         String html = Files.readString(index, StandardCharsets.UTF_8);
         String updated = html.replaceFirst("<!--\\s*(<link[^>]*override\\.css[^>]*/?>)\\s*-->", "$1");
         if (!updated.contains("override.css")) {
            updated = updated.replaceFirst("(?i)</head>", "\t<link rel=\"stylesheet\" type=\"text/css\" href=\"css/override.css\" media=\"screen\" />\n</head>");
         }

         if (!updated.contains("warmod/war.js")) {
            updated = updated.replaceFirst("(?i)</head>", "\t<script type=\"text/javascript\" src=\"warmod/war.js\"></script>\n</head>");
         }

         if (!updated.contains("warmod/views.js")) {
            updated = updated.replaceFirst("(?i)</head>", "\t<script type=\"text/javascript\" src=\"warmod/views.js\"></script>\n</head>");
         }

         if (!updated.equals(html)) {
            Files.writeString(index, updated, StandardCharsets.UTF_8);
            WarMod.LOGGER.info("Patched {} (override.css active, warmod/war.js loaded)", index);
         }
      }
   }

   private static void copyResource(String resource, Path target) throws IOException {
      try (InputStream in = WebResources.class.getResourceAsStream(resource)) {
         if (in == null) {
            throw new IOException("missing mod resource " + resource);
         }

         Files.createDirectories(target.getParent());
         Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
      }
   }

   private static void installCssBlock(Path css) throws IOException {
      Files.createDirectories(css.getParent());
      String current = Files.exists(css) ? Files.readString(css, StandardCharsets.UTF_8) : "";
      int begin = current.indexOf("/* warmod:begin - auto-generated, do not edit this block */");
      int end = current.indexOf("/* warmod:end */");
      String updated;
      if (begin >= 0 && end > begin) {
         updated = current.substring(0, begin)
            + "/* warmod:begin - auto-generated, do not edit this block */\n@font-face {\n    font-family: 'monocraft';\n    src: url('../warmod/Monocraft.ttf?v=1') format('truetype');\n    font-display: swap;\n}\nbody, body * {\n    font-family: 'monocraft', monospace !important;\n}\nimg[src*=\"tiles/faces\"], img[src*=\"warmod/banners\"] {\n    image-rendering: pixelated;\n}\n/* warmod:end */\n"
            + current.substring(end + "/* warmod:end */".length()).replaceFirst("^\n", "");
      } else {
         updated = current.isEmpty()
            ? "/* warmod:begin - auto-generated, do not edit this block */\n@font-face {\n    font-family: 'monocraft';\n    src: url('../warmod/Monocraft.ttf?v=1') format('truetype');\n    font-display: swap;\n}\nbody, body * {\n    font-family: 'monocraft', monospace !important;\n}\nimg[src*=\"tiles/faces\"], img[src*=\"warmod/banners\"] {\n    image-rendering: pixelated;\n}\n/* warmod:end */\n"
            : current
               + "\n/* warmod:begin - auto-generated, do not edit this block */\n@font-face {\n    font-family: 'monocraft';\n    src: url('../warmod/Monocraft.ttf?v=1') format('truetype');\n    font-display: swap;\n}\nbody, body * {\n    font-family: 'monocraft', monospace !important;\n}\nimg[src*=\"tiles/faces\"], img[src*=\"warmod/banners\"] {\n    image-rendering: pixelated;\n}\n/* warmod:end */\n";
      }

      if (!updated.equals(current)) {
         Files.writeString(css, updated, StandardCharsets.UTF_8);
         WarMod.LOGGER.info("Installed warMod font block into {}", css);
      }
   }
}
