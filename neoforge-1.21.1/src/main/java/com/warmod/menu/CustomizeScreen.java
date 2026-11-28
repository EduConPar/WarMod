package com.warmod.menu;

import com.warmod.domain.BannerData;
import com.warmod.dynmap.ColorUtil;
import com.warmod.i18n.Msg;
import com.warmod.domain.NationPermission;
import com.warmod.domain.Zone;
import com.warmod.protection.Protection;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Nombre, colores y estandarte.
 *
 * <p>Los dos colores del mapa se eligen de una paleta de lana, que es la forma más directa de ver
 * qué se está poniendo. El nombre necesita escribir texto y eso un cofre no lo permite, así que el
 * menú deja el comando preparado en el chat en vez de simularlo.
 */
public class CustomizeScreen extends ZoneScreen {
   private static final int BACK = 45;
   private static final int NAME = 4;
   private static final int BANNER = 49;
   private static final int FILL_ROW = 10;
   private static final int BORDER_ROW = 28;
   private static final int FILL_HEX = FILL_ROW + 8;
   private static final int BORDER_HEX = BORDER_ROW + 8;

   static final DyeColor[] PALETTE = {
      DyeColor.WHITE, DyeColor.LIGHT_GRAY, DyeColor.GRAY, DyeColor.BLACK, DyeColor.BROWN, DyeColor.RED,
      DyeColor.ORANGE, DyeColor.YELLOW, DyeColor.LIME, DyeColor.GREEN, DyeColor.CYAN, DyeColor.LIGHT_BLUE,
      DyeColor.BLUE, DyeColor.PURPLE, DyeColor.MAGENTA, DyeColor.PINK
   };

   @Override
   public void build(NationMenu menu, Zone zone) {
      for (int i = 0; i < NationMenu.SIZE; i++) {
         menu.container().setItem(i, Icons.filler());
      }

      menu.container().setItem(NAME, Icons.of(Items.NAME_TAG, "§f" + zone.displayName,
         Msg.raw("warmod.ui.customize.1"),
         "", Msg.raw("warmod.ui.customize.2")));

      menu.container().setItem(FILL_ROW - 1, Icons.of(Items.PAINTING, Msg.raw("warmod.ui.customize.3"),
         Msg.raw("warmod.ui.customize.4"),
         Msg.raw("warmod.ui.customize.5") + hex(zone.fillColor)));
      menu.container().setItem(BORDER_ROW - 1, Icons.of(Items.ITEM_FRAME, Msg.raw("warmod.ui.customize.6"),
         Msg.raw("warmod.ui.customize.7"),
         Msg.raw("warmod.ui.customize.5") + hex(zone.color)));

      menu.container().setItem(FILL_HEX, Icons.of(Items.WRITABLE_BOOK, Msg.raw("warmod.ui.customize.8"),
         Msg.raw("warmod.ui.customize.9"),
         Msg.raw("warmod.ui.customize.5") + hex(zone.fillColor),
         "", Msg.raw("warmod.ui.customize.10")));
      menu.container().setItem(BORDER_HEX, Icons.of(Items.WRITABLE_BOOK, Msg.raw("warmod.ui.customize.11"),
         Msg.raw("warmod.ui.customize.9"),
         Msg.raw("warmod.ui.customize.5") + hex(zone.color),
         "", Msg.raw("warmod.ui.customize.10")));

      for (int i = 0; i < PALETTE.length && i < 16; i++) {
         menu.container().setItem(FILL_ROW + i % 8 + (i / 8) * 9, wool(PALETTE[i], "relleno"));
         menu.container().setItem(BORDER_ROW + i % 8 + (i / 8) * 9, wool(PALETTE[i], "borde"));
      }

      List<String> bannerLore = new ArrayList<>();
      bannerLore.add(zone.banner == null ? Msg.raw("warmod.ui.customize.12") : Msg.raw("warmod.ui.customize.13"));
      bannerLore.add("");
      bannerLore.add(Msg.raw("warmod.ui.customize.14"));
      bannerLore.add(Msg.raw("warmod.ui.customize.15"));
      menu.container().setItem(BANNER, Icons.titled(Items.WHITE_BANNER, Msg.raw("warmod.ui.customize.16"), bannerLore));

      menu.container().setItem(BACK, Icons.back());
   }

