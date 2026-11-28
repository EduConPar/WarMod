# Warmod 0.3.1

## Class selection

- **New command `/clase elegir`** (alias `/class elegir`): players pick their own class without going through the chest menu. It is meant for custom selection screens, such as one made with FancyMenu.
  - `/clase elegir guerrero <weapon>`: the warrior must name one of their starting weapons, for example `minecraft:iron_sword`.
  - `/clase elegir mago <slot> <slot>`: the mage picks spells by their slot number in their list.
  - `/clase elegir ingeniero`: the engineer has nothing to pick.
  - It only works for players who don't have a class yet. With the *personajes* mod installed it is disabled, because the class is chosen when creating a character.
  - The server checks every choice. A missing weapon, a spell that wasn't offered or the same spell twice is rejected with a message, and no class is given.
- **Mages choose their starting spells.** Each player gets a list of 6 spells drawn from the common level-1 spells, and picks 2 to inscribe in their Ironbound Tome. Before, both were random.
  - The list is fixed per player and world, so logging out and back in doesn't reroll it.
  - The classic chest menu keeps working as before and still gives random spells.
- **FancyMenu support.** When the class selection opens, Warmod fills FancyMenu variables with that player's spell list:
  - `hechizo_oferta_1` … `hechizo_oferta_6`: the spell ids.
  - `hechizo_oferta_N_nombre`: the translated spell names.
  - `hechizo_oferta_N_icono`: the icon textures.

  This needs Warmod on the client. FancyMenu stays optional.

## Config

- **`mageSpellOffer`** (default `6`): how many spells the mage chooses from.
- How many they keep is still set by **`mageStartingSpells`** (default `2`).

## Compatibility

- Clients on 0.3.0 can still join a 0.3.1 server. They only miss the spell list in FancyMenu, so update the client too if you use a custom selection screen.
