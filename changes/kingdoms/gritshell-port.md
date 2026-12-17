# Gritshell port - swamp mud turtle, shell armour, mud spit, old turtle
- **Gritshell** (ported from the MIT mod Gritshell by Rofoo, Monkey_Biznec and Kerdo): sleeps buried in a mud pit in swamps, mangrove swamps, glistening swamp and dark swamp (1 pit per 100 chunks, never respawns). 160 hp, 7 attack, an 80-point shell; while shelled only head hits hurt and projectiles bounce. Mud spit (3 damage) muddies 3 random slots for 10 s, smears the screen and turns hearts swampy. Drops turtle meat and scutes; a Silk Touch kill breaks off its whole Shell.
- **Shell** (chest armour, 100 durability, mended with scutes): double-tap sneak while standing to hide in it (no damage, 3x slower healing, can't move). Advancement "A Hard Shell to Crack".
- **Morning Star Core** (item and block), **Scute**, painting **The Old Turtle**, the **old turtle** mob (rare, Verdant world only), **Turtle Meat** (raw and cooked; mutton textures for now).
- Swamp villagers may make small talk about something big sleeping in the mud.
- Classes: gritshell/* (Gritshell, ShellCrack, MudBall, Mudding, ShellHiding, OldTurtle, MudPit, CoreBlock, Gritshells), mixin/gritshell/*, client/gritshell/*, client/mixin/gritshell/*, SmallTalk mud topic. MIT notice in licenses/gritshell-MIT.txt.
- Compiles; not played. Mixins and renderers are compile-checked only.
