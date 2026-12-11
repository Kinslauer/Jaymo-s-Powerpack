# place films: nearby places filmed together, smooth glide into your eyes
- **One film for places near each other**: new places waiting for their film whose boxes come within 30 blocks of each other (edge to edge, chained) now play as one film. The camera pulls out wide enough for all of them, drifts round the whole group, and every place in it counts as seen. The film runs 2 s longer for each extra place, up to 11 s (`PlaceIntros.GROUP_RANGE`, `GROUP_EXTRA_TICKS`, `GROUP_MAX_TICKS`).
- **Nothing in a row**: a new place within 30 blocks of one you had a film for in the last 10 minutes counts as seen quietly, with no film (`RECENT_TICKS`).
- **No lost places**: places now wait in a queue (oldest first). Before, only one place could wait, so a second one you walked into while the first was waiting never got a film.
- **Names**: a group film writes every named place (sent there by someone, or a tale's) on a line of its own, one after another.
- **Settle-in glide**: the mouse no longer turns you while the film flies (`FilmMouseMixin`, freed when you walk off), and your facing is set without a swing between ticks, so the glide back is no longer shaken side to side. The way back past your shoulder and into your eyes is one eased curve now, with no stop at the shoulder.
- Only place films are grouped; boss and lore films are unchanged. `/kingdom placeintro reset` lets you see the films again.
- Built and compiled; not played.
