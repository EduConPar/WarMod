# Warmod 0.3.4

## Character selection screen for FancyMenu
- **New FancyMenu elements “Busto de personaje 1…8”:** the player's own skin from the chest up, wearing what that character had on at logout (cosmetic armour included), clipped to the element's box.
  - Idle animation, a slight tilt, and the head follows the mouse while hovered.
  - Always drawn with the vanilla model, so Epic Fight and GeckoLib armour (Iron's Spellbooks) show correctly.
- **Each character slot is copied into FancyMenu variables:**
  - `personaje_N_estado` (`bloqueado`, `vacio` or `ocupado`)
  - `personaje_N_clase` and `personaje_N_clase_id`
  - `personaje_N_nivel`
- For now the level is the character's total earned skill points.

## FancyMenu screens
- **No more chest flash:** a menu replaced through `fancyMenuScreens` now opens its FancyMenu screen at the same moment as the chest, so the chest is never drawn.

## API
- New for character mods:
  - `CharacterApi.sendCharacterSlots`
  - `CharacterApi.level` and `CharacterApi.classOf` for saved characters
