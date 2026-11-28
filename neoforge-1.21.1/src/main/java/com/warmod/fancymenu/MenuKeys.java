package com.warmod.fancymenu;

import com.warmod.WarMod;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * El nombre con el que la config de warMod se refiere a un menú abierto, para decidir qué pantalla de
 * FancyMenu lo sustituye.
 *
 * <p>Un menú puede dar el suyo con un método público {@code String fancyMenuKey()}, sin depender de
 * warMod para nada: se busca por reflexión. Es lo que hacen los que tienen varias páginas en el mismo
 * contenedor, para que cada página tenga su pantalla. Si no lo tiene, el nombre sale de su clase
 * ({@code bounty:BountyMenu}) o, para los de Minecraft, de su tipo ({@code minecraft:generic_9x3}).
 */
public final class MenuKeys {
   private static final Set<String> GENERIC_ROOTS = Set.of("com", "net", "org", "io", "de", "dev", "me");
   private static final ClassValue<Optional<Method>> KEY_METHOD = new ClassValue<>() {
      @Override
      protected Optional<Method> computeValue(Class<?> type) {
         try {
            Method method = type.getMethod("fancyMenuKey");
            return method.getReturnType() == String.class ? Optional.of(method) : Optional.empty();
         } catch (NoSuchMethodException e) {
            return Optional.empty();
         }
      }
   };

   private MenuKeys() {
   }

   public static String of(AbstractContainerMenu menu) {
      Optional<Method> method = KEY_METHOD.get(menu.getClass());
      if (method.isPresent()) {
         try {
            Object key = method.get().invoke(menu);
            if (key instanceof String text && !text.isBlank()) {
               return text;
            }
         } catch (ReflectiveOperationException | RuntimeException e) {
            WarMod.LOGGER.warn("FancyMenu: {} no supo dar su clave; se usa la de su clase", menu.getClass().getName(), e);
         }
      }

      String name = menu.getClass().getName();
      if (name.startsWith("net.minecraft.")) {
         try {
            ResourceLocation type = BuiltInRegistries.MENU.getKey(menu.getType());
            if (type != null) {
               return type.toString();
            }
         } catch (UnsupportedOperationException e) {
            // El inventario del jugador no tiene tipo.
         }

         return "minecraft:" + menu.getClass().getSimpleName();
      }

      String[] parts = name.split("\\.");
      String namespace = parts.length > 2 && GENERIC_ROOTS.contains(parts[0]) ? parts[1] : parts[0];
      return namespace + ":" + menu.getClass().getSimpleName();
   }
}
