# Pangaea: what's left when the Overworld falls

Andy, 2026-12-27: "a failed incursion defense on an overworld, should have a battlworld like formation combined with all
previous destroyed worlds, and the overworld, nether and aether mixed into one pangaeea like overworld."

It follows `docs/Incursions-Plan.md`: this replaces "losing the Overworld is the world's ending we have". Reason only.

## Andy's picks (2026-12-27, from the Pangaea page)

| What | Pick | Andy's note |
|---|---|---|
| Where | It forms round you, in the same world | |
| Bases and towns | Come through whole, on their own ground (so do builds in the Aether and the Nether) | |
| Wild Overworld left | About a third | |
| Shape | One great continent in one ocean | "like old vanilla generation, unrealistically placing desert near tundra for example" |
| Pieces | About 800 blocks | |
| Seams | Torn ground that still meets | |
| When | At the end of the three days | |
| Film | Thrown into the dark, you watch from space | |
| Aether above, Nether below | Both gone: the joined land is all there is | |
| Who lives there | Each piece has a lord, and they raid each other | |
| Memory | Everybody remembers | |
| World rules | Felt as you cross | |
| Losing it too | It can't be struck again | "players can venture to a new galaxy for new incursions" |
| Way back | One long quest, once | "Oskar will die if he does it, and warns about it. multiple players or npcs must agree or be convinced to make it happen." |
| Name | Pangaea | |
| Nether | Open to the sky | "both in a pool of generated areas as everything was smashed together" (so under a roof, too) |
| Aether | Islands hung low | "both" (and down on the ground) |
| The world that fell | As it was in the sky | |
| If the Wroth fell | The lands still join, and the Wroth is a piece | "wroth npcs interacting with anyone else are noticably, off.. and thats before they inevitably start attacking or worse." |
| Moon, Rustfall, Glacia, Cinder, Verdant World | In, once lost | |
| Solmere | Its land, and a camp of Solmeri who got out | |

## How it's built

- **The plan** (`pangaea/PangaeaPlan`): which piece lies where, worked out from the seed alone. No game code in it.
- **The ground** (`PangaeaSource`, `PangaeaLand`): every piece is made by its own world's generator, into a chunk nobody sees,
  from somewhere far off in that world, and laid column by column. Near a seam or the shore each column is moved up or down to
  a common line, so two pieces meet without either knowing the other. The Overworld's pieces are pulled to hot and cold by
  turns.
- **The trial** (`Pangaea.TRIAL`, `/pangaea walk [world]`, `/pangaea here`, operators only): the land of every world, by
  itself, touching nothing. Look at this first.

- **The Maw's two** (Andy, 2026-12-28: "yes add both, as los perrito should now be part of the maw"; and the Lost Cities still
  spawn too): its ruins and Los Perrito, a piece each, side by side. Neither can be made by a generator, so a square 72 chunks
  wide of each is cut out of the Maw as it stands (`PangaeaCuts`, `PangaeaCut`, kept in the world's `jaymospowers/pangaea_maw`
  and `pangaea_perrito`) and laid from that, whole, but for a strip along the seams. The Maw can't be lost, so they go in with
  every joining once they're cut; on lands that joined without them they come down as the Far Shore's worlds do
  (`PangaeaLanding`). `World`'s order is in every joined land's sums: a new world goes last.

## In parts, each its own pull request

1. The land by itself, in the trial.
2. The land in the place of the Overworld, by an operator's command, in a world made for testing: what's kept (bases, beds,
   towns, seats), the old land put by whole on the disk so it can come back, and the command that brings it back.
3. The Aether above and the Nether below gone, portals with them, and each piece's own rules as you cross into it.
4. Lords and their raids, the fallen world's city and people, the Wroth next door, the Solmeri camp.
5. The joining as it happens in play: the three days' end, the film from space, waking, the map from space. This is the first
   part that can change a world anyone plays in, so it goes in last of these.
6. The talk of the joined land (`docs/Pangaea-Talk.md`).
7. The way back: Oskar's quest, the others who must agree, his death.
8. The new galaxy, below.

## Invented along the way, for Andy to change

- **Holds** ("each piece has a lord"): a hall, tents, a fire and a watch post near each piece's heart, seven to twelve people. Nether: Hornkin.
  Aether: Dawnborn. Glacia, Cinder, the Verdant World and Solmere: their own bloods.
- **Raids:** the nearest lord sends four to seven over the border every eight minutes or so while somebody's near. Kill the lord and the hold answers
  to them.
- **The Wroth next door** stop all at once to look at you, get ordinary talk slightly wrong, and turn on you after one and a half to four minutes
  near their hold. Their raids always take somebody home.
- **The Maw's pieces** have nobody on them and no lord, so Oskar needs no word from there.
- **The other way back** (Andy, 2026-12-28): the Gatekeeper, beaten in earnest, takes the land apart again and Oskar lives. Oskar says so himself if asked, and
  where the gate is. `docs/Incursions-Plan.md`, 10.
- **Oskar** wants a lord's word from every world in the land but the Wroth, and every player's who is on. A lord is moved by the truth, by duty or by
  hope, a different one each; five raiders put down on their wall is worth more than any of it. People with no world to go home to are taken
  in by the Farwatch.

## Two worlds, one Pangaea (Andy's picks, 2026-12-31)

All sixteen ideas of his "Two worlds, one Pangaea" list, the upward pull kept as it was, and the joined land a fifth heavier. What happens before the
landing is in `docs/Incursions-Plan.md`, 12.

- Built: the joining seen from space (client `WorldsBurst`): the worlds' blocks melt into one ball, its crust breaks and slides in bands under a cloud
  of rock that comes down again, and it cools block by block into the joined land. No new moon and no rings. Home is a fifth wider out there from then on
  (`SpaceFlight#homeRadius`); the land itself is as big as ever.
- Built: the weight (`PangaeaRules#weight`): a fifth more than each piece's own world weighs, in falls, throws and a Z Fighter's training too.

## The new galaxy

Andy picked it out on 2026-12-27: it's the Far Shore, and has a plan of its own, `docs/Far-Shore-Plan.md`.
