package com.warmod.compat;

import com.warmod.WarMod;
import com.warmod.config.WarModConfig;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.item.ItemStack;
import yesman.epicfight.api.event.EpicFightEventHooks;
import yesman.epicfight.registry.entries.EpicFightAttributes;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.WeaponCategory;

/**
 * Todo lo que warMod le añade a Epic Fight: coste de stamina por golpe, regeneración propia, descanso
 * de hoguera y que la stamina sobreviva a cerrar sesión.
 *
 * <p>Es lo que quedó al retirar Stamina Interactions Reworked. De aquel mod sobraban la penalización
 * al llegar a cero y la postura de «cansado», y ninguna de las dos se podía apagar: su
 * {@code StaminaMonitor} no miraba la config, y la animación se inyecta con un manejador que Mixin
 * renombra al fusionarlo, así que no hay a qué engancharse.
 *
 * <p>Esta clase se compila contra Epic Fight, así que <b>no se puede tocar si no está instalado</b>:
 * quien la llame comprueba antes {@link WarMod#epicFightLoaded}.
 */
public final class EpicFightCompat {
   private static final ResourceLocation REST_STAMINA =
      ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, "campfire_rest_stamina");
   /** Anula la regeneración nativa de Epic Fight cuando la lleva warMod. */
   private static final ResourceLocation REGEN_OFF =
      ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, "stamina_regen_off");

   /** Dónde va la stamina guardada dentro del NBT persistente del jugador. */
   private static final String NBT_ROOT = "warmod";
   private static final String NBT_STAMINA = "stamina";

   /** Cada cuánto se regenera. Cinco ticks es cuatro veces por segundo: se ve fluido y no cuesta nada. */
   private static final int REGEN_TICKS = 5;
   /** El barrido caro —buscar hoguera y caducar el descanso— va una vez por segundo. */
   private static final int SLOW_TICKS = 20;

   private static final int REST_REQUIRED_TICKS = 200;
   private static final int REST_BUFF_TICKS = 3600;
   private static final int CAMPFIRE_RADIUS = 5;

   private static final Map<WeaponCategory, Float> COSTS = new HashMap<>();
   /** Ticks seguidos junto a la hoguera. Se olvida al alejarse o al levantarse. */
   private static final Map<UUID, Integer> RESTING = new HashMap<>();
   /** Cuándo se le acaba el descanso a cada uno, en ticks de mundo. */
   private static final Map<UUID, Long> RESTED_UNTIL = new HashMap<>();
   /** La última stamina vista, para saber cuándo alguien ha gastado. */
   private static final Map<UUID, Float> LAST_SEEN = new HashMap<>();
   /** Cuándo gastó por última vez, que es lo que retrasa la regeneración. */
   private static final Map<UUID, Long> LAST_SPENT = new HashMap<>();
   /** Stamina leída del disco que aún no se ha podido devolver. */
   private static final Map<UUID, Float> PENDING_RESTORE = new HashMap<>();

   private static int fastCounter;
   private static int slowCounter;

   private EpicFightCompat() {
   }

   /**
    * Se suscribe al golpe. El evento es de Epic Fight, no de NeoForge: tiene su propio bus, y este es
    * el único punto que ve un ataque ya validado y todavía cancelable.
    */
   public static void init() {
      EpicFightEventHooks.Player.COMBO_ATTACK.registerEvent(event -> {
         PlayerPatch<?> patch = event.getPlayerPatch();
         float cost = costFor(patch);
         if (cost <= 0.0F) {
            return;
         }

         // Se le pregunta a Epic Fight cuánto cuesta de verdad: hay habilidades y objetos que abaratan
         // el consumo, y saltárselo sería cobrar de más a quien se lo ha ganado.
         float actual = patch.getModifiedStaminaConsume(cost);
         if (patch.getStamina() < actual) {
            event.cancel();
            return;
         }

         patch.setStamina(patch.getStamina() - actual);

         // Se apunta el gasto aquí mismo. El barrido también lo detectaría al ver bajar la stamina,
         // pero solo mira cada cinco ticks: un golpe y su recuperación podrían caber entre dos
         // miradas y el retraso no llegaría a aplicarse nunca.
         if (patch.getOriginal() instanceof net.minecraft.world.entity.player.Player player) {
            LAST_SPENT.put(player.getUUID(), player.level().getGameTime());
            LAST_SEEN.put(player.getUUID(), patch.getStamina());
         }
      });

      // Las habilidades especiales de arma son cosa del guerrero. Se corta al lanzarlas y no al
      // aprenderlas: el arma puede llevar la suya de fábrica, así que prohibir el libro no bastaría.
      EpicFightEventHooks.Player.CAST_SKILL.registerEvent(event -> {
         if (!WarMod.config.epicFightWarriorOnlyWeaponSkills) {
            return;
         }

         if (event.getSkillContainer().getSlot() != yesman.epicfight.skill.SkillSlots.WEAPON_INNATE) {
            return;
         }

         if (!(event.getPlayerPatch().getOriginal() instanceof net.minecraft.server.level.ServerPlayer player)) {
            return;
         }

         // Las tiene el guerrero y quien haya comprado su árbol, que empieza justo por esta habilidad.
         if (!com.warmod.skills.SkillManager.hasAccess(player, com.warmod.classes.PlayerClass.WARRIOR)) {
            // setSkillExecutable en vez de cancel: así Epic Fight lo trata como una habilidad que no
            // se puede ejecutar y no se come la pulsación ni deja la animación a medias.
            event.setSkillExecutable(false);
            event.cancel();
            player.sendSystemMessage(com.warmod.i18n.Msg.err("warmod.class.denied_weapon_skill", com.warmod.classes.PlayerClass.WARRIOR.label()));
         }
      });
   }

   /**
    * Traduce los nombres de la config a categorías de verdad.
    *
    * <p>Va en el arranque del servidor y no en el constructor del mod, y no es un detalle: las
    * categorías de Epic Fight son un <i>enum extensible</i> que se rellena durante la carga, así que
    * al construirse warMod todavía no existe ninguna y todas las búsquedas devuelven null. Se
    * descubrió arrancando un servidor de verdad, no leyendo el código.
    */
   /**
    * Epic Fight dibuja el cuerpo de los jugadores con el giro de su propio parche, que solo se actualiza
    * con la entidad en el mundo. Para una figura que no lo está (el busto de la pantalla de personajes)
    * se queda a 0 y el cuerpo sale de espaldas: aquí se le pone el mismo giro que a la entidad.
    */
   public static void alignRenderYaw(net.minecraft.world.entity.LivingEntity entity, float yaw) {
      yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch<?> patch =
         EpicFightCapabilities.getEntityPatch(entity, yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch.class);
      if (patch != null) {
         patch.setYRot(yaw);
         patch.setYRotO(yaw);
      }
   }

   public static void onServerStarted(Map<String, Double> configured) {
      COSTS.clear();
      if (configured == null) {
         return;
      }

      configured.forEach((name, cost) -> {
         WeaponCategory category = WeaponCategory.ENUM_MANAGER.get(name.toUpperCase(Locale.ROOT));
         if (category == null) {
            WarMod.LOGGER.warn("Epic Fight: categoría de arma desconocida '{}' en la config; se ignora", name);
            return;
         }

         COSTS.put(category, cost.floatValue());
      });

      WarMod.LOGGER.info("Epic Fight: {} categorías de arma con coste de stamina", COSTS.size());
   }

   /**
    * Fija las reglas de juego que pide la config.
    *
    * <p>Se hace con el propio comando {@code /gamerule} y no tocando el objeto de la regla a mano,
    * porque la clave de las reglas de Epic Fight no es pública. De paso vale para cualquier regla,
    * suya o de vanilla, y se encarga ella sola de avisar a los clientes.
    */
   public static void applyGameRules(MinecraftServer server, Map<String, String> rules) {
      if (rules == null || rules.isEmpty()) {
         return;
      }

      var source = server.createCommandSourceStack().withSuppressedOutput().withPermission(4);
      rules.forEach((rule, value) -> {
         try {
            server.getCommands().performPrefixedCommand(source, "gamerule " + rule + " " + value);
            WarMod.LOGGER.info("Epic Fight: regla de juego {} = {}", rule, value);
         } catch (Exception e) {
            WarMod.LOGGER.warn("No se pudo fijar la regla de juego {}", rule, e);
         }
      });
   }

   private static float costFor(PlayerPatch<?> patch) {
      CapabilityItem item = patch.getPrimaryItemCapability();
      if (item == null) {
         return 0.0F;
      }

      Float cost = COSTS.get(EpicFightCategories.of(item));
      return cost == null ? 0.0F : cost;
   }

   /**
    * Le borra al jugador las habilidades de Epic Fight: las equipadas y las aprendidas.
    *
    * <p>Se llama al cambiar de clase. Sin esto, un guerrero que se pasa a mago se lleva puestas las
    * habilidades que aprendió, y como el libro ya no puede abrirlas tampoco hay forma de quitárselas:
    * se quedarían para siempre.
    */
   public static void resetSkills(ServerPlayer player) {
      // Se usa el comando de Epic Fight y no su método directamente, y es la diferencia entre que
      // funcione y que deje al jugador roto.
      //
      // Llamar a clearContainersAndLearnedSkills borra el estado del servidor pero el cliente se
      // queda con el suyo: los huecos siguen pintados como ocupados, la habilidad ya no está, y
      // encima cuenta como aprendida, así que no se puede volver a aprender. El comando hace lo mismo
      // y además manda el paquete que pone al cliente al día, que es la parte que faltaba.
      MinecraftServer server = player.getServer();
      if (server == null) {
         return;
      }

      server.getCommands().performPrefixedCommand(
         server.createCommandSourceStack().withSuppressedOutput().withPermission(4),
         "epicfight skill clear " + player.getGameProfile().getName()
      );
   }

   // --- persistencia ---------------------------------------------------------------------------

   /**
    * Guarda la stamina al salir. Va en el NBT persistente del jugador y no en un fichero aparte
    * porque es un dato suyo: si se borra su partida, se va con ella.
    */
   public static void onLogout(ServerPlayer player) {
      ServerPlayerPatch patch = patchOf(player);
      if (patch != null) {
         CompoundTag root = player.getPersistentData().getCompound(NBT_ROOT);
         root.putFloat(NBT_STAMINA, patch.getStamina());
         player.getPersistentData().put(NBT_ROOT, root);
      }

      forget(player.getUUID());
   }

   /**
    * Apunta la stamina que había que devolver. <b>No se aplica aquí</b>: al entrar, Epic Fight todavía
    * no ha terminado de montar el parche del jugador, así que ponerla ahora se pierde. Se deja
    * pendiente y la devuelve el primer barrido que encuentre el parche listo.
    */
   public static void onLogin(ServerPlayer player) {
      CompoundTag root = player.getPersistentData().getCompound(NBT_ROOT);
      if (root.contains(NBT_STAMINA)) {
         PENDING_RESTORE.put(player.getUUID(), root.getFloat(NBT_STAMINA));
      }
   }

   public static void forget(UUID player) {
      RESTING.remove(player);
      RESTED_UNTIL.remove(player);
      LAST_SEEN.remove(player);
      LAST_SPENT.remove(player);
      PENDING_RESTORE.remove(player);
   }

   // --- barrido --------------------------------------------------------------------------------

   public static void tick(MinecraftServer server) {
      WarModConfig config = WarMod.config;
      if (config == null) {
         return;
      }

      long now = server.overworld().getGameTime();
      boolean fast = ++fastCounter >= REGEN_TICKS;
      boolean slow = ++slowCounter >= SLOW_TICKS;
      if (fast) {
         fastCounter = 0;
      }

      if (slow) {
         slowCounter = 0;
      }

      if (!fast && !slow) {
         return;
      }

      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         ServerPlayerPatch patch = patchOf(player);
         if (patch == null) {
            continue;
         }

         UUID id = player.getUUID();

         Float pending = PENDING_RESTORE.remove(id);
         if (pending != null) {
            patch.setStamina(Math.min(pending, patch.getMaxStamina()));
            LAST_SEEN.put(id, patch.getStamina());
         }

         if (fast && config.epicFightCustomStaminaRegen) {
            // Se reafirma en cada barrido y no solo al entrar. Cuesta un acceso a un mapa, y a cambio
            // deja de importar en qué momento exacto Epic Fight rehace los atributos del jugador: si
            // en algún punto recupera su regeneración, en cinco ticks vuelve a estar apagada. Sin
            // esto, un modificador que se pierda deja la stamina llenándose de golpe y sin avisar.
            applyRegenOwnership(player, true);
            regenerate(player, patch, id, now, config);
         }

         if (slow && config.epicFightCampfireRest) {
            campfire(player, id, now, config);
         }
      }
   }

   /**
    * La regeneración propia.
    *
    * <p>El retraso se dispara al detectar que la stamina ha <i>bajado</i>, no al cobrar el golpe, y es
    * a propósito: así también cuentan los esquives, las guardias y cualquier habilidad de Epic Fight o
    * de un addon, sin tener que conocerlas.
    */
   private static void regenerate(ServerPlayer player, ServerPlayerPatch patch, UUID id, long now, WarModConfig config) {
      float stamina = patch.getStamina();
      float max = patch.getMaxStamina();
      float previous = LAST_SEEN.getOrDefault(id, stamina);

      if (stamina < previous) {
         LAST_SPENT.put(id, now);
         LAST_SEEN.put(id, stamina);
         return;
      }

      if (stamina >= max) {
         LAST_SEEN.put(id, stamina);
         return;
      }

      // Dos relojes, y hacen falta los dos.
      //
      // El primero es de Epic Fight: `tickSinceLastAction` se queda congelado mientras dura la
      // animación y solo empieza a contar cuando el jugador puede volver a actuar. Es lo que arregla
      // el fallo de que la recuperación pareciera instantánea: el evento del golpe salta al
      // *iniciarlo*, así que midiendo desde ahí el retraso se consumía entero durante el propio
      // mandoble y la stamina volvía nada más terminar. De paso cubre gratis esquives y guardias.
      //
      // El segundo es el nuestro, por si la stamina baja sin que Epic Fight lo considere una acción
      // suya —otro addon, un comando—, que su contador no vería.
      long spent = LAST_SPENT.getOrDefault(id, 0L);
      int delay = config.epicFightStaminaRegenDelayTicks;
      if (patch.getTickSinceLastAction() < delay || now - spent < delay) {
         LAST_SEEN.put(id, stamina);
         return;
      }

      if (config.epicFightStaminaDebug) {
         WarMod.LOGGER.info(
            "Stamina de {}: {}/{} · regen de Epic Fight en {} · gasto hace {} ticks · sin actuar {} ticks",
            player.getGameProfile().getName(),
            String.format("%.1f", stamina),
            String.format("%.1f", max),
            String.format("%.2f", player.getAttributeValue(
               net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE.wrapAsHolder(EpicFightAttributes.STAMINA_REGEN.get())
            )),
            now - spent,
            patch.getTickSinceLastAction()
         );
      }

      double perSecond = config.epicFightStaminaRegenPerSecond;
      if (RESTED_UNTIL.containsKey(id)) {
         perSecond *= config.epicFightCampfireRegenMultiplier;
      }

      // La estadística de recuperación del árbol, que multiplica igual que el descanso de hoguera.
      perSecond *= com.warmod.skills.SkillManager.staminaRegenMultiplier(player);

      float gained = (float)(perSecond * REGEN_TICKS / 20.0);
      patch.setStamina(Math.min(max, stamina + gained));
      LAST_SEEN.put(id, patch.getStamina());
   }

   // --- hoguera --------------------------------------------------------------------------------

   private static void campfire(ServerPlayer player, UUID id, long now, WarModConfig config) {
      Long until = RESTED_UNTIL.get(id);
      if (until != null && now >= until) {
         RESTED_UNTIL.remove(id);
         removeModifier(player, EpicFightAttributes.MAX_STAMINA.get(), REST_STAMINA);
      }

      if (!player.isCrouching() || !nearCampfire(player)) {
         RESTING.remove(id);
         return;
      }

      if (RESTING.merge(id, SLOW_TICKS, Integer::sum) < REST_REQUIRED_TICKS) {
         return;
      }

      RESTING.remove(id);
      grantRest(player, id, now, config);
   }

   private static boolean nearCampfire(ServerPlayer player) {
      Level level = player.level();
      BlockPos at = player.blockPosition();

      for (BlockPos pos : BlockPos.betweenClosed(
         at.offset(-CAMPFIRE_RADIUS, -CAMPFIRE_RADIUS, -CAMPFIRE_RADIUS),
         at.offset(CAMPFIRE_RADIUS, CAMPFIRE_RADIUS, CAMPFIRE_RADIUS)
      )) {
         var state = level.getBlockState(pos);
         // Solo cuenta encendida: dormir junto a una hoguera apagada no es descansar.
         if ((state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)) && state.getValue(CampfireBlock.LIT)) {
            return true;
         }
      }

      return false;
   }

   /**
    * El premio del descanso: más stamina máxima, más regeneración y los dos efectos de vanilla.
    *
    * <p>La stamina de más va como modificador <b>transitorio</b> y no como efecto propio. Un
    * transitorio no se guarda en el NBT, así que un servidor que se cae a mitad del buff no deja a
    * nadie con stamina de más para siempre. La regeneración extra no es un atributo: la aplica
    * directamente {@link #regenerate}, porque la regeneración nativa está apagada y multiplicar su
    * atributo no haría nada.
    */
   private static void grantRest(ServerPlayer player, UUID id, long now, WarModConfig config) {
      AttributeInstance stamina = instanceOf(player, EpicFightAttributes.MAX_STAMINA.get());
      if (stamina != null) {
         stamina.removeModifier(REST_STAMINA);
         stamina.addTransientModifier(
            new AttributeModifier(REST_STAMINA, config.epicFightCampfireBonusStamina, AttributeModifier.Operation.ADD_VALUE)
         );
      }

      RESTED_UNTIL.put(id, now + REST_BUFF_TICKS);
      player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, REST_BUFF_TICKS, 0, true, false, true));
      player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, REST_BUFF_TICKS, 0, true, false, true));
      player.sendSystemMessage(com.warmod.i18n.Msg.ok("warmod.stamina.rested"));
   }

   // --- utilidades -----------------------------------------------------------------------------

   /**
    * Apaga la regeneración nativa de Epic Fight multiplicando su atributo por cero. Su código hace
    * {@code if (regen > 0)} antes de regenerar, así que con el atributo a cero se aparta solo y no hay
    * dos regeneraciones sumándose a espaldas la una de la otra.
    */
   /**
    * La categoría que Epic Fight le da a ese objeto, o null si no le da ninguna.
    *
    * <p>Existe para diagnosticar: un arma sin categoría no entra en modo de combate ni cuesta
    * stamina, y desde fuera las dos cosas parecen bugs distintos cuando son la misma. Poder
    * preguntárselo al servidor ahorra adivinar cuál de las 230 armas de un mod se ha quedado fuera.
    */
   /**
    * Por qué un objeto tiene la categoría que tiene, en tres niveles.
    *
    * <p>{@code fist} es lo que Epic Fight devuelve cuando no encuentra nada, así que por sí sola no dice
    * dónde se perdió la capacidad. Esto separa los tres sitios posibles: el mapa donde la cargan los
    * datapacks, el proveedor que la sirve y la capability de NeoForge que la pega al objeto.
    */
   public static String diagnose(ItemStack stack) {
      CapabilityItem inMap = EpicFightCapabilities.ITEM_CAPABILITY_PROVIDER.get(stack.getItem());
      CapabilityItem fromProvider = EpicFightCapabilities.ITEM_CAPABILITY_PROVIDER.getCapability(stack, null);
      CapabilityItem attached = stack.getCapability(EpicFightCapabilities.CAPABILITY_ITEM);
      return "mapa=" + describe(inMap) + " proveedor=" + describe(fromProvider) + " capability=" + describe(attached);
   }

   private static String describe(CapabilityItem capability) {
      if (capability == null) {
         return "null";
      }

      if (capability == CapabilityItem.EMPTY) {
         return "EMPTY";
      }

      WeaponCategory category = capability.getWeaponCategory();
      String effective = EpicFightCategories.nameOf(capability);
      String declared = category == null ? "?" : category.toString().toLowerCase(java.util.Locale.ROOT);
      return capability.getClass().getSimpleName() + "/" + declared + (declared.equals(effective) ? "" : "→" + effective);
   }

   public static String weaponCategoryOf(ItemStack stack) {
      if (stack.isEmpty()) {
         return null;
      }

      CapabilityItem capability = EpicFightCapabilities.getItemStackCapability(stack);
      if (capability == null) {
         return null;
      }

      return EpicFightCategories.nameOf(capability);
   }

   public static void applyRegenOwnership(ServerPlayer player, boolean warmodOwnsIt) {
      AttributeInstance regen = instanceOf(player, EpicFightAttributes.STAMINA_REGEN.get());
      if (regen == null) {
         return;
      }

      regen.removeModifier(REGEN_OFF);
      if (warmodOwnsIt) {
         regen.addTransientModifier(
            new AttributeModifier(REGEN_OFF, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)
         );
      }
   }

   // --- habilidades que dan los árboles -----------------------------------------------------------

   /**
    * Aprende y equipa una habilidad de Epic Fight. Es lo que hace {@code /epicfight skill add}, paquetes
    * al cliente incluidos: sin ellos pasaría lo mismo que se cuenta en {@link #resetSkills}.
    *
    * <p>Si el hueco ya tenía otra habilidad de la misma categoría —una esquiva aprendida antes con un
    * libro—, se sustituye.
    *
    * @return false si la habilidad no existe o Epic Fight no la acepta en ese hueco.
    */
   public static com.warmod.skills.SkillGrant learnSkill(ServerPlayer player, String skillId) {
      ResourceLocation id = ResourceLocation.tryParse(skillId);
      ServerPlayerPatch patch = patchOf(player);
      if (id == null || patch == null) {
         return com.warmod.skills.SkillGrant.FAILED;
      }

      java.util.Optional<? extends net.minecraft.core.Holder<yesman.epicfight.skill.Skill>> holder =
         yesman.epicfight.registry.EpicFightRegistries.SKILL.getHolder(id);
      if (holder.isEmpty()) {
         WarMod.LOGGER.warn("La habilidad de Epic Fight '{}' de un árbol no existe", skillId);
         return com.warmod.skills.SkillGrant.FAILED;
      }

      yesman.epicfight.skill.Skill skill = holder.get().value();
      yesman.epicfight.world.capabilities.skill.PlayerSkills skills = patch.getPlayerSkills();

      // Si ya la lleva puesta, hecho. Hay que mirarlo antes: Epic Fight arranca con Guard en su hueco, y su
      // setSkill devuelve «no» cuando le pides poner la que ya estaba, así que sin esto comprar Guard fallaba.
      if (skills.isEquipping(skill)) {
         learn(player, skills, skill, holder.get());
         return com.warmod.skills.SkillGrant.EQUIPPED;
      }

      // Los huecos, en el orden en que los enseña el menú de habilidades. Se piden con getSkillContainersFor
      // porque es lo que recorta warMod al límite de pasivas: así no se equipa nada en un hueco invisible.
      java.util.List<yesman.epicfight.skill.SkillContainer> slots = skills.getSkillContainersFor(skill.getCategory())
         .stream()
         .sorted(java.util.Comparator.comparingInt(container -> container.getSlot().universalOrdinal()))
         .toList();

      yesman.epicfight.skill.SkillContainer container = slots.stream()
         .filter(yesman.epicfight.skill.SkillContainer::isEmpty)
         .findFirst()
         .orElse(null);

      // Sin hueco libre: las pasivas se quedan aprendidas y las cambia el jugador —son muchas y los huecos,
      // pocos—; las demás categorías tienen un hueco único (esquiva, guardia, movilidad, identidad), así que
      // la nueva sustituye a la que hubiera, que sigue aprendida y se puede volver a poner.
      if (container == null) {
         if (slots.isEmpty()) {
            // Ni un hueco donde ponerla: solo vale si al menos se puede aprender.
            if (!skill.getCategory().learnable()) {
               WarMod.LOGGER.warn("La habilidad '{}' no tiene hueco donde ponerse ni se puede aprender", skillId);
               return com.warmod.skills.SkillGrant.FAILED;
            }

            learn(player, skills, skill, holder.get());
            return com.warmod.skills.SkillGrant.LEARNED;
         }

         if (skill.getCategory() == yesman.epicfight.skill.SkillCategories.PASSIVE) {
            learn(player, skills, skill, holder.get());
            return com.warmod.skills.SkillGrant.LEARNED;
         }

         container = slots.get(0);
      }

      if (!container.setSkill(skill)) {
         learn(player, skills, skill, holder.get());
         return skills.hasLearned(skill) ? com.warmod.skills.SkillGrant.LEARNED : com.warmod.skills.SkillGrant.FAILED;
      }

      if (skill.getCategory().learnable()) {
         skills.addLearnedSkill(skill);
      }

      // El cambio nace en el servidor, así que hay que contárselo al cliente: en Epic Fight lo normal es que
      // lo pida él desde su menú y se lo aplique solo.
      yesman.epicfight.network.EpicFightNetworkManager.sendToPlayer(container.createSyncPacketToLocalPlayer(), player);
      yesman.epicfight.network.EpicFightNetworkManager.sendToAllPlayerTrackingThisEntity(container.createSyncPacketToRemotePlayer(), player);
      return com.warmod.skills.SkillGrant.EQUIPPED;
   }

   /** La deja en la lista de aprendidas, en los dos lados. */
   private static void learn(
      ServerPlayer player,
      yesman.epicfight.world.capabilities.skill.PlayerSkills skills,
      yesman.epicfight.skill.Skill skill,
      net.minecraft.core.Holder<yesman.epicfight.skill.Skill> holder
   ) {
      if (!skill.getCategory().learnable() || skills.hasLearned(skill)) {
         return;
      }

      skills.addLearnedSkill(skill);
      yesman.epicfight.network.EpicFightNetworkManager.sendToPlayer(
         new yesman.epicfight.network.server.SPAddLearnedSkill(java.util.List.of(holder)), player
      );
   }

   /** Lo contrario de {@link #learnSkill}: la desequipa y la olvida, como {@code /epicfight skill remove}. */
   public static void forgetSkill(ServerPlayer player, String skillId) {
      ResourceLocation id = ResourceLocation.tryParse(skillId);
      ServerPlayerPatch patch = patchOf(player);
      if (id == null || patch == null) {
         return;
      }

      java.util.Optional<? extends net.minecraft.core.Holder<yesman.epicfight.skill.Skill>> holder =
         yesman.epicfight.registry.EpicFightRegistries.SKILL.getHolder(id);
      if (holder.isEmpty()) {
         return;
      }

      yesman.epicfight.skill.Skill skill = holder.get().value();
      yesman.epicfight.world.capabilities.skill.PlayerSkills skills = patch.getPlayerSkills();
      skills.removeLearnedSkill(skill);
      yesman.epicfight.skill.SkillContainer container = skills.getSkillContainer(skill);
      if (container == null) {
         return;
      }

      yesman.epicfight.skill.SkillSlot slot = container.getSlot();
      container.setSkill(null);
      yesman.epicfight.network.EpicFightNetworkManager.sendToPlayer(
         new yesman.epicfight.network.server.SPRemoveSkillAndLearn(skill.holder(), slot), player
      );
      yesman.epicfight.network.EpicFightNetworkManager.sendToAllPlayerTrackingThisEntity(container.createSyncPacketToRemotePlayer(), player);
   }

   /**
    * La textura con la que Epic Fight dibuja esa habilidad en su libro, o null si no la encuentra.
    *
    * <p>Están repartidas por carpetas según la categoría ({@code skills/passive/berserker.png}), así que se
    * arma con la categoría de la propia habilidad. Si la ruta no existiera, la pantalla del árbol se cae
    * sola al icono de objeto.
    */
   public static String skillTexture(String skillId) {
      ResourceLocation id = ResourceLocation.tryParse(skillId);
      if (id == null) {
         return null;
      }

      return yesman.epicfight.registry.EpicFightRegistries.SKILL.getOptional(id)
         .map(skill -> "epicfight:textures/gui/skills/" + skill.getCategory().toString().toLowerCase(Locale.ROOT) + "/" + id.getPath() + ".png")
         .orElse(null);
   }

   /** El id de la habilidad que enseña un libro, o null si no es un libro de habilidad. */
   public static String bookSkill(ItemStack stack) {
      return yesman.epicfight.world.item.SkillBookItem.getContainSkill(stack)
         .map(holder -> holder.unwrapKey().map(key -> key.location().toString()).orElse(null))
         .orElse(null);
   }

   /**
    * Si Epic Fight ya tiene montado a este jugador.
    *
    * <p>Al entrar al servidor no lo está todavía —por eso existe {@code PENDING_RESTORE} para la
    * stamina—, y pedirle cosas antes de tiempo no falla: simplemente no hace nada, que es peor.
    */
   public static boolean ready(ServerPlayer player) {
      return patchOf(player) != null;
   }

   private static ServerPlayerPatch patchOf(ServerPlayer player) {
      return EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
   }

   private static AttributeInstance instanceOf(ServerPlayer player, Attribute attribute) {
      return player.getAttributes().getInstance(BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attribute));
   }

   private static void removeModifier(ServerPlayer player, Attribute attribute, ResourceLocation id) {
      AttributeInstance instance = instanceOf(player, attribute);
      if (instance != null) {
         instance.removeModifier(id);
      }
   }

   // --- habilidades aprendidas, por personaje -----------------------------------------------------

   /** Todo lo que sabe y lleva puesto en Epic Fight, tal y como lo guarda el propio Epic Fight. */
   public static CompoundTag exportSkills(ServerPlayer player) {
      ServerPlayerPatch patch = patchOf(player);
      return patch == null ? null : patch.getPlayerSkills().write(new CompoundTag());
   }

   /**
    * Le deja exactamente esas habilidades, o las de un jugador recién llegado si {@code tag} es null.
    * Se borra lo que tuviera antes: un {@code read} sin más mezclaría las de dos personajes.
    *
    * @return false si Epic Fight aún no ha montado al jugador
    */
   public static boolean restoreSkills(ServerPlayer player, CompoundTag tag) {
      ServerPlayerPatch patch = patchOf(player);
      if (patch == null) {
         return false;
      }

      yesman.epicfight.world.capabilities.skill.PlayerSkills skills = patch.getPlayerSkills();
      CompoundTag wanted = tag != null ? tag : new yesman.epicfight.world.capabilities.skill.PlayerSkills(patch).write(new CompoundTag());
      skills.clearContainersAndLearnedSkills(true);
      skills.read(wanted);
      yesman.epicfight.network.EpicFightNetworkManager.sendToPlayer(new yesman.epicfight.network.server.SPInitSkills(skills), player);
      return true;
   }
}
