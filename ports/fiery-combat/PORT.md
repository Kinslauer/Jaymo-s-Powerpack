# Fiery Combat (Bedrock add-on, fieryabyss): port source

`upstream.mcaddon` is Fiery Combat 26.50 (CurseForge file "Fiery Combat.mcaddon", uploaded 2026-10-01), as Andy gave it
on 2026-12-08. It's a zip holding two zips: `Fiery Combat Add-on BP.mcpack` (the behaviour pack: `scripts/main.js`,
minified) and `Fiery Combat Add-on RP.mcpack` (the resource pack: animations, particles, sounds, textures).

Most JSON sits in `__brarchive/**/*.brarchive` bundles. Format: 16-byte header (`uint32` entry count at byte 8), then
256-byte entries (name length byte, name, offsets: `uint32` offset at +248 and size at +252, little endian), then the
data, with offsets counted from the end of the entry table. `unpack.py` here unpacks the whole add-on into a folder.

What it does and what we take: `docs/FieryCombat-Plan.md`. Credit and permission: `licenses/fiery-combat/CREDIT.md`.
