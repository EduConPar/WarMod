# Warmod 0.3.7

## Fixes
- **The new-year announcement now follows the server's language.** It used to come in Spanish whatever the `language` in `config/warmod.json` was. It now uses the mod's language files ("Year 2027 begins!" in English).
- `msgNewYear` is now empty by default, which means "use the language file". If your config still has the old Spanish text, it's cleared on startup. A text you wrote yourself is kept and used as before.

## Notes
- No other config changes.
