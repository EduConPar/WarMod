package com.warmod.client;

import com.warmod.WarMod;
import com.warmod.party.PartyLocatorPayload;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PlayerRideableJumping;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Vector3f;

/**
 * La barra de localización de la 1.21.6, traída a la 1.21.1 y limitada a la party.
 *
 * <p>Se calca de {@code LocatorBarRenderer} de vanilla: ocupa el sitio de la barra de experiencia,
 * cada compañero es un punto de su color (sacado de su UUID, como en vanilla) que se encoge con la
 * distancia, solo salen los que caen a ±60° de hacia donde miras, y una flecha arriba o abajo avisa
 * de que está fuera de pantalla en vertical. También copia cuándo cede el sitio: durante 5 s después
 * de ganar experiencia se vuelve a ver la barra de experiencia, y a caballo la de salto mientras se
 * carga el salto.
 *
 * <p>Los puntos llegan del servidor con {@link PartyLocatorPayload}. Si el compañero está cargado en
 * el cliente se usa su posición interpolada, que se mueve suave; si no, la que vino en el paquete.
 */
public final class PartyLocatorBar implements LayeredDraw.Layer {
   public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, "party_locator_bar");
   private static final ResourceLocation BACKGROUND = sprite("hud/locator_bar_background");
   private static final ResourceLocation ARROW_UP = sprite("hud/locator_bar_arrow_up");
   private static final ResourceLocation ARROW_DOWN = sprite("hud/locator_bar_arrow_down");
   private static final ResourceLocation[] DOTS = {
      sprite("hud/locator_bar_dot/default_0"),
      sprite("hud/locator_bar_dot/default_1"),
      sprite("hud/locator_bar_dot/default_2"),
      sprite("hud/locator_bar_dot/default_3")
   };
   private static final int WIDTH = 182;
   private static final int DOT_SIZE = 9;
   private static final float NEAR = 128.0F;
   private static final float FAR = 332.0F;
   /** Lo que dura la barra de experiencia en primer plano tras ganar experiencia, como en vanilla. */
   private static final int EXPERIENCE_TICKS = 100;

   private static volatile List<PartyLocatorPayload.Point> points = List.of();
   private static int experienceShownUntil;
   private static float lastProgress = -1.0F;
   private static int lastLevel = -1;

   private static ResourceLocation sprite(String path) {
      return ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, path);
   }

   public static void set(List<PartyLocatorPayload.Point> received) {
      points = List.copyOf(received);
   }

   public static void clear() {
      points = List.of();
      lastProgress = -1.0F;
      lastLevel = -1;
      experienceShownUntil = 0;
   }

   /** Cada tick de cliente: si cambia la experiencia, la barra de experiencia se queda un rato delante. */
   public static void tick(Minecraft client) {
      LocalPlayer player = client.player;
      if (player == null) {
         return;
      }

      if (player.experienceProgress != lastProgress || player.experienceLevel != lastLevel) {
         lastProgress = player.experienceProgress;
         lastLevel = player.experienceLevel;
         experienceShownUntil = player.tickCount + EXPERIENCE_TICKS;
      }
   }

   /** ¿Toca pintar la barra de localización en vez de la de experiencia o la de salto? */
   private static boolean active(Minecraft client) {
      LocalPlayer player = client.player;
      if (player == null || client.gameMode == null || client.options.hideGui || points.isEmpty()) {
         return false;
      }

      PlayerRideableJumping vehicle = player.jumpableVehicle();
      if (vehicle != null && (player.getJumpRidingScale() > 0.0F || vehicle.getJumpCooldown() > 0)) {
         return false;
      }

      return !(client.gameMode.hasExperience() && experienceShownUntil > player.tickCount);
   }

   /** Mientras se ve esta barra, las dos que comparten su sitio no se pintan. */
   public static void onRenderLayer(RenderGuiLayerEvent.Pre event) {
      if ((event.getName().equals(VanillaGuiLayers.EXPERIENCE_BAR) || event.getName().equals(VanillaGuiLayers.JUMP_METER))
         && active(Minecraft.getInstance())) {
         event.setCanceled(true);
      }
   }

   @Override
   public void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
      Minecraft client = Minecraft.getInstance();
      if (!active(client)) {
         return;
      }

      int left = (graphics.guiWidth() - WIDTH) / 2;
      int top = graphics.guiHeight() - 24 - 5;
      graphics.blitSprite(BACKGROUND, left, top, WIDTH, 5);

      Entity cameraEntity = client.getCameraEntity();
      if (cameraEntity == null || client.level == null) {
         return;
      }

      Camera camera = client.gameRenderer.getMainCamera();
      float partialTick = deltaTracker.getGameTimeDeltaPartialTick(true);
      int middle = Mth.ceil((graphics.guiWidth() - DOT_SIZE) / 2.0F);
      for (PartyLocatorPayload.Point point : points) {
         if (point.id().equals(cameraEntity.getUUID())) {
            continue;
         }

         Vec3 reported = new Vec3(point.x(), point.y(), point.z());
         Vec3 position = this.position(client, point, reported, partialTick);
         double angle = yawAngle(camera, position);
         if (angle <= -60.0 || angle > 60.0) {
            continue;
         }

         float distance = (float)Math.sqrt(cameraEntity.distanceToSqr(reported));
         int x = middle + Mth.floor(angle * 173.0 / 2.0 / 60.0);
         int color = colorOf(point);
         graphics.setColor(((color >> 16) & 0xFF) / 255.0F, ((color >> 8) & 0xFF) / 255.0F, (color & 0xFF) / 255.0F, 1.0F);
         graphics.blitSprite(dotFor(distance), x, top - 2, DOT_SIZE, DOT_SIZE);
         graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);

         int pitch = pitchDirection(client, camera, position);
         if (pitch != 0) {
            graphics.blitSprite(pitch < 0 ? ARROW_DOWN : ARROW_UP, x + 1, top + (pitch < 0 ? 6 : -6), 7, 5);
         }
      }
   }

   /** Como vanilla: si tenemos al compañero cargado y cerca de donde dice el paquete, sus ojos interpolados. */
   private Vec3 position(Minecraft client, PartyLocatorPayload.Point point, Vec3 reported, float partialTick) {
      Player player = client.level.getPlayerByUUID(point.id());
      if (player != null && player.position().distanceToSqr(reported) < 64.0) {
         return player.getEyePosition(partialTick);
      }

      return reported;
   }

   /** Grados entre hacia donde mira la cámara y el compañero, de -180 a 180. Positivo, a la derecha. */
   private static double yawAngle(Camera camera, Vec3 target) {
      Vec3 diff = camera.getPosition().subtract(target);
      // (x, z) girado 90° en sentido horario es (-z, x): lo mismo que Vec3.rotateClockwise90 de 1.21.6.
      float angle = (float)Mth.atan2(diff.x, -diff.z) * (180.0F / (float)Math.PI);
      return Mth.degreesDifference(camera.getYRot(), angle);
   }

   /**
    * 1 si queda por encima de la pantalla, -1 si por debajo, 0 si se ve. Vanilla proyecta el punto con
    * la matriz de la cámara; aquí se hace lo mismo a mano con sus ejes y el campo de visión.
    */
   private static int pitchDirection(Minecraft client, Camera camera, Vec3 target) {
      Vec3 diff = target.subtract(camera.getPosition());
      Vector3f look = camera.getLookVector();
      Vector3f up = camera.getUpVector();
      double depth = diff.x * look.x() + diff.y * look.y() + diff.z * look.z();
      double height = diff.x * up.x() + diff.y * up.y() + diff.z * up.z();
      double tanHalfFov = Math.tan(Math.toRadians(client.options.fov().get() / 2.0));
      if (Math.abs(depth) < 1.0E-4) {
         depth = -1.0E-4;
      }

      double screenY = height / (depth * tanHalfFov);
      boolean behind = depth < 0.0;
      double inFront = behind ? -screenY : screenY;
      if (inFront < -1.0) {
         return -1;
      } else if (inFront > 1.0) {
         return 1;
      } else if (behind) {
         return screenY > 0.0 ? 1 : (screenY < 0.0 ? -1 : 0);
      } else {
         return 0;
      }
   }

   private static ResourceLocation dotFor(float distance) {
      if (distance < NEAR) {
         return DOTS[0];
      } else if (distance >= FAR) {
         return DOTS[DOTS.length - 1];
      }

      return DOTS[Mth.lerpInt((distance - NEAR) / (FAR - NEAR), 1, DOTS.length - 1)];
   }

   /** El color de vanilla: el hash del UUID como RGB, con el brillo llevado al 90 %. */
   private static int colorOf(PartyLocatorPayload.Point point) {
      int rgb = point.id().hashCode() & 0xFFFFFF;
      int r = (rgb >> 16) & 0xFF;
      int g = (rgb >> 8) & 0xFF;
      int b = rgb & 0xFF;
      int max = Math.max(r, Math.max(g, b));
      if (max == 0) {
         int gray = Math.round(0.9F * 255.0F);
         return gray << 16 | gray << 8 | gray;
      }

      float scale = 0.9F * 255.0F / max;
      return Math.round(r * scale) << 16 | Math.round(g * scale) << 8 | Math.round(b * scale);
   }
}
