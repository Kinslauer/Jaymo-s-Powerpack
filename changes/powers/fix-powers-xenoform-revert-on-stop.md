# Leaving a world while changed into an alien no longer leaves alien traces on you
- Quitting a single-player world (or stopping the server) while changed by the Xeno-Band now turns you back first, as logging out already did. Before, only an Ultimate's world changes were undone at a stop: the alien's tags stayed saved on you (so Kingdoms' townsfolk and guards still took you for an alien after you rejoined as yourself), its own clean-up never ran (a Prism's crystal wall, anything riding you), and you came back with the alien's health instead of your own.
- `XenoformPower`'s `SERVER_STOPPING` handler calls `revert` for every online player still changed (which runs the Ultimate's undoing too).
- Built by CI; not played.
