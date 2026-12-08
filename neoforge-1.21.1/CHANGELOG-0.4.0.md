# Warmod 0.4.0

The menus of nations and mercenary companies are now a book drawn by the mod itself, contracts are written on a page of that book, and leadership can be handed over.

## The book
Nations and mercenary companies now have a **book** instead of chest menus: an open book in the middle of the screen with tabs down its right edge. warMod draws it itself, so it needs no FancyMenu and no layout files.

- **Nation book** (`/nation menu`): cover with the nation's banner standing on its pole, territory with regions, colonies and guarantees, a clickable chunk map of each region, contracts, mail, members, customization and wars.
- **Company book** (`/compania`): camp, contracts, mail, members, customization and the nexus storage.
- **Members and roles** work the same in both books: pick someone to see them in full gear, change their role or kick them; create roles, drag them to set their rank, give them a colour and a description, and tick permissions one by one.
- **Customization** is one page for both: name, fill and border colour with a colour wheel, and the banner editor.
- **Mail in the book:** conversations as envelopes, the thread on the facing page, and a line at the bottom to reply. Nations now read and write their mail from the book too.
- **Storage** is the real nexus chest laid out on the two pages, next to your inventory.
- The tabs are all the same size and spacing in both books, and a tab you can't open is greyed out with the reason.
- Players without the mod's new client still get the chest menus. `"nativeBook": false` in `config/warmod.json` brings them back for everyone, and `fancyMenuScreens` keeps working as before.

## Contracts
- **Writing an offer is now a page of the book.** Choose the type (battle, retainer or errand), how it's paid, the war or the period, and type a note. On the right are the price slots and your own inventory: drop an item on a price slot to mark that amount (right-click adds one). The summary at the bottom shows the contract as it will read.
- Counter-offers use the same page, starting from the terms on the table.
- **Mercenary companies** (`/mercenaries`, or "Find mercenaries" in the contracts tab): each company shows its banner, how many they are, who they're on retainer with and what's open with your nation. Its members are listed with their roles.
- **A company's camp location is no longer shown** to other players, neither on its card nor in its member list.
- **"Write" opens a new letter in your nation's mail**, already addressed to that company, instead of leaving a command in chat. It needs the nation's mail permission; without it the button is greyed out.

## Leadership
- A nation or a company now has **a single leader**. Handing leadership over makes the previous leader a regular member.
- `/nation leader <player> [nation]` and `/compania lider <player>`: the leader hands over command. In a colony, the leader of its capital can change it too.
- For admins: `/nation admin leader set|remove`, `/compania admin lider dar|quitar` and `/faction admin leader <faction> <nation>`.

## Classes
- **The class selection screen is now drawn by Warmod**, with no FancyMenu needed: the same design, with the warrior's weapons and the mage's spells to pick. `"nativeClassScreen": false` goes back to `classScreenFancyMenuGui` or the chest.

## Territory protection
- New `"territoryProtection"` option (on by default). Turned off, nation land protects nothing, the protection tab disappears and whatever deposit a nation had is neither spent nor lost. Company camps and ships stay protected by their nexus either way.
- In the book, protection is its own tab: the status on the left with the slots to drop material into, your inventory on the right.

## Fixes
- Opening a contract could show a list of blank rows on the left page.
- The "now" next to a fresh message in the book's mail was always in Spanish.

## Notes
- Server and client both need 0.4.0 to see the book. An older client connected to a 0.4.0 server gets the chest menus.
- New config values: `nativeBook`, `nativeClassScreen`, `territoryProtection`. Existing configs keep working; the new values are added with their defaults.
- Nations or companies that had several leaders keep them until leadership is handed over; from then on there is one.
