package com.warmod.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.warmod.WarMod;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;

/**
 * El medidor de stamina circular, al estilo de Breath of the Wild.
 *
 * <p>Sustituye a la barra de Epic Fight, que se cancela aparte (ver {@code BattleModeStaminaBarMixin}).
 * Se dibuja <b>sin texturas</b>, con dos anillos de triángulos generados en el momento: así no hay
 * que mantener un PNG por cada tamaño y el grosor y el radio se pueden tocar desde la config sin que
 * nada se vea borroso.
 *
 * <p>Se comporta como el de Zelda: no está mientras la rueda esté llena, aparece en cuanto gastas,
 * se queda un momento y se desvanece al recuperarte. Si te quedas a cero cambia de color y no se va
 * hasta que vuelvas a llenarla, que es la señal de que no puedes hacer nada.
 *
 * <p>Esta clase toca clases de Epic Fight, así que solo se instancia si está instalado.
 */
public final class StaminaWheel implements LayeredDraw.Layer {
   /** Cuánto tarda en desvanecerse una vez llena, en ticks de render. */
   private static final float FADE_TICKS = 20.0F;
   /** Los tramos del anillo. Noventa por vuelta es suficiente para que no se vean esquinas. */
   private static final float STEP = Mth.TWO_PI / 90.0F;

   private static final int COLOUR_FILL = 0xFF9BDB4D;
   /** Lo recién gastado, que se queda un momento para poder verlo. */
   private static final int COLOUR_SPENT = 0xFFC0392B;
   private static final int COLOUR_EMPTY = 0xFFE8643C;
   private static final int COLOUR_TRACK = 0xA0141414;

   /** Stamina pintada ahora mismo, que persigue a la de verdad para que no dé saltos. */
   private float shown = -1.0F;
   /** Cuánto lleva llena. Cuando pasa de FADE_TICKS, deja de dibujarse. */
   private float fullFor = FADE_TICKS;
   /** La marca de agua roja: hasta dónde llegaba la stamina antes del último gasto. */
   private float spent = -1.0F;
   /** Lo que le queda al rojo quieto antes de empezar a bajar. */
   private float spentHold;
   /** La stamina real del fotograma anterior, para detectar el gasto. */
   private float lastReal = -1.0F;

