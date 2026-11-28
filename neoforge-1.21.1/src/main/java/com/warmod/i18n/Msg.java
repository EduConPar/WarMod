package com.warmod.i18n;

import com.warmod.WarMod;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

public final class Msg {
   private static volatile Translations translations = Translations.load(Map.of(), Map.of());

   private Msg() {
   }

   public static void init(String language) {
      Map<String, String> fallback = loadLang("en_us");
      Map<String, String> overlay = language.equals("en_us") ? Map.of() : loadLang(language);
      translations = Translations.load(fallback, overlay);
   }

   private static Map<String, String> loadLang(String language) {
      String path = "/assets/warmod/lang/" + language + ".json";

      try {
         Map var3;
         try (InputStream in = Msg.class.getResourceAsStream(path)) {
            if (in == null) {
               WarMod.LOGGER.warn("Language file {} not found in mod resources, ignoring", path);
               return Map.of();
            }

            var3 = Translations.parseLangJson(in);
         }

         return var3;
      } catch (IOException var7) {
         WarMod.LOGGER.error("Failed to read language file {}", path, var7);
         return Map.of();
      }
   }

   public static String raw(String key, Object... args) {
      return translations.format(key, args);
   }

   public static MutableComponent t(String key, Object... args) {
      return Component.literal(raw(key, args));
   }

   public static MutableComponent ok(String key, Object... args) {
      return t(key, args).withStyle(ChatFormatting.GREEN);
   }

   public static MutableComponent err(String key, Object... args) {
      return t(key, args).withStyle(ChatFormatting.RED);
   }

   public static MutableComponent info(String key, Object... args) {
      return t(key, args).withStyle(ChatFormatting.GRAY);
   }
}
