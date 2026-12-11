# Joining a server on a different version says which mod to update
- A client whose Jaymo's Powers, Kingdoms or Kitchen version differs from the server's is turned away at join with
  Fabric's "Required mod versions are mismatched!" screen, listing each mismatched mod with your version and the
  server's (Local / Remote). Before, the join went through and the player was dropped moments later with
  "Connection Lost ... Failed to decode packet (fabric:attachment_sync_v1)" whenever synced data had changed
  between the two versions (Kitchen 0.8.46's get-up data vs a 0.8.44 server, 2026-12-11).
- fabric.mod.json `custom."fabric:mod_protocol_v1"`, `require_client: "=<version>"` (Fabric Mod Protocol API).
  Only the client is checked: a client with our mods can still join a server without them.
- Every release now needs the server and every player on the same jars (pbdr + the new zip).
- Built; join not tested in game.
