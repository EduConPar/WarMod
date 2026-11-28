package com.warmod.client;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;

/**
 * La figura de un miembro en el libro de la compañía: como la del busto, pero con la skin de ese
 * jugador. Si está conectado sale de la lista de jugadores; si no, de su perfil, que se pide a Mojang
 * como el de las cabezas y llega al cabo de un momento (mientras, la skin por defecto).
 *
 * <p>Lleva un UUID propio y no el del jugador, por lo mismo que el busto: Cosmetic Armor le pondría el
 * disfraz de quien está jugando.
 */
public final class MemberMannequin extends BustMannequin {
   private ResolvableProfile profile;
   private java.util.concurrent.CompletableFuture<ResolvableProfile> resolving;

   public MemberMannequin(ClientLevel level, GameProfile profile) {
      super(level, profile);
      // Todas las capas de la skin: chaqueta, mangas, perneras y sombrero.
      this.getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, (byte)0x7F);
   }

   /** El perfil del miembro, con el que se busca su skin. */
   public void setProfile(ResolvableProfile profile) {
      if (this.profile == null || !this.profile.equals(profile)) {
         this.profile = profile;
         this.resolving = profile.isResolved() ? null : profile.resolve();
      }
   }

   @Override
   public PlayerSkin getSkin() {
      Minecraft minecraft = Minecraft.getInstance();
      if (this.profile == null) {
         return super.getSkin();
      }

      if (this.profile.id().isPresent() && minecraft.getConnection() != null) {
         PlayerInfo info = minecraft.getConnection().getPlayerInfo(this.profile.id().get());
         if (info != null) {
            return info.getSkin();
         }
      }

      ResolvableProfile resolved = this.profile.isResolved() ? this.profile
         : this.resolving != null && this.resolving.isDone() && !this.resolving.isCompletedExceptionally() ? this.resolving.join() : null;
      return resolved == null
         ? net.minecraft.client.resources.DefaultPlayerSkin.get(this.profile.id().orElse(this.getUUID()))
         : minecraft.getSkinManager().getInsecureSkin(resolved.gameProfile());
   }
}
