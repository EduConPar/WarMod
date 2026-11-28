package com.warmod.i18n;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.IllegalFormatException;
import java.util.Map;
import java.util.Map.Entry;

public final class Translations {
   private final Map<String, String> table;

   private Translations(Map<String, String> table) {
      this.table = table;
   }

   public String format(String key, Object... args) {
      String pattern = this.table.get(key);
      if (pattern == null) {
         return key;
      } else if (args.length == 0) {
         return pattern;
      } else {
         try {
            return String.format(pattern, args);
         } catch (IllegalFormatException var5) {
            return pattern;
         }
      }
   }

   public boolean has(String key) {
      return this.table.containsKey(key);
   }

   public static Translations load(Map<String, String> fallback, Map<String, String> overlay) {
      Map<String, String> merged = new HashMap<>(fallback);
      merged.putAll(overlay);
      return new Translations(merged);
   }

   public static Map<String, String> parseLangJson(InputStream in) throws IOException {
      Object var8;
      try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
         JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
         Map<String, String> map = new HashMap<>();

         for (Entry<String, JsonElement> entry : json.entrySet()) {
            map.put(entry.getKey(), entry.getValue().getAsString());
         }

         var8 = map;
      }

      return (Map<String, String>)var8;
   }
}
