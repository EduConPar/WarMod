package com.warmod.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.warmod.dynmap.DynmapBridge;
import com.warmod.state.WarState;
import java.util.List;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.CommandSourceStack;

final class WarSuggestions {
   private WarSuggestions() {
   }

   static SuggestionProvider<CommandSourceStack> zones(WarState state) {
      return (ctx, builder) -> SharedSuggestionProvider.suggest(state.zones().stream().map(z -> z.id), builder);
   }

   static SuggestionProvider<CommandSourceStack> capitals(WarState state) {
      return (ctx, builder) -> SharedSuggestionProvider.suggest(state.zones().stream().filter(z -> !z.isColony()).map(z -> z.id), builder);
   }

   /** Regiones de la zona nombrada en el argumento "zone" que precede a este. */
   static SuggestionProvider<CommandSourceStack> regionsOfZone(WarState state) {
      return (ctx, builder) -> {
         String zoneArg;
         try {
            zoneArg = StringArgumentType.getString(ctx, "zone");
         } catch (IllegalArgumentException var5) {
            return builder.buildFuture();
         }

         return SharedSuggestionProvider.suggest(
            state.resolveZone(zoneArg).map(z -> z.regions.keySet().stream().map(WarSuggestions::quoteIfNeeded)).orElseGet(java.util.stream.Stream::of), builder
         );
      };
   }

   static SuggestionProvider<CommandSourceStack> factions(WarState state) {
      return (ctx, builder) -> SharedSuggestionProvider.suggest(state.factions().stream().map(f -> f.id), builder);
   }

   static SuggestionProvider<CommandSourceStack> markerSets(DynmapBridge bridge) {
      return (ctx, builder) -> SharedSuggestionProvider.suggest(bridge.markerSetIds().stream().map(WarSuggestions::quoteIfNeeded), builder);
   }

   static SuggestionProvider<CommandSourceStack> markers(DynmapBridge bridge) {
      return (ctx, builder) -> {
         String setId;
         try {
            setId = StringArgumentType.getString(ctx, "markerset");
         } catch (IllegalArgumentException var5) {
            return builder.buildFuture();
         }

         return SharedSuggestionProvider.suggest(bridge.areaMarkerIds(setId).stream().map(WarSuggestions::quoteIfNeeded), builder);
      };
   }

   /**
    * Bandos de una guerra: naciones y facciones a la vez, porque desde que declarar es cosa de quien
    * gobierna, el objetivo puede ser cualquiera de las dos.
    */
   static SuggestionProvider<CommandSourceStack> sides(WarState state) {
      return (ctx, builder) -> {
         state.zones().forEach(z -> builder.suggest(quoteIfNeeded(z.id)));
         state.factions().forEach(f -> builder.suggest(quoteIfNeeded(f.id)));
         return builder.buildFuture();
      };
   }

   /** Guerras en curso, por id. */
   static SuggestionProvider<CommandSourceStack> wars(WarState state) {
      return (ctx, builder) -> {
         state.wars().forEach(w -> builder.suggest(quoteIfNeeded(w.id)));
         return builder.buildFuture();
      };
   }

   static String quoteIfNeeded(String id) {
      return id.matches("[0-9A-Za-z_\\-.+]+") ? id : "\"" + id.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
   }

   static SuggestionProvider<CommandSourceStack> colors() {
      return (ctx, builder) -> SharedSuggestionProvider.suggest(List.of("CC2222", "2266CC", "22AA44", "DDAA00", "8833CC"), builder);
   }
}
