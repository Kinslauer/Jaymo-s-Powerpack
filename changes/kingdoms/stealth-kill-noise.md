# Stealth kills make their weapon's noise; Tools of the Trade perk
- **Stealth kill noise**: Jaymo's Powers asks Kingdoms to make each stealth kill's noise (object share `jaymoskingdoms:stealth_noise`), heard like any other noise: faint, mobs stop and turn; clear, they come to look. Quiet kills carry about 4 blocks, loud ones about 12, silent ones none. `StealthKills.noise`, `Hearing.register`.
- **Loud kills** still count for Stealth experience, but Into the Dark only follows a silent or quiet one. `StealthKills.killed`, `Skills`.
- **Tools of the Trade** (Rogue's Arts, row 1, middle): every weapon gets its own stealth kill in Jaymo's Powers; without it, today's moves. `Skills.Perk.TOOLS_OF_THE_TRADE`, `SkillIcons`, rogues-arts lang.
- Built by the PR checks only; not played.
