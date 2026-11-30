# The space pod is the ship its icon shows
- **Space pod**: in the world it's now a ship to match its icon (Master484's CC0 Ship Collection), not Alex's Caves' submarine. It lies flat with its nose forward: a white hull, a blue two-step glass canopy over the cockpit, an engine pod with a yellow band on either side, a tail fin, a stern thruster and the beacon mast. Every piece still comes off and goes on in its own slot (`PodModel`, `tools/gen_pod.py`).
- The canopy tilts open on its hinge as someone climbs in or out. The pilot sits in the seat facing the bow, and a second seat sits beside them.
- The pod is now 2 by 2 blocks (was 3.5 high). The landing room check, the finishing sparks over the mast and the chute are lowered to match.
- The submarine renderer and its canopy (`PodSubmarine`, `PodCanopy`, `gen_pod_canopy.py`) are removed.
- Built; not played.
