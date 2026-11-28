package com.warmod.client;

import com.warmod.WarMod;
import com.warmod.war.SpectateClientState;
import com.warmod.war.SpectateCyclePayload;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * La mitad de cliente del mod.
 *
 * <p>NeoForge no tiene {@code ClientModInitializer}: se declara otra clase {@link Mod} con el mismo
 * id del mod pero marcada {@link Dist#CLIENT}, y el cargador solo la instancia en el cliente. Aquí
 * se enganchan tanto la cámara del modo espectador como el refresco gradual de color de
 * {@link SeasonColorRefresher}.
 */
@Mod(value = WarMod.MOD_ID, dist = Dist.CLIENT)
public final class WarModClient {
   private static final double ORBIT_DISTANCE = 4.0;
   private boolean attackWasDown;
   private boolean useWasDown;
   private boolean perspectiveWasDown;
   private final SeasonColorRefresher colorRefresher = new SeasonColorRefresher();
   /** La tecla del árbol de habilidades. La J no la usa vanilla ni Epic Fight ni Iron's Spellbooks. */
   public static final net.minecraft.client.KeyMapping SKILL_TREE_KEY = new net.minecraft.client.KeyMapping(
      "key.warmod.skill_tree", org.lwjgl.glfw.GLFW.GLFW_KEY_J, "key.categories.warmod"
   );

   public WarModClient(IEventBus modBus) {
      IEventBus gameBus = NeoForge.EVENT_BUS;
      // ModList y no WarMod.epicFightLoaded: esa la rellena el constructor común, que puede ir después de este.
      if (net.neoforged.fml.ModList.get().isLoaded("epicfight")) {
         try {
            EpicFightBustCompat.register();
         } catch (Throwable t) {
            WarMod.LOGGER.error("No se pudo apartar el busto de personaje del modelo de Epic Fight", t);
         }
      }

      // Los elementos propios de FancyMenu, antes de que lea ningún diseño.
      if (net.neoforged.fml.ModList.get().isLoaded("fancymenu")) {
         try {
            com.warmod.client.fancymenu.FancyMenuElements.register();
         } catch (Throwable t) {
            WarMod.LOGGER.error("No se pudieron registrar los elementos de warMod en FancyMenu", t);
         }
      }

      // La rueda de stamina va encima de todo lo demás del HUD. Se registra detrás de la bandera de
      // Epic Fight porque StaminaWheel lee su parche de jugador: sin el mod, cargarla revienta.
      modBus.addListener(net.neoforged.neoforge.client.event.RegisterGuiLayersEvent.class, event -> {
         if (!WarMod.epicFightLoaded || WarMod.config == null || !WarMod.config.staminaWheel) {
            return;
         }

         try {
            event.registerAboveAll(
               net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, "stamina_wheel"),
               new StaminaWheel()
            );
         } catch (Throwable t) {
            WarMod.LOGGER.error("No se pudo registrar la rueda de stamina; se queda la barra de Epic Fight", t);
         }
      });
      // La barra de localización de la party va justo encima de la de experiencia, que es el sitio que ocupa.
      modBus.addListener(net.neoforged.neoforge.client.event.RegisterGuiLayersEvent.class, event -> event.registerAbove(
         net.neoforged.neoforge.client.gui.VanillaGuiLayers.EXPERIENCE_BAR, PartyLocatorBar.ID, new PartyLocatorBar()
      ));
      gameBus.addListener(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Pre.class, PartyLocatorBar::onRenderLayer);
      modBus.addListener(net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent.class, event -> event.register(SKILL_TREE_KEY));
      modBus.addListener(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers.class,
         event -> event.registerEntityRenderer(com.warmod.company.CompanyEntities.NEXUS.get(), NexusRenderer::new));
      gameBus.addListener(net.neoforged.neoforge.client.event.GatherSkippedAttributeTooltipsEvent.class,
         CosmeticAttributeTooltips::onGatherSkippedAttributes);
      gameBus.addListener(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent.class,
         WeaponStatTooltips::onTooltip);
      // El comando que coloca la rueda. Es de cliente: no viaja al servidor y no pide permisos.
      gameBus.addListener(
         net.neoforged.neoforge.client.event.RegisterClientCommandsEvent.class,
         event -> StaminaWheelCommand.register(event.getDispatcher())
      );
      gameBus.addListener(net.neoforged.neoforge.client.event.ScreenEvent.KeyPressed.Pre.class, MenuMirrorClient::onKeyPressed);
      gameBus.addListener(net.neoforged.neoforge.client.event.ScreenEvent.MouseButtonPressed.Pre.class, MenuMirrorClient::onMousePressed);
      if (net.neoforged.fml.ModList.get().isLoaded("fancymenu")) {
         // La fila que se arrastra en una lista del libro va por encima de toda la pantalla.
         gameBus.addListener(net.neoforged.neoforge.client.event.ScreenEvent.Render.Post.class,
            event -> com.warmod.client.fancymenu.DragListElement.renderOverlay(event.getGuiGraphics()));
      }
      gameBus.addListener(ClientTickEvent.Post.class, event -> MenuMirrorClient.tick());

      gameBus.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
         SpectateClientState.clear();
         com.warmod.classes.ClassClientState.clear();
         com.warmod.skills.SkillClientState.clear();
         PartyLocatorBar.clear();
      });
      gameBus.addListener(ClientTickEvent.Post.class, event -> {
         Minecraft client = Minecraft.getInstance();
         this.tickSpectate(client);
         this.colorRefresher.tick(client);
         PartyLocatorBar.tick(client);
         while (SKILL_TREE_KEY.consumeClick()) {
            if (client.player != null && client.screen == null) {
               client.setScreen(new SkillTreeScreen());
            }
         }

         if (WarMod.epicFightLoaded) {
            BattleModeSwitcher.tick(client);
         }
      });
   }

   private void tickSpectate(Minecraft client) {
      if (client.player != null && SpectateClientState.active() && client.player.isSpectator()) {
         if (client.options.getCameraType() != CameraType.FIRST_PERSON) {
            client.options.setCameraType(CameraType.FIRST_PERSON);
         }

         boolean canSend = client.getConnection() != null
            && NetworkRegistry.hasChannel(client.getConnection(), SpectateCyclePayload.TYPE.id());
         boolean attack = client.options.keyAttack.isDown();
         boolean use = client.options.keyUse.isDown();
         boolean perspective = client.options.keyTogglePerspective.isDown();
         if (canSend && attack && !this.attackWasDown) {
            PacketDistributor.sendToServer(new SpectateCyclePayload(1));
         }

         if (canSend && use && !this.useWasDown) {
            PacketDistributor.sendToServer(new SpectateCyclePayload(-1));
         }

         if (canSend && perspective && !this.perspectiveWasDown) {
            PacketDistributor.sendToServer(new SpectateCyclePayload(0));
         }

         this.attackWasDown = attack;
         this.useWasDown = use;
         this.perspectiveWasDown = perspective;
         this.orbitTarget(client);
      } else {
         this.attackWasDown = this.useWasDown = this.perspectiveWasDown = false;
      }
   }

   private void orbitTarget(Minecraft client) {
      int targetId = SpectateClientState.targetId();
      if (targetId >= 0 && client.level != null && client.getCameraEntity() == client.player) {
         Entity target = client.level.getEntity(targetId);
         if (target != null) {
            Vec3 focus = target.position().add(0.0, target.getEyeHeight() * 0.8, 0.0);
            Vec3 pos = focus.subtract(client.player.getLookAngle().scale(ORBIT_DISTANCE));
            client.player.setDeltaMovement(Vec3.ZERO);
            client.player.setPos(pos.x, pos.y, pos.z);
         }
      }
   }
}
