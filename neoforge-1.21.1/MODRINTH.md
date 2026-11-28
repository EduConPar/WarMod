# Warmod

**Player-run nations drawn on the Dynmap web map, and everything they fight over: borders, wars, mercenaries, classes and the calendar.**

Warmod is the backbone of a political survival server. Players found nations, grow them chunk by chunk, band together in factions, take colonies and go to war over land. Everything is visible on Dynmap: every nation is one of its area markers, so the web map is the political map. Around that core it adds mercenary companies for hire, classes with skill trees, parties, a combat tag, and a yearly calendar tied to the seasons.

## Nations

- **Found a nation** with `/nation` and claim land chunk by chunk. Its borders, colour and banner show up on Dynmap in real time.
- **Roles and permissions:** leaders create ranks with their own colour and decide who can build, open containers, invite or manage.
- **Protection** is paid in iron and runs down in real time, even while the server is off. Unprotected land is fair game.
- **Factions** join nations into alliances, and **colonies** attach a nation to a capital.
- **A head start for new nations:**
  - Seven days of **war grace**: they can't declare war, be declared on, or get dragged into one.
  - Seven chunk-days of **free protection**, spread over their starting land.
  - A nation that becomes a colony takes on whatever protection its capital has left.

## War

- **Declare war** on another nation with `/war`. While it lasts, enemy borders close: players from the other side are bounced back at the border.
- **Battles are scheduled** in advance and announced to the whole server, with the regions at stake.
- **Conquest is done with banners.** Plant your side's war banner inside an attacked region and hold it. Defenders can pause the capture by standing inside, or tear the banner down to reset it. A captured region changes hands.
- Fallen players can **spectate** their side until they're back in the fight.
- Every war is written into a **chronicle**, with its battles and events in its own menu, and a sword that shows how fierce it was.

## Mercenary companies

- **`/compania`** founds a mercenary company around a **nexus**: a 3×3-chunk camp with shared storage, where members without a bed respawn. A nexus can also ride a **Create Aeronautics** ship and travel with it.
- The nexus must keep a way out. Walling it in leaves the whole camp unprotected.
- Companies sell their swords through **contracts**:
  - for a single battle, for a whole war, or for a one-off errand;
  - with offers, counter-offers and a payment held in escrow.
- **`/mercenarios`** and **`/contratos`** list companies and deals.
- **`/correo`** is threaded in-game mail between players, nations, factions and companies.

## Classes and skill trees

- **Warrior, mage and engineer**, each with its own health, starting kit and attributes. The mage is built on Iron's Spellbooks, the engineer on Create.
- **Skill trees** (press **J**) spend points on stats and Epic Fight skills. The trees are defined in JSON, so they're easy to extend.
- With **Epic Fight**: stamina costs per weapon, a circular stamina wheel, combat mode that switches on when you draw a melee weapon, and resting at a campfire.

## Parties

- **`/party`** groups up to **six** players. The leader invites, kicks, lists and disbands; everyone else can accept, decline or leave. Parties survive restarts.
- **No friendly fire** between members.
- **Locator bar:** the 1.21.6 locator bar, backported to 1.21.1 and showing only your party. It takes the experience bar's place and gives it back for a moment whenever you gain XP.
- **Voice:** with Simple Voice Chat, founding a party opens a private voice group for it.
- With **Pocket Dungeons**, the whole party enters dungeons and raids together.

## Combat tag

Hit another player, or get hit by one, and **both** of you are in combat for 20 seconds. **Log out while tagged and your character dies.** That death ignores armor, shields and totems, and counts as a kill for your last attacker. It applies everywhere, in war and in peace. Hits between party members or inside protected land don't count.

## Calendar

`/fecha` shows the server's own date: a real calendar year, twelve months of 28 to 31 days, synced to **Serene Seasons** so the season always matches the date. Foliage colours shift smoothly from day to day instead of jumping. Signed and copied books are stamped with who signed them and on which in-game date, the way Camerapture stamps its photos.

## Requirements

- Minecraft **1.21.1** and **NeoForge** 21.1 or newer, on **both server and client**.
- **Dynmap** on the server. Dynmap has no official NeoForge build; Warmod ships alongside its own NeoForge port of Dynmap 3.7-beta-8.

Optional, each one adds its part when present:
- **Serene Seasons**: calendar and season colours.
- **Epic Fight**: stamina and combat mode.
- **Iron's Spellbooks**: the mage.
- **Create** and **Create Aeronautics (Sable)**: the engineer, and nexuses on ships.
- **Simple Voice Chat**: party voice groups.
- **Epic Knights**: rebalanced recipes.

Companion mods: **Character Creator** (several characters per player), **Bounty Hunting** (player bounties) and **Pocket Dungeons** (instanced dungeons).

Licensed MIT.
