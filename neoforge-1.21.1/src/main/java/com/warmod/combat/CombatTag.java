package com.warmod.combat;

import com.warmod.WarMod;
import com.warmod.i18n.Msg;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * Marca de combate entre jugadores, en cualquier sitio y también en guerra. Un golpe de otro jugador
 * marca a los dos durante {@code WarModConfig.combatTagSeconds}; desconectarse marcado mata al
 * personaje, y esa muerte cuenta como cualquier otra (la primera deja a una vida, la segunda lo
 * borra, en personajes; en guerra, además, la muerte de guerra de WarTicker).
 *
 * <p>Otros mods pueden marcar por su cuenta con {@link #tag}: bounty lo hace con cada avistamiento.
 */
public final class CombatTag {
   /** Bypasa armadura, encantamientos, resistencia, escudo y tótem: ver data/minecraft/tags/damage_type. */
   public static final ResourceKey<DamageType> COMBAT_LOG =
      ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, "combat_log"));

   private static final CombatTag INSTANCE = new CombatTag();

   private final Map<UUID, Long> clearAt = new HashMap<>();
   /** Último jugador que le pegó, para que la muerte por desconexión se la lleve él. */
   private final Map<UUID, UUID> lastAttacker = new HashMap<>();

   private CombatTag() {
   }

   public static CombatTag get() {
      return INSTANCE;
   }

   public boolean isTagged(UUID playerId) {
      return this.clearAt.containsKey(playerId);
   }

   /**
    * Solo cuenta el daño que llega a aplicarse: los golpes entre miembros de una party o dentro de
    * una zona protegida se cancelan antes y no marcan a nadie.
    */
   public void onDamaged(LivingEntity victim, DamageSource source) {
      if (!(victim instanceof ServerPlayer player) || !(source.getEntity() instanceof ServerPlayer attacker)
         || attacker == player || !taggable(player) || !taggable(attacker)) {
         return;
      }

      this.tag(player, attacker);
      // Si solo se marcase a la víctima, el agresor podría desconectarse en cuanto se le torciera la pelea.
      this.tag(attacker, player);
   }

   /**
    * Marca a un jugador, o le reinicia la cuenta si ya lo estaba.
    *
    * @param opponent con quién pelea, si se sabe: se le apunta la muerte si se desconecta. Null
    *     cuando la marca no viene de un golpe (un avistamiento de bounty, por ejemplo); entonces se
    *     conserva el último rival que tuviera.
    */
   public void tag(ServerPlayer player, ServerPlayer opponent) {
      if (WarMod.config.combatTagSeconds <= 0 || !taggable(player)) {
         return;
      }

      boolean fresh = !this.clearAt.containsKey(player.getUUID());
      this.clearAt.put(player.getUUID(), System.currentTimeMillis() + WarMod.config.combatTagSeconds * 1000L);
      if (opponent != null) {
         this.lastAttacker.put(player.getUUID(), opponent.getUUID());
      }

      if (fresh) {
         player.sendSystemMessage(opponent == null
            ? Msg.err("warmod.combat_tag.tagged_alone")
            : Msg.err("warmod.combat_tag.tagged", opponent.getGameProfile().getName()));
      }
   }

   /** Milisegundos que le quedan de marca, o 0 si no la tiene. */
   public long remaining(UUID playerId) {
      Long until = this.clearAt.get(playerId);
      return until == null ? 0L : Math.max(0L, until - System.currentTimeMillis());
   }

   private static boolean taggable(ServerPlayer player) {
      return !(player instanceof FakePlayer) && !player.isCreative() && !player.isSpectator();
   }

   /** Morir quita la marca: ya no hay nada de lo que huir. */
   public void onDeath(ServerPlayer player) {
      this.forget(player.getUUID());
   }

   /**
    * Desconectarse marcado es morir. Se hace aquí mismo, antes de que Minecraft guarde el fichero del
    * jugador: así se guarda muerto, y al volver le sale la pantalla de muerte como a quien sale del
    * juego sin reaparecer.
    */
   public void onLogout(ServerPlayer player) {
      UUID id = player.getUUID();
      if (!this.clearAt.containsKey(id)) {
         return;
      }

      UUID attackerId = this.lastAttacker.get(id);
      this.forget(id);
      MinecraftServer server = player.getServer();
      // Al apagar el servidor también se desconecta a todos: eso no es huir.
      if (server == null || !server.isRunning() || player.isDeadOrDying() || !taggable(player)) {
         return;
      }

      ServerPlayer attacker = attackerId == null ? null : server.getPlayerList().getPlayer(attackerId);
      String attackerName = attacker == null ? null : attacker.getGameProfile().getName();
      DamageSource source = new DamageSource(
         player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(COMBAT_LOG), attacker
      ) {
         @Override
         public Component getLocalizedDeathMessage(LivingEntity victim) {
            String name = victim.getDisplayName().getString();
            return attackerName == null
               ? Msg.t("warmod.combat_tag.death", name)
               : Msg.t("warmod.combat_tag.death.player", name, attackerName);
         }
      };
      // Si otro mod cancela la muerte (bounty captura al cazado en vez de matarlo), se respeta.
      player.hurt(source, Float.MAX_VALUE);
      WarMod.LOGGER.info("{} se desconectó en combate{}: muerte forzada ({})", player.getGameProfile().getName(),
         attackerName == null ? "" : " contra " + attackerName, player.isDeadOrDying() ? "muerto" : "la muerte la canceló otro mod");
   }

   /** Cuenta atrás en la barra de acción y aviso al quedar libre. */
   public void tick(MinecraftServer server) {
      if (server.getTickCount() % 20 != 0) {
         return;
      }

      long now = System.currentTimeMillis();
      Iterator<Entry<UUID, Long>> it = this.clearAt.entrySet().iterator();
      while (it.hasNext()) {
         Entry<UUID, Long> entry = it.next();
         ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
         if (player == null) {
            continue;
         }

         if (now >= entry.getValue()) {
            it.remove();
            this.lastAttacker.remove(entry.getKey());
            player.sendSystemMessage(Msg.ok("warmod.war.combat_tag.cleared"), true);
         } else {
            long seconds = Math.max(1L, (entry.getValue() - now + 999L) / 1000L);
            player.sendSystemMessage(Msg.err("warmod.war.combat_tag.countdown", String.valueOf(seconds)), true);
         }
      }
   }

   private void forget(UUID id) {
      this.clearAt.remove(id);
      this.lastAttacker.remove(id);
   }
}
