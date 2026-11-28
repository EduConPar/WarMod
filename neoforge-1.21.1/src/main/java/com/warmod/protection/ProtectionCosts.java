package com.warmod.protection;

import com.warmod.i18n.Msg;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Cuánto cuesta mantener protegido un territorio.
 *
 * <p><b>El combustible, no la fecha.</b> Una protección no guarda «caduca el martes», guarda un
 * depósito que se consume a un ritmo proporcional al tamaño de la nación. Es lo que hace que ampliar
 * el territorio recorte el tiempo restante sin ninguna cuenta especial: el depósito es el mismo, pero
 * ahora se gasta más deprisa. Nueve chunks con tres días de reserva, al pasar a dieciocho, quedan en
 * día y medio solos.
 *
 * <p><b>La unidad.</b> Todo se mide en <i>hierro equivalente</i>. Cada material de la escalera vale
 * {@link #TIER_RATIO} veces el anterior, así que la cifra que se le pide al jugador nunca se dispara:
 * en cuanto pasaría de un stack se sube un peldaño y vuelve a empezar por ocho.
 *
 * <p><b>El ritmo.</b> Sale de la referencia que fija {@link #REFERENCE_CHUNKS} chunks protegidos
 * {@link #REFERENCE_DAYS} días por {@link #REFERENCE_IRON} de hierro. Cambiando esas tres constantes
 * se mueve toda la economía a la vez.
 */
public final class ProtectionCosts {
   // --- la referencia de la que sale todo lo demás ---------------------------------------------
   /** Chunks del ejemplo de referencia. */
   public static final int REFERENCE_CHUNKS = 1;
   /** Días que dura el ejemplo de referencia. */
   public static final double REFERENCE_DAYS = 3.0;
   /** Hierro que cuesta el ejemplo de referencia. */
   public static final double REFERENCE_IRON = 16.0;

   /**
    * Con cuánta fuerza crece el precio con el tamaño. A 1.0 es proporcional: el doble de chunks
    * cuesta el doble, que es lo que dan los dos ejemplos de referencia (9 → 16, 18 → 32). Por encima
    * de 1.0 las naciones grandes pagan más que proporcional. A 1.2 el precio crece algo más deprisa
    * que el territorio: el primer chunk cuesta lo mismo, pero cada ampliación pesa más que la anterior,
    * de forma que acaparar mapa se vuelve inasumible mucho antes que ocuparlo con cabeza.
    */
   public static final double SIZE_EXPONENT = 1.2;

   /** Cuánto vale cada peldaño respecto al anterior. */
   public static final int TIER_RATIO = 8;

   /** Tope por peldaño: al pasar de aquí se sube al siguiente material. */
   public static final int TIER_CAP = 64;

   /**
    * La escalera, de menos a más valioso. «Ancient debris cocinada» es la chatarra de netherita, que
    * es literalmente lo que sale de fundirla.
    */
   public static final List<Tier> TIERS = List.of(
      new Tier(Items.IRON_INGOT, "Hierro", 1L),
      new Tier(Items.EMERALD, "Esmeralda", 8L),
      new Tier(Items.GOLD_INGOT, "Oro", 64L),
      new Tier(Items.DIAMOND, "Diamante", 512L),
      new Tier(Items.NETHERITE_SCRAP, "Chatarra de netherita", 4096L),
      new Tier(Items.NETHER_STAR, "Estrella del Wither", 32768L)
   );

   private ProtectionCosts() {
   }

   /** @param value cuánto hierro equivale una unidad de este material */
   public record Tier(Item item, String name, long value) {
      /** El nombre en el idioma del servidor ({@code name} es la referencia en español). */
      @Override
      public String name() {
         return com.warmod.i18n.Msg.raw("warmod.ui.tier." + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(this.item).getPath());
      }
   }

   /** Hierro equivalente que consume la nación al día, con el territorio que tiene ahora. */
   public static double drainPerDay(int chunks) {
      if (chunks <= 0) {
         return 0.0;
      }

      double perChunkPerDay = REFERENCE_IRON / (Math.pow(REFERENCE_CHUNKS, SIZE_EXPONENT) * REFERENCE_DAYS);
      return Math.pow(chunks, SIZE_EXPONENT) * perChunkPerDay;
   }

   /** Hierro equivalente necesario para cubrir ese territorio durante esos días. */
   public static double costFor(int chunks, double days) {
      return drainPerDay(chunks) * days;
   }

   /** Cuánto tiempo aguanta ese depósito con ese territorio. */
   public static double daysLeft(double fuel, int chunks) {
      double drain = drainPerDay(chunks);
      return drain <= 0.0 ? Double.POSITIVE_INFINITY : fuel / drain;
   }

   /**
    * El material y la cantidad con que se pide un pago, elegidos para que la cifra quepa en un stack.
    * Se sube de peldaño en cuanto la cantidad pasaría de {@link #TIER_CAP}, que es lo que hace que el
    * hierro dé paso a las esmeraldas y así sucesivamente.
    */
   public static Price priceFor(double ironEquivalent) {
      Tier chosen = TIERS.get(0);

      for (Tier tier : TIERS) {
         chosen = tier;
         if (Math.ceil(ironEquivalent / tier.value()) <= TIER_CAP) {
            break;
         }
      }

      int amount = (int)Math.max(1L, Math.ceil(ironEquivalent / chosen.value()));
      return new Price(chosen, amount);
   }

   /** @param amount unidades del material que hay que entregar */
   public record Price(Tier tier, int amount) {
      public double ironEquivalent() {
         return (double)this.amount * this.tier.value();
      }
   }

   /** El peldaño al que pertenece un material, si es uno de los admitidos. */
   public static Tier tierOf(Item item) {
      for (Tier tier : TIERS) {
         if (tier.item() == item) {
            return tier;
         }
      }

      return null;
   }

   /** «2 días 6 h», o «menos de 1 h», para enseñarlo sin decimales. */
   public static String formatDays(double days) {
      if (days <= 0.0) {
         return Msg.raw("warmod.ui.protection_costs.1");
      }

      long totalMinutes = (long)Math.floor(days * 24.0 * 60.0);
      long d = totalMinutes / (24 * 60);
      long h = totalMinutes % (24 * 60) / 60;
      if (d > 0) {
         return h > 0 ? d + Msg.raw("warmod.ui.protection_costs.2") + h + " h" : d + Msg.raw("warmod.ui.protection_costs.3");
      }

      return h > 0 ? h + " h" : Msg.raw("warmod.ui.protection_costs.4");
   }
}
