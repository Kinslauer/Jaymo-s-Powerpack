# Scouts who report back - patrols send word of camps, raids and great foes
- **Patrols keep watch** (Villager Legion pick c4, the idea only): your company's soldiers on a Patrol order (a group's
  standing order on the Companions page, walking the route the surveyor's rod marked, or a Patrol given on the spot) look
  about them every three or four seconds as they walk. Within 48 blocks and in their line of sight they spot a hostile
  camp (barbarian, bandit, smuggler, illager, goblin, orc or pirate; a camp within 24 blocks is noticed whatever stands
  between), raiders on the march, a war party of a realm at war with yours (or marching on your home), a horde of the
  dead, a great foe (the bosses that get a boss bar, a titan, the Wither, a Warden) and the guards of a realm at war with
  yours.
- **Word comes back**: on something new (the same camp, party or foe isn't news again for a day) the patrol blows a
  horn you hear from 160 blocks off, and if you're within 384 blocks in the same world one of them (a rider if the patrol
  has one, else whoever is nearest you) runs to you, says a line in a speech bubble, and your action bar says what and
  where ("Bandit camp, 140 blocks north-east"). Then they go back to their round. Nothing goes to chat.
- **Kept for you**: the last 12 sightings are kept for four in-game days (saved with the world). The Companions page
  shows "Word from the patrol" under the card: the newest few, how far which way from where you stand, how long ago. The
  town plan of your realm shows sightings inside its map as coloured diamonds, with when they were seen.
- Classes: `ScoutReports` (new), hooks in `Followers` (a runner isn't pulled back to the route), `Raids` and
  `ZombieHordes` (their lists, read only), `CompanionRoster`, `CompanionsScreen`, `TownPlanScreen`.
- Built; not played.
