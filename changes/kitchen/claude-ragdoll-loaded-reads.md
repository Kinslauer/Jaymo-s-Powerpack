# Ragdolls read only loaded land

A body lying still no longer makes the server look up its chunk the slow way every tick while it checks for pistons, which took a large share of the server's time on a busy server. A body flung toward land that isn't loaded treats it as a wall instead of loading or generating it, so a body can't make the server wait on new land.
