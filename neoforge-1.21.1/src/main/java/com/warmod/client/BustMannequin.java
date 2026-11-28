package com.warmod.client;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.player.Player;

/**
 * La figura del busto de la pantalla de personajes: una copia del jugador que no está en el mundo.
 *
 * <p>No está en la lista de jugadores, así que no sabría ni su skin ni su modo de juego: nunca está en
 * espectador (no se dibujaría), toma la skin directamente del jugador y no lleva el nombre flotando
 * encima. Epic Fight no la dibuja con su modelo (ver {@code EpicFightBustCompat}).
 */
public class BustMannequin extends RemotePlayer {
   public BustMannequin(ClientLevel level, GameProfile profile) {
      super(level, profile);
   }

   /** Las capas exteriores de la skin (chaqueta, mangas, sombrero…), las que el jugador tenga activadas. */
   public void copyLayersFrom(Player player) {
      this.getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, player.getEntityData().get(DATA_PLAYER_MODE_CUSTOMISATION));
   }

   @Override
   public boolean isSpectator() {
      return false;
   }

   @Override
   public boolean isCreative() {
      return false;
   }

   @Override
   public PlayerSkin getSkin() {
      LocalPlayer player = Minecraft.getInstance().player;
      return player != null ? player.getSkin() : super.getSkin();
   }

   @Override
   public boolean isInvisibleTo(Player viewer) {
      // Solo lo consulta el nombre flotante: el cuerpo se dibuja igual.
      return true;
   }
}
