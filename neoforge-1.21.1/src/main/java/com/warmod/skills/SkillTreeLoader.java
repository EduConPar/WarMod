package com.warmod.skills;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.warmod.WarMod;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * Lee {@code data/<mod>/warmod_skill_trees/*.json} al arrancar y con cada {@code /reload}.
 *
 * <p>El id del árbol es el nombre del fichero sin namespace: un datapack del servidor que traiga su
 * propio {@code guerrero.json} sustituye al del mod, que es justo lo que se quiere para retocarlo.
 */
public final class SkillTreeLoader extends SimpleJsonResourceReloadListener {
   public static final String DIRECTORY = "warmod_skill_trees";

   public SkillTreeLoader() {
      super(new Gson(), DIRECTORY);
   }

   @Override
   protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
      // Los de warMod primero y los de datapacks después, para que un datapack pise al del mod.
      Map<String, JsonElement> byId = new LinkedHashMap<>();
      files.entrySet().stream()
         .sorted((a, b) -> Boolean.compare(!a.getKey().getNamespace().equals(WarMod.MOD_ID), !b.getKey().getNamespace().equals(WarMod.MOD_ID)))
         .forEach(entry -> byId.put(entry.getKey().getPath(), entry.getValue()));

      JsonObject accepted = new JsonObject();
      var trees = SkillTrees.parseAll(
         byId, (id, error) -> WarMod.LOGGER.error("Árbol de habilidades '{}' descartado: {}", id, error), accepted
      );
      SkillTrees.set(trees, accepted);
      WarMod.LOGGER.info("Árboles de habilidades cargados: {}", trees.keySet());
   }
}
