package com.warmod.company;

import com.warmod.WarMod;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * La entidad del nexo, la primera que registra warMod.
 *
 * <p>Tres bloques de alto y uno de ancho: tiene que poder golpearse sin apuntar al milímetro, porque
 * romperlo es justo la jugada que la mecánica invita a hacer.
 */
public final class CompanyEntities {
   private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, WarMod.MOD_ID);

   public static final Supplier<EntityType<NexusEntity>> NEXUS = ENTITIES.register(
      "company_nexus",
      () -> EntityType.Builder.of(NexusEntity::new, MobCategory.MISC)
         .sized(1.0F, 3.0F)
         .clientTrackingRange(10)
         .fireImmune()
         .build("company_nexus")
   );

   private CompanyEntities() {
   }

   public static void register(IEventBus modBus) {
      ENTITIES.register(modBus);
      modBus.addListener(EntityAttributeCreationEvent.class, event -> event.put(
         NEXUS.get(),
         LivingEntity.createLivingAttributes()
            .add(Attributes.MAX_HEALTH, Math.max(1.0, WarMod.config == null ? 500.0 : WarMod.config.nexusHealth))
            .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
            .build()
      ));
   }
}
