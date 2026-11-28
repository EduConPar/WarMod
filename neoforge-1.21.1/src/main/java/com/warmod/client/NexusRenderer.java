package com.warmod.client;

import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.warmod.company.NexusEntity;
import com.warmod.domain.BannerData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BannerRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;

/**
 * Pinta el nexo como un estandarte de pie, más alto que uno normal, con el de la compañía.
 *
 * <p>Usa el mismo modelo y las mismas texturas que el estandarte de vanilla, así que no trae recursos
 * propios. El estandarte llega del servidor como JSON en los datos sincronizados de la entidad.
 */
public class NexusRenderer extends EntityRenderer<NexusEntity> {
   private static final Gson GSON = new Gson();
   /** El modelo del estandarte a este tamaño mide 2,75 bloques: casi lo que la caja de golpes. */
   private static final float SCALE = 1.0F;

   private final ModelPart flag;
   private final ModelPart pole;
   private final ModelPart bar;
   private final Map<String, Parsed> parsed = new HashMap<>();

   public NexusRenderer(EntityRendererProvider.Context context) {
      super(context);
      ModelPart root = context.bakeLayer(ModelLayers.BANNER);
      this.flag = root.getChild("flag");
      this.pole = root.getChild("pole");
      this.bar = root.getChild("bar");
      this.shadowRadius = 0.4F;
   }

   @Override
   public void render(NexusEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
      Parsed banner = this.parse(entity);
      int overlay = LivingEntityRenderer.getOverlayCoords(entity, 0.0F);

      pose.pushPose();
      pose.mulPose(Axis.YP.rotationDegrees(180.0F - entity.getYRot()));
      // El pie del mástil (y = 12 en el modelo) queda a ras de suelo.
      pose.translate(0.0F, 12.0F * SCALE / 16.0F, 0.0F);
      pose.scale(SCALE, -SCALE, -SCALE);
      VertexConsumer solid = ModelBakery.BANNER_BASE.buffer(buffers, RenderType::entitySolid);
      this.pole.visible = true;
      this.pole.render(pose, solid, light, overlay);
      this.bar.render(pose, solid, light, overlay);
      long time = entity.level().getGameTime();
      float wave = ((float)Math.floorMod(entity.getId() * 7L + time, 100L) + partialTick) / 100.0F;
      this.flag.xRot = (-0.0125F + 0.01F * Mth.cos((float)(Math.PI * 2) * wave)) * (float)Math.PI;
      this.flag.y = -32.0F;
      BannerRenderer.renderPatterns(pose, buffers, light, overlay, this.flag, ModelBakery.BANNER_BASE, true, banner.base, banner.layers);
      pose.popPose();

      super.render(entity, yaw, partialTick, pose, buffers, light);
   }

   private Parsed parse(NexusEntity entity) {
      String json = entity.bannerJson();
      Parsed cached = this.parsed.get(json);
      if (cached != null) {
         return cached;
      }

      Parsed result = new Parsed(DyeColor.WHITE, BannerPatternLayers.EMPTY);
      try {
         BannerData data = json.isEmpty() ? null : GSON.fromJson(json, BannerData.class);
         if (data != null) {
            DyeColor base = DyeColor.byName(data.baseColor(), DyeColor.WHITE);
            List<BannerPatternLayers.Layer> layers = new ArrayList<>();
            HolderLookup.RegistryLookup<BannerPattern> patterns = entity.level().registryAccess().lookup(Registries.BANNER_PATTERN).orElse(null);
            if (patterns != null) {
               for (BannerData.Layer layer : data.layers()) {
                  ResourceLocation id = ResourceLocation.tryParse(layer.pattern());
                  if (id != null) {
                     patterns.get(ResourceKey.create(Registries.BANNER_PATTERN, id))
                        .ifPresent(p -> layers.add(new BannerPatternLayers.Layer(p, DyeColor.byName(layer.color(), base))));
                  }
               }
            }

            result = new Parsed(base, new BannerPatternLayers(layers));
         }
      } catch (RuntimeException ignored) {
         // Un estandarte ilegible se pinta blanco liso antes que tumbar el render.
      }

      if (this.parsed.size() > 64) {
         this.parsed.clear();
      }

      this.parsed.put(json, result);
      return result;
   }

   @Override
   public ResourceLocation getTextureLocation(NexusEntity entity) {
      return ModelBakery.BANNER_BASE.atlasLocation();
   }

   private record Parsed(DyeColor base, BannerPatternLayers layers) {
   }
}
