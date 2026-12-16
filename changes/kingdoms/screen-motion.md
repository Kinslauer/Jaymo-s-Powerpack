# Screen motion - pages, steps and talk lines move in
- **Life story**: Next slides the new page in from the right, Back from the left. Framed pages slide under their heading; the full-screen list and gender pages slide whole; the carousels' own slides follow the Screen motion switch.
- **MCA's creator and editor**: a new page (the start-up creator's steps, the editor's tabs) slides in by the pages' order; the backdrop stays (`McaPageSlideMixin`). A page rebuilt in place doesn't.
- **Books**: every written book (lore books, tales) slides its page in when turned (`BookPageSlideMixin` on the game's book screen); so do the horse handbook, the lore codex (and a newly picked book) and the astronomer's journal.
- **Talk lines**: a new line's box rises a few pixels into place as its words fade in, in every talk box (villagers, Z Fighter folk, illagers, story scenes; `TypedLine`).
- Off with Settings > Screen motion (`client/ui/ScreenMotion`, Kingdoms' copy).
- Built and compiled; not played.