   /**
    * Pide un texto y vuelve a esta misma pantalla, haya escrito algo o se haya arrepentido. Los
    * botones del menú ejecutan; el chat no pinta nada aquí.
    */
   private static void prompt(NationMenu menu, Zone zone, ServerPlayer player, String title, String initial, List<String> hint, Consumer<String> action) {
      var state = menu.state();
      var painter = menu.painter();
      String origin = menu.originId();
      Runnable back = () -> NationMenu.open(state, painter, player, zone, new CustomizeScreen(), origin);
      TextPrompt.open(player, title, initial, hint, text -> {
         action.accept(text);
         back.run();
      }, back);
   }

   static String hexDigits(Integer color) {
      return color == null ? "" : String.format("%06X", color & 0xFFFFFF);
   }

   static ItemStack wool(DyeColor color, String what) {
      return Icons.of(
         net.minecraft.core.registries.BuiltInRegistries.ITEM
            .get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(color.getSerializedName() + "_wool")),
         "§f" + color.getSerializedName(),
         Msg.raw("warmod.ui.customize.17") + what
      );
   }

   static String hex(Integer color) {
      return color == null ? Msg.raw("warmod.ui.customize.18") : String.format("#%06X", color & 0xFFFFFF);
   }

   @Override
   public void onClick(NationMenu menu, Zone zone, int slot, int button, ClickType input, ServerPlayer player) {
      if (slot == BACK) {
         menu.show(new MainScreen());
         return;
      }

      if (!Protection.hasPermission(menu.state(), zone, player.getUUID(), NationPermission.CUSTOMIZE)) {
         return;
      }

      if (slot == NAME) {
         prompt(menu, zone, player, Msg.raw("warmod.ui.customize.19"), zone.displayName,
            List.of(Msg.raw("warmod.ui.customize.20"), Msg.raw("warmod.ui.customize.21")),
            name -> {
               menu.state().rename(zone, name);
               player.sendSystemMessage(Msg.ok("warmod.nation.renamed", name));
            });
         return;
      }

      if (slot == BANNER) {
         ItemStack held = player.getMainHandItem();
         if (button == 1) {
            zone.banner = null;
            menu.state().markChanged();
         } else if (held.getItem() instanceof BannerItem bannerItem) {
            zone.banner = bannerFrom(held, bannerItem);
            menu.state().markChanged();
         } else {
            player.sendSystemMessage(ListScreen.suggest(Msg.raw("warmod.ui.customize.22"), "/nation banner"));
            return;
         }

         menu.refresh();
         return;
      }

      if (slot == FILL_HEX || slot == BORDER_HEX) {
         boolean fill = slot == FILL_HEX;
         prompt(menu, zone, player, fill ? Msg.raw("warmod.ui.customize.23") : Msg.raw("warmod.ui.customize.24"), hexDigits(fill ? zone.fillColor : zone.color),
            List.of(Msg.raw("warmod.ui.customize.25"), Msg.raw("warmod.ui.customize.26")),
            text -> {
               OptionalInt parsed = ColorUtil.parse(text);
               if (parsed.isEmpty()) {
                  player.sendSystemMessage(Msg.err("warmod.err.bad_color", text));
                  return;
               }

               menu.state().setColor(zone, fill ? null : parsed.getAsInt(), fill ? parsed.getAsInt() : null);
               player.sendSystemMessage(
                  Msg.ok(fill ? "warmod.nation.color.fill.ok" : "warmod.nation.color.border.ok", zone.displayName, ColorUtil.toHex(parsed.getAsInt()))
               );
            });
         return;
      }

      DyeColor picked = paletteAt(slot, FILL_ROW);
      if (picked != null) {
         menu.state().setColor(zone, null, picked.getTextureDiffuseColor() & 0xFFFFFF);
         menu.refresh();
         return;
      }

      picked = paletteAt(slot, BORDER_ROW);
      if (picked != null) {
         menu.state().setColor(zone, picked.getTextureDiffuseColor() & 0xFFFFFF, null);
         menu.refresh();
      }
   }

   static DyeColor paletteAt(int slot, int row) {
      for (int i = 0; i < PALETTE.length && i < 16; i++) {
         if (row + i % 8 + (i / 8) * 9 == slot) {
            return PALETTE[i];
         }
      }

      return null;
   }

   static BannerData bannerFrom(ItemStack stack, BannerItem item) {
      List<BannerData.Layer> layers = new ArrayList<>();
      var patterns = stack.get(DataComponents.BANNER_PATTERNS);
      if (patterns != null) {
         for (var layer : patterns.layers()) {
            layer.pattern()
               .unwrapKey()
               .ifPresent(key -> layers.add(new BannerData.Layer(key.location().getPath(), layer.color().getSerializedName())));
         }
      }

      return new BannerData(item.getColor().getSerializedName(), layers);
   }
}
