# Warmod 0.3.5

## Knowledge belongs to the character
- **What a character learns now stays with that character**: learned Iron's Spellbooks spells (the ones that must be learned, like eldritch spells), Epic Fight skills (learned and equipped), and Iron's Gems 'n Jewelry patterns.
- Switching characters swaps that knowledge too, and **when a character dies for good, everything it knew is gone with it**. A new character starts knowing nothing.
- Characters saved before this version keep whatever the player knew until they're saved again.
- New config option `characterKnowledgeAttachments`: extra player data (NeoForge attachment ids) to treat as character knowledge. Defaults to the jewelry patterns.

## Epic Fight
- **Epic Knights shields block like shields.** All 109 Epic Knights shields (round, heater, kite, elliptical, buckler, rondache, target, tartsche, pavise, and the corrupted round shield) now count as Epic Fight shields, so blocking with them in battle mode plays the shield block animation instead of treating them as plain items.
- **Ladders no longer lock your hotbar.** Climbing counted as "busy" (like mid-attack), so the mouse wheel and the drop key did nothing while on a ladder, vine or scaffolding. Both work again while climbing; skill casts still lock the hotbar as before.

## Company book (FancyMenu)
- **New mail page for mercenary companies**, built for a FancyMenu book screen: the company's threads in a 3×3 grid (unread ones marked), the whole open thread on the right page with scrolling, a reply box to answer without leaving the book, and a Write button that lists every nation, company (with their banners) and player (with their heads) to start a new conversation, also without leaving the book, with a search box that filters the list as you type. Opening the book or a conversation plays the page-turn sound, page dots, and a column of tabs to jump to the camp, contracts, members and customization. Map `warmod:compania/CompanyMailScreen` to your custom GUI in `fancyMenuScreens` and the company menu opens there; without that entry nothing changes. It also works as a plain chest for players without FancyMenu.
- **Camp page in the company book**: the nexus drawn with the company banner, its health, coordinates and whether it can be moved yet, and buttons to move it (or plant it) and to settle as a nation. The book pages now have their own keys, `warmod:compania/libro/*`.
- **Companies can pick a fill and a border color** in Customization, like nations. The book shows the company name in its fill color outlined in its border color, and mail author names in their company's or nation's fill color. Without a choice, the color comes from the company banner.
- Moving the nexus and settling as a nation ask for confirmation in a panel in the book.
- **Members page in the company book**: the member list, and the chosen member in full body with what their character is wearing, their class, level and role; change their role or kick them (with confirmation) without leaving the book. New FancyMenu element **Menu slot player** (`warmod_menu_player`).
- **Customization page in the company book**: the banner, the name (edited right there), a color wheel to pick an exact fill or border color, and a banner editor (base color, up to 6 pattern layers, live preview). New FancyMenu element **Color wheel** (`warmod_color_picker`).
- **Buttons your role can't use show up greyed out** in the company book (mail, camp, members, and the tabs), with the reason when you hover them, instead of disappearing. In a chest menu they show as a light gray dye with the reason.
- **The nexus storage opens from the company menu**, from anywhere: a Storage tab in the book (and a button in the chest menu). Right-clicking the nexus no longer opens it; it only shows its health. The storage needs the nexus planted, closes on everyone who has it open as soon as the nexus is hit, and stays locked until the hits stop for `nexusStorageAttackLockSeconds` (new config option, 30 by default), so it can't be emptied from afar during a raid.
- **Roles page in the company book**: the roles on the right, top to bottom, **dragged to reorder the hierarchy**; on the left, an editor for the chosen role with its name, a color square that opens the color wheel, the permissions in two groups (player and administration) with their icons, and a description. Changes are a draft until you press Save; Create role opens a new one, and Delete asks for confirmation. Roles at or above your own are shown read-only. New FancyMenu elements **Drag list** (`warmod_drag_list`) and **Menu slot color** (`warmod_menu_color`); **Menu slot text** can now be left-aligned with a fixed size.
- **Roles can have any RGB color** (picked with the wheel in the book). Chest menus and chat show the closest of the 16 chat colors.
- In a FancyMenu screen that replaces a menu, text boxes now send what was typed right before any click, so a Save button never arrives before the text; clearing a box is sent too.
- **Roles can have a description**, set in the role editor (right click clears it). The book shows it under the role name when picking a role.
- New FancyMenu element **Menu slot text** (`warmod_menu_text`), and color codes `§g`…`§t` whose colors come from the open menu.
- New FancyMenu element **Menu slot nexus** (`warmod_menu_nexus`): draws a company's nexus with its banner.
- New FancyMenu element **Menu slot item** (`warmod_menu_item`): draws the real item in a menu slot, so heads keep their skin and banners their pattern.
- A menu item can give its FancyMenu screen its own text through `custom_data` (`warmod_pantalla_texto`); multi-line descriptions show as several lines.
- `/pantalla ejemplo compania|nacion [miembro]` (admins): open the menu of a made-up company or nation, with placeholder members, roles, letters and camp, to see how the screens work without belonging to either. Add `miembro` to join with the lowest role and see the buttons it can't use. Nothing in it is saved, and anything that would reach the real server (planting the nexus, contracts, chat mail, depositing items) does nothing.
- `/pantalla probar <gui> <key>` (admins): try a FancyMenu screen on the live server, just for yourself until you log out, before adding it to the config for everyone.
- A FancyMenu text box bound to the variable `pantalla_buscar` searches as you type (`/pantalla buscar`).
- In a FancyMenu screen that replaces a menu, **Enter in a text box presses its send button**, and a scrolling text goes back to the top when what it shows changes.
- **ESC now closes a FancyMenu screen that replaces a menu**, instead of dropping back to the chest behind it.

## Territory
- **The title shown when you enter a nation's territory now uses the nation's fill color**, the one you see on the map, instead of its border color. Nations without a fill color keep using the border color.

## Fixes
- **Switching or creating characters no longer gives back a lost life.** Skill points were tracked per player instead of per character, so switching to a character with more unspent points counted as "gaining a point", which cleared the last-life (hardcore) state of the character mod. The point count now starts over with each character.
