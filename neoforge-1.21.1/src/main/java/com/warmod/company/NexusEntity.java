package com.warmod.company;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * El nexo de una compañía: el poste con su estandarte en el centro del campamento.
 *
 * <p>Es una entidad y no un bloque porque tiene vida: cualquiera puede ir a romperlo, y romperlo debe
 * costar golpes, avisar a la compañía y soltar el almacén. Todo eso lo decide {@link CompanyService};
 * la entidad solo se queda quieta, se deja golpear y le pasa los hechos.
 *
 * <p>No guarda nada de la compañía salvo su id. Si al cargarse la compañía ya no existe, o su nexo
 * está en otro sitio, se retira sola: así un nexo que se recogió con su chunk descargado no se queda
 * de fantasma para siempre.
 */
public class NexusEntity extends LivingEntity {
   public static final EntityDataAccessor<String> COMPANY_ID = SynchedEntityData.defineId(NexusEntity.class, EntityDataSerializers.STRING);
   /** El estandarte en JSON, para que el cliente lo pinte sin conocer el estado de las compañías. */
   public static final EntityDataAccessor<String> BANNER = SynchedEntityData.defineId(NexusEntity.class, EntityDataSerializers.STRING);

   public NexusEntity(EntityType<? extends LivingEntity> type, Level level) {
      super(type, level);
      this.setNoGravity(true);
      this.setCustomNameVisible(true);
   }

   @Override
   protected void defineSynchedData(SynchedEntityData.Builder builder) {
      super.defineSynchedData(builder);
      builder.define(COMPANY_ID, "");
      builder.define(BANNER, "");
   }

   public String companyId() {
      return this.entityData.get(COMPANY_ID);
   }

   public void setCompany(String companyId, String bannerJson) {
      this.entityData.set(COMPANY_ID, companyId == null ? "" : companyId);
      this.entityData.set(BANNER, bannerJson == null ? "" : bannerJson);
   }

   public String bannerJson() {
      return this.entityData.get(BANNER);
   }

   @Override
   public void tick() {
      super.tick();
      // Ni la gravedad ni un empujón lo mueven de su sitio.
      this.setDeltaMovement(Vec3.ZERO);
      if (this.level() instanceof ServerLevel && this.tickCount % 40 == 0) {
         CompanyService service = CompanyService.get();
         if (service != null) {
            service.onNexusTick(this);
         }
      }
   }

   @Override
   public boolean hurt(DamageSource source, float amount) {
      if (this.level().isClientSide()) {
         return false;
      }

      CompanyService service = CompanyService.get();
      if (service != null && !service.allowNexusDamage(this, source)) {
         return false;
      }

      boolean hurt = super.hurt(source, amount);
      if (hurt && service != null) {
         service.onNexusHurt(this, source);
      }

      return hurt;
   }

   @Override
   public void die(DamageSource source) {
      boolean wasAlive = !this.isRemoved() && !this.dead;
      super.die(source);
      CompanyService service = CompanyService.get();
      if (wasAlive && service != null && this.level() instanceof ServerLevel) {
         service.onNexusDestroyed(this);
      }
   }

   @Override
   public InteractionResult interact(Player player, InteractionHand hand) {
      if (player instanceof ServerPlayer serverPlayer && hand == InteractionHand.MAIN_HAND) {
         CompanyService service = CompanyService.get();
         if (service != null) {
            service.onNexusInteract(serverPlayer, this);
         }

         return InteractionResult.SUCCESS;
      }

      return InteractionResult.sidedSuccess(this.level().isClientSide());
   }

   @Override
   public void addAdditionalSaveData(CompoundTag tag) {
      super.addAdditionalSaveData(tag);
      tag.putString("Company", this.companyId());
      tag.putString("Banner", this.bannerJson());
   }

   @Override
   public void readAdditionalSaveData(CompoundTag tag) {
      super.readAdditionalSaveData(tag);
      this.setCompany(tag.getString("Company"), tag.getString("Banner"));
   }

   // --- inmóvil -----------------------------------------------------------------------------------

   @Override
   public void knockback(double strength, double x, double z) {
   }

   @Override
   public boolean isPushable() {
      return false;
   }

   @Override
   public void push(Entity entity) {
   }

   @Override
   protected void doPush(Entity entity) {
   }

   @Override
   public boolean isPushedByFluid() {
      return false;
   }

   @Override
   public boolean isAffectedByPotions() {
      return false;
   }

   /** Su «botín» es el almacén, que lo suelta el servicio; la entidad no tira nada por su cuenta. */
   @Override
   protected boolean shouldDropLoot() {
      return false;
   }

   // --- sin equipo ----------------------------------------------------------------------------------

   @Override
   public Iterable<ItemStack> getArmorSlots() {
      return List.of();
   }

   @Override
   public ItemStack getItemBySlot(EquipmentSlot slot) {
      return ItemStack.EMPTY;
   }

   @Override
   public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
   }

   @Override
   public HumanoidArm getMainArm() {
      return HumanoidArm.RIGHT;
   }
}
