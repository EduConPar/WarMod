package com.warmod.skills;

import com.mojang.serialization.MapCodec;
import com.warmod.WarMod;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Que los libros de habilidad de Epic Fight no salgan como botín en ningún sitio: las habilidades se
 * consiguen en el árbol del guerrero.
 *
 * <p>Epic Fight los mete por dos caminos y hay que cerrar los dos:
 *
 * <ul>
 *   <li><b>Cofres</b>: añade una tirada a las tablas de mazmorras, minas, templos, fortalezas… al
 *       cargarlas. Eso lo quita este modificador global, que actúa sobre lo que ya ha salido de la tabla
 *       —así da igual qué tabla sea o qué mod la haya tocado—.</li>
 *   <li><b>Monstruos</b>: tiene su propio modificador global que añade el libro al matar. Los
 *       modificadores se aplican en orden de carga y no hay forma limpia de garantizar que el nuestro
 *       vaya después, así que además se retiran de lo que suelta la criatura al morir
 *       ({@link #onDrops}), que ocurre cuando ya han corrido todos.</li>
 * </ul>
 *
 * <p>Se regula con {@code epicFightSkillsOnlyFromTree}; el serializador se registra siempre, porque el
 * JSON que lo nombra va dentro del mod y sin él NeoForge daría error al cargar.
 */
public final class SkillBookLoot extends LootModifier {
   private static final ResourceLocation SKILL_BOOK = ResourceLocation.fromNamespaceAndPath("epicfight", "skillbook");

   public static final MapCodec<SkillBookLoot> CODEC =
      com.mojang.serialization.codecs.RecordCodecBuilder.mapCodec(instance -> codecStart(instance).apply(instance, SkillBookLoot::new));

   private static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> SERIALIZERS =
      DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, WarMod.MOD_ID);
   public static final Supplier<MapCodec<SkillBookLoot>> SERIALIZER = SERIALIZERS.register("sin_libros_de_habilidad", () -> CODEC);

   public SkillBookLoot(LootItemCondition[] conditions) {
      super(conditions);
   }

   public static void register(IEventBus modBus) {
      SERIALIZERS.register(modBus);
   }

   public static boolean enabled() {
      return WarMod.config != null && WarMod.config.epicFightSkillsOnlyFromTree;
   }

   public static boolean isSkillBook(ItemStack stack) {
      return !stack.isEmpty() && SKILL_BOOK.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
   }

   @Override
   protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
      if (enabled()) {
         generatedLoot.removeIf(SkillBookLoot::isSkillBook);
      }

      return generatedLoot;
   }

   /** Lo que suelta una criatura al morir, después de todos los modificadores de botín. */
   public static void onDrops(LivingDropsEvent event) {
      if (enabled()) {
         event.getDrops().removeIf(drop -> isSkillBook(drop.getItem()));
      }
   }

   @Override
   public MapCodec<? extends IGlobalLootModifier> codec() {
      return CODEC;
   }
}
