package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.domain.BannerData;
import com.warmod.domain.NationRole;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;

/** Construye los iconos del menú: nombre sin cursiva, descripción por líneas y poco más. */
public final class Icons {
   private Icons() {
   }

   public static ItemStack of(Item item, String name, String... lore) {
      return of(item, Component.literal(name).withStyle(s -> s.withItalic(false).withColor(ChatFormatting.WHITE)), lore);
   }

   public static ItemStack of(Item item, Component name, String... lore) {
      ItemStack stack = new ItemStack(item);
      stack.set(DataComponents.CUSTOM_NAME, name);
      if (lore.length > 0) {
         stack.set(DataComponents.LORE, new ItemLore(lines(Arrays.asList(lore))));
      }

      return stack;
   }

   public static ItemStack titled(Item item, String name, List<String> lore) {
      ItemStack stack = new ItemStack(item);
      stack.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(s -> s.withItalic(false).withColor(ChatFormatting.WHITE)));
      stack.set(DataComponents.LORE, new ItemLore(lines(lore)));
      return stack;
   }

   /**
    * Las líneas de descripción van sin cursiva y en gris salvo que traigan su propio código de color.
    * Vanilla las pone en morado y cursiva por defecto, que aquí se lee fatal.
    */
   private static List<Component> lines(List<String> lore) {
      List<Component> out = new ArrayList<>();

      for (String line : lore) {
         boolean coloured = line.startsWith("§");
         out.add(Component.literal(line).withStyle(s -> coloured ? s.withItalic(false) : s.withItalic(false).withColor(ChatFormatting.GRAY)));
      }

      return out;
   }

   /**
    * La textura de la cabeza con la exclamación, tal cual la sirve textures.minecraft.net. Va sin
    * firmar, que es como funcionan todas las cabezas personalizadas: el cliente solo necesita la URL.
    */
   private static final String INFO_SKIN =
      "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZDI5NWE5MjkyMzZjMTc3OWVhYjhmNTcyNTdhODYwNzE0OThhNDg3MDE5Njk0MWY0YmZlMTk1MWU4YzZlZTIxYSJ9fX0=";
   /** Cabeza verde con un «+»: todo lo que añade. */
   private static final String PLUS_SKIN =
      "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYjA1NmJjMTI0NGZjZmY5OTM0NGYxMmFiYTQyYWMyM2ZlZTZlZjZlMzM1MWQyN2QyNzNjMTU3MjUzMWYifX19";
   /** Cabeza roja con un «−»: todo lo que quita. */
   private static final String MINUS_SKIN =
      "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNGU0YjhiOGQyMzYyYzg2NGUwNjIzMDE0ODdkOTRkMzI3MmE2YjU3MGFmYmY4MGMyYzViMTQ4Yzk1NDU3OWQ0NiJ9fX0=";

   /** Cabeza con una exclamación, para lo que solo hay que leer al pasar el ratón por encima. */
   public static ItemStack infoHead(String name, List<String> lore) {
      return skull(INFO_SKIN, name, lore);
   }

   /** El botón de añadir. */
   public static ItemStack plusHead(String name, List<String> lore) {
      return skull(PLUS_SKIN, name, lore);
   }

   /** El botón de quitar. */
   public static ItemStack minusHead(String name, List<String> lore) {
      return skull(MINUS_SKIN, name, lore);
   }

   /** La cabeza de un jugador de verdad: el cliente la resuelve sola a partir del perfil. */
   public static ItemStack playerHead(UUID player, String name, List<String> lore) {
      ItemStack stack = titled(Items.PLAYER_HEAD, name, lore);
      stack.set(DataComponents.PROFILE, new ResolvableProfile(Optional.empty(), Optional.of(player), new PropertyMap()));
      return stack;
   }

   private static ItemStack skull(String skin, String name, List<String> lore) {
      ItemStack stack = titled(Items.PLAYER_HEAD, name, lore);
      // En el authlib de 1.21.1 el perfil se construye con id y nombre, y las propiedades se
      // añaden después: no existe el constructor de tres argumentos ni el de PropertyMap con multimap.
      GameProfile profile = new GameProfile(
         UUID.nameUUIDFromBytes(("warmod:" + skin).getBytes(StandardCharsets.UTF_8)), "warmod"
      );
      profile.getProperties().put("textures", new Property("textures", skin));
      stack.set(DataComponents.PROFILE, new ResolvableProfile(profile));
      return stack;
   }

   /**
    * El estandarte de una nación como objeto. Si no tiene ninguno se usa uno blanco liso, que es lo
    * más parecido a «todavía sin bandera» sin dejar el hueco vacío.
    */
   public static ItemStack banner(BannerData data, RegistryAccess registries, String name, List<String> lore) {
      DyeColor base = data == null ? DyeColor.WHITE : colorOf(data.baseColor(), DyeColor.WHITE);
      ItemStack stack = titled(bannerItem(base), name, lore);
      if (data == null || data.layers().isEmpty()) {
         return stack;
      }

      HolderLookup.RegistryLookup<BannerPattern> patterns = registries.lookup(Registries.BANNER_PATTERN).orElse(null);
      if (patterns == null) {
         return stack;
      }

      List<BannerPatternLayers.Layer> layers = new ArrayList<>();
      for (BannerData.Layer layer : data.layers()) {
         patterns.get(ResourceKey.create(Registries.BANNER_PATTERN, ResourceLocation.withDefaultNamespace(layer.pattern())))
            .ifPresent(pattern -> layers.add(new BannerPatternLayers.Layer(pattern, colorOf(layer.color(), base))));
      }

      if (!layers.isEmpty()) {
         stack.set(DataComponents.BANNER_PATTERNS, new BannerPatternLayers(layers));
      }

      return stack;
   }

   private static Item bannerItem(DyeColor color) {
      return BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(color.getSerializedName() + "_banner"));
   }

   private static DyeColor colorOf(String name, DyeColor fallback) {
      if (name == null) {
         return fallback;
      }

      DyeColor color = DyeColor.byName(name, null);
      return color == null ? fallback : color;
   }

   /**
    * El objeto con el que se enseña un rol: el que le hayan puesto, o el de siempre —corona para
    * quien manda, casco de cuero para el resto— si nadie ha elegido ninguno.
    */
   public static Item roleItem(NationRole role) {
      if (role.icon != null && !role.icon.isBlank()) {
         Item chosen = BuiltInRegistries.ITEM.get(ResourceLocation.parse(role.icon));
         if (chosen != Items.AIR) {
            return chosen;
         }
      }

      return role.isLeader() ? Items.GOLDEN_HELMET : Items.LEATHER_HELMET;
   }

   /** El cristal gris que rellena los huecos, para que no se vea el fondo del cofre. */
   public static ItemStack filler() {
      ItemStack stack = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
      stack.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
      return stack;
   }

   /**
    * Un botón que se ve pero no se puede usar, con el motivo debajo. El libro de la compañía lo pinta
    * apagado: un tinte gris claro en su casilla es la señal.
    */
   public static ItemStack disabled(String name, String reason) {
      return of(Items.LIGHT_GRAY_DYE, "§7" + name, "§c" + reason);
   }

   public static ItemStack back() {
      return of(Items.ARROW, Msg.raw("warmod.ui.icons.1"));
   }
}
