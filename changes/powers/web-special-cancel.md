# Web moves take the special cancel after a parry
- **Web Shot** (V held) started right after a parry begins half charged, and the charge bar under its chip shows it.
- **Big suit**: the ground tear comes in half its wind-up, and so does the Clap.
- **Tendrils**: a heavy cross with a held chunk starts with the chunk already half hauled back.
- The waiting riposte is now told to the player's client too (`Tempo.RIPOSTE`), so a move the client draws can start as far along as the server has it.
- Classes: `Tempo`, `WebPower`, `WebPowerClient`, `WebBrute`, `WebBruteArts`, `WebTendrils`.
- Built; not played. Left as they are: the Nova (an ultimate with its own film), the leap's charge (a jump, not a blow), and moves that fire at once.
