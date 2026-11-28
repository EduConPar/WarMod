package com.warmod.api;

import com.warmod.WarMod;
import java.lang.reflect.Field;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Lo que un personaje <b>sabe</b>: hechizos aprendidos (Iron's Spellbooks), habilidades de Epic Fight
 * y lo que diga {@code characterKnowledgeAttachments} (por defecto, los patrones de joyería de Iron's
 * Gems 'n Jewelry).
 *
 * <p>Esos mods lo guardan en el jugador, así que sin esto lo compartían todos sus personajes y
 * sobrevivía a la muerte definitiva. Aquí se guarda con cada personaje, se cambia al cambiar de
 * personaje y se borra con él.
 *
 * <p>Si un personaje se guardó antes de que existiera esto, no trae la clave y {@link #restore} no toca
 * nada: se queda con lo que el jugador sabía, en vez de quitárselo todo.
 */
public final class CharacterKnowledge {
   private static final String SPELLS = "spells";
   private static final String EPIC_FIGHT = "epicfight";
   private static final String ATTACHMENTS = "attachments";
   /** Para restaurar en Epic Fight en cuanto monte al jugador (al entrar aún no lo ha hecho). */
   private static final CompoundTag FRESH = new CompoundTag();
   private static final java.util.Map<java.util.UUID, CompoundTag> PENDING_EPIC_FIGHT = new java.util.concurrent.ConcurrentHashMap<>();

   private CharacterKnowledge() {
   }

   static CompoundTag export(ServerPlayer player) {
      CompoundTag tag = new CompoundTag();
      if (WarMod.ironsSpellbooksLoaded) {
         tag.put(SPELLS, com.warmod.compat.SpellbookCompat.exportLearned(player));
      }

      CompoundTag pending = PENDING_EPIC_FIGHT.get(player.getUUID());
      if (pending != null) {
         // Lo que tiene puesto aún no es suyo: es lo que le toca en cuanto Epic Fight esté listo.
         if (pending != FRESH) {
            tag.put(EPIC_FIGHT, pending);
         }
      } else if (WarMod.epicFightLoaded) {
         CompoundTag skills = com.warmod.compat.EpicFightCompat.exportSkills(player);
         if (skills != null) {
            tag.put(EPIC_FIGHT, skills);
         }
      }

      CompoundTag attachments = new CompoundTag();
      for (String id : WarMod.config.characterKnowledgeAttachments) {
         AttachmentType<?> type = type(id);
         if (type != null && player.hasData(type)) {
            Tag saved = write(player, type);
            if (saved != null) {
               attachments.put(id, saved);
            }
         }
      }

      tag.put(ATTACHMENTS, attachments);
      return tag;
   }

   /** Le deja lo que sabía ese personaje. Sin datos guardados (personaje de antes), no toca nada. */
   static void restore(ServerPlayer player, CompoundTag tag) {
      if (tag.isEmpty()) {
         return;
      }

      if (WarMod.ironsSpellbooksLoaded) {
         com.warmod.compat.SpellbookCompat.restoreLearned(player, tag.getList(SPELLS, Tag.TAG_STRING));
      }

      if (WarMod.epicFightLoaded) {
         epicFight(player, tag.contains(EPIC_FIGHT) ? tag.getCompound(EPIC_FIGHT) : null);
      }

      CompoundTag attachments = tag.getCompound(ATTACHMENTS);
      for (String id : WarMod.config.characterKnowledgeAttachments) {
         AttachmentType<?> type = type(id);
         if (type == null) {
            continue;
         }

         if (attachments.contains(id)) {
            read(player, type, attachments.get(id));
         } else {
            player.removeData(type);
            sync(player, type);
         }
      }
   }

   /** Se olvida todo: el personaje ya no existe, y el siguiente empieza sin saber nada. */
   static void wipe(ServerPlayer player) {
      if (WarMod.ironsSpellbooksLoaded) {
         com.warmod.compat.SpellbookCompat.restoreLearned(player, new ListTag());
      }

      if (WarMod.epicFightLoaded) {
         epicFight(player, null);
      }

      for (String id : WarMod.config.characterKnowledgeAttachments) {
         AttachmentType<?> type = type(id);
         if (type != null) {
            player.removeData(type);
            sync(player, type);
         }
      }
   }

   /** Las de Epic Fight, ya o en cuanto monte al jugador. null = las de un jugador recién llegado. */
   private static void epicFight(ServerPlayer player, CompoundTag skills) {
      if (com.warmod.compat.EpicFightCompat.restoreSkills(player, skills)) {
         PENDING_EPIC_FIGHT.remove(player.getUUID());
      } else {
         PENDING_EPIC_FIGHT.put(player.getUUID(), skills == null ? FRESH : skills);
      }
   }

   /** Lo llama el repaso de cada segundo, antes de devolver las habilidades de los árboles. */
   public static void retryPending(net.minecraft.server.MinecraftServer server) {
      if (PENDING_EPIC_FIGHT.isEmpty()) {
         return;
      }

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         CompoundTag skills = PENDING_EPIC_FIGHT.get(player.getUUID());
         if (skills != null && com.warmod.compat.EpicFightCompat.restoreSkills(player, skills == FRESH ? null : skills)) {
            PENDING_EPIC_FIGHT.remove(player.getUUID());
            // Leer el estado guardado quita las de los árboles: se le vuelven a dar.
            com.warmod.skills.SkillManager.grantEpicFight(player);
         }
      }
   }

   // --- attachments genéricos ------------------------------------------------------------------

   private static AttachmentType<?> type(String id) {
      ResourceLocation key = ResourceLocation.tryParse(id);
      return key == null ? null : NeoForgeRegistries.ATTACHMENT_TYPES.get(key);
   }

   /**
    * El serializador de un attachment. NeoForge no lo expone (es el que usa al guardar el jugador), y
    * usarlo es la única forma de guardar los datos de otro mod sin inventarse su formato.
    */
   @SuppressWarnings("unchecked")
   private static <T> IAttachmentSerializer<Tag, T> serializer(AttachmentType<T> type) {
      try {
         Field field = AttachmentType.class.getDeclaredField("serializer");
         field.setAccessible(true);
         return (IAttachmentSerializer<Tag, T>) field.get(type);
      } catch (ReflectiveOperationException e) {
         WarMod.LOGGER.error("No se pudo leer el serializador de un attachment", e);
         return null;
      }
   }

   private static <T> Tag write(ServerPlayer player, AttachmentType<T> type) {
      IAttachmentSerializer<Tag, T> serializer = serializer(type);
      try {
         return serializer == null ? null : serializer.write(player.getData(type), player.registryAccess());
      } catch (RuntimeException e) {
         WarMod.LOGGER.error("No se pudo guardar el conocimiento {} de {}", NeoForgeRegistries.ATTACHMENT_TYPES.getKey(type),
            player.getGameProfile().getName(), e);
         return null;
      }
   }

   private static <T> void read(ServerPlayer player, AttachmentType<T> type, Tag tag) {
      IAttachmentSerializer<Tag, T> serializer = serializer(type);
      if (serializer == null) {
         return;
      }

      try {
         player.setData(type, serializer.read(player, tag, player.registryAccess()));
         sync(player, type);
      } catch (RuntimeException e) {
         WarMod.LOGGER.error("No se pudo devolver el conocimiento {} a {}", NeoForgeRegistries.ATTACHMENT_TYPES.getKey(type),
            player.getGameProfile().getName(), e);
      }
   }

   /**
    * Si los datos tienen un {@code sync(ServerPlayer)} —el de Iron's Gems 'n Jewelry lo tiene—, se
    * llama: así el cliente se entera del cambio sin tener que reconectar.
    */
   private static void sync(ServerPlayer player, AttachmentType<?> type) {
      Object data = player.getData(type);
      try {
         data.getClass().getMethod("sync", ServerPlayer.class).invoke(data, player);
      } catch (NoSuchMethodException e) {
         // No tiene: se enterará al reconectar.
      } catch (ReflectiveOperationException | RuntimeException e) {
         WarMod.LOGGER.warn("No se pudo sincronizar {} con {}", NeoForgeRegistries.ATTACHMENT_TYPES.getKey(type),
            player.getGameProfile().getName(), e);
      }
   }
}