   @Override
   public void render(GuiGraphics graphics, DeltaTracker delta) {
      Minecraft client = Minecraft.getInstance();
      if (client.player == null || client.options.hideGui || client.player.isSpectator()) {
         return;
      }

      LocalPlayerPatch patch = EpicFightCapabilities.getEntityPatch(client.player, LocalPlayerPatch.class);
      if (patch == null) {
         return;
      }

      float max = patch.getMaxStamina();
      if (max <= 0.0F) {
         return;
      }

      float stamina = Mth.clamp(patch.getStamina(), 0.0F, max);
      float elapsed = delta.getGameTimeDeltaTicks();

      if (this.shown < 0.0F) {
         this.shown = stamina;
         this.spent = stamina;
         this.lastReal = stamina;
      }

      // Un gasto es cualquier bajada, venga de un golpe, de un esquive o de una guardia: así el rojo
      // no depende de conocer una a una las cosas que consumen stamina.
      if (stamina < this.lastReal - 0.01F) {
         this.spentHold = WarMod.config.staminaWheelSpentHoldTicks;
      }

      this.lastReal = stamina;

      // Recuperar empuja el rojo hacia arriba con el verde; si no, quedaría flotando por debajo.
      if (stamina > this.spent) {
         this.spent = stamina;
      }

      if (this.spentHold > 0.0F) {
         this.spentHold -= elapsed;
      } else {
         this.spent += (stamina - this.spent) * Math.min(1.0F, elapsed * 0.12F);
      }

      if (this.spent < stamina) {
         this.spent = stamina;
      }

      // La aguja persigue al valor real en vez de saltar: un 35 % de la diferencia por tick deja el
      // movimiento suave sin llegar tarde de forma perceptible.
      this.shown += (stamina - this.shown) * Math.min(1.0F, elapsed * 0.35F);
      if (Math.abs(stamina - this.shown) < 0.01F) {
         this.shown = stamina;
      }

      // Se considera llena solo cuando el rojo también ha terminado de recogerse: si no, la rueda se
      // desvanecería con la marca del último golpe todavía puesta.
      boolean full = stamina >= max - 0.01F && this.spent <= stamina + 0.01F;
      this.fullFor = full ? this.fullFor + elapsed : 0.0F;

      float alpha = full ? 1.0F - Mth.clamp(this.fullFor / FADE_TICKS, 0.0F, 1.0F) : 1.0F;
      if (alpha <= 0.0F) {
         return;
      }

      var config = WarMod.config;
      // Anclada abajo en el centro y no al centro de la pantalla, que es donde vive el HUD de verdad:
      // así se queda pegada a la barra rápida y no se despega al cambiar de resolución o de escala.
      // La Y se mide hacia arriba desde el borde inferior.
      float cx = graphics.guiWidth() / 2.0F + config.staminaWheelOffsetX;
      float cy = graphics.guiHeight() - config.staminaWheelOffsetY;
      float outer = (float)config.staminaWheelRadius;
      float inner = outer - (float)config.staminaWheelThickness;

      // Vacía se pinta entera y en otro color: lo que importa entonces no es cuánto queda, sino que
      // no queda nada.
      boolean empty = stamina <= 0.01F;
      int fill = empty ? COLOUR_EMPTY : COLOUR_FILL;
      float fraction = empty ? 1.0F : Mth.clamp(this.shown / max, 0.0F, 1.0F);

      RenderSystem.enableBlend();
      RenderSystem.defaultBlendFunc();
      RenderSystem.setShader(GameRenderer::getPositionColorShader);
      Matrix4f matrix = graphics.pose().last().pose();

      // Tres capas, y el orden importa: el surco de fondo, encima el rojo de lo recién gastado, y
      // encima el verde de lo que queda. El rojo solo se ve en el trozo donde el verde ya no llega.
      arc(matrix, cx, cy, inner, outer, 0.0F, Mth.TWO_PI, withAlpha(COLOUR_TRACK, alpha));

      if (!empty) {
         float spentFraction = Mth.clamp(this.spent / max, 0.0F, 1.0F);
         if (spentFraction > fraction) {
            arc(matrix, cx, cy, inner, outer, 0.0F, Mth.TWO_PI * spentFraction, withAlpha(COLOUR_SPENT, alpha));
         }
      }

      if (fraction > 0.0F) {
         arc(matrix, cx, cy, inner, outer, 0.0F, Mth.TWO_PI * fraction, withAlpha(fill, alpha));
      }

      RenderSystem.disableBlend();
   }

   /**
    * Un tramo de anillo, como tira de triángulos entre el radio interior y el exterior.
    *
    * <p>El ángulo cero es arriba y crece en el sentido de las agujas del reloj, que es como se vacía
    * la rueda en el juego original. De ahí que la x use el seno y la y el coseno cambiado de signo:
    * en pantalla la y crece hacia abajo.
    */
   private static void arc(Matrix4f matrix, float cx, float cy, float inner, float outer, float from, float to, int argb) {
      int steps = Math.max(2, Mth.ceil(Math.abs(to - from) / STEP));
      BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);

      for (int i = 0; i <= steps; i++) {
         float angle = from + (to - from) * i / steps;
         float sin = Mth.sin(angle);
         float cos = Mth.cos(angle);
         buffer.addVertex(matrix, cx + sin * outer, cy - cos * outer, 0.0F).setColor(argb);
         buffer.addVertex(matrix, cx + sin * inner, cy - cos * inner, 0.0F).setColor(argb);
      }

      BufferUploader.drawWithShader(buffer.buildOrThrow());
   }

   private static int withAlpha(int argb, float alpha) {
      int a = (int)(((argb >>> 24) & 0xFF) * Mth.clamp(alpha, 0.0F, 1.0F));
      return (a << 24) | (argb & 0x00FFFFFF);
   }
}
