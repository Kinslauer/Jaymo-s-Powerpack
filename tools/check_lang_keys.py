#!/usr/bin/env python3
"""Lang keys the Java names that no en_us line has: the game then shows the raw key (a paranoid king's round said
"temper.jaymoskingdoms.paranoid.line0" over his head, 2026-12-09: the four lines were never written).

    python3 tools/check_lang_keys.py            (exit 1 on any finding; run by the PR checks workflow)
    python3 tools/check_lang_keys.py --all      (also list the older gaps in tools/lang_keys_known.txt)

What it reads: every string in the three mods' Java that looks like one of our keys (<kind>.jaymos<mod>.<path>), with
the strings and values it is glued to by +. The lines are every lang/parts/*.json and lang/en_us.json of the three mods
(all are merged on the client, so a key may live in any of them).
- A key written out whole must have a line.
- A key glued from parts ("temper.jaymoskingdoms." + t.key() + ".line" + n) must match at least one line, each glued
  value standing for any text.
- FAMILIES below spell out the glued keys whose values are known (an enum's names, a nextInt(n) roll): every one of
  them must have a line. Add a row when you glue a key from an enum or a roll.

Older gaps found when this check came in are listed in tools/lang_keys_known.txt and don't fail it; take a key off that
list when you write its line. A key the check misreads (not a lang key at all) goes there too, with a word on why.
"""
import glob
import itertools
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MODS = {'jaymospowers': 'src', 'jaymoskingdoms': 'kingdoms/src', 'jaymoskitchen': 'kitchen/src'}
KNOWN = os.path.join(ROOT, 'tools', 'lang_keys_known.txt')


def enum_names(java, enum):
	"""The lower-case names of `enum` in `java` (repo path), as Temper.key() gives them."""
	src = open(os.path.join(ROOT, java), encoding='utf-8').read()
	body = re.search(r'enum\s+' + enum + r'\s*\{(.*?);', src, re.S).group(1)
	body = re.sub(r'/\*.*?\*/|//[^\n]*', '', body, flags=re.S)
	return [n.strip().lower() for n in body.split(',') if n.strip()]


TEMPERS = 'kingdoms/src/main/java/com/jaymoskingdoms/Tempers.java'
# (key with {0}, {1}... for the glued values, one list of values for each). Tempers.say: every temper whose round calls
# it (purist and noble tyrant speak their own lines), nextInt(4).
FAMILIES = [
	# GatekeeperCombinations.Combination
	('combination.jaymoskingdoms.gatekeeper.{0}', [['storm_lance', 'judgement', 'thunder_passage', 'dread_arrival', 'storm_field', 'lightning_bands', 'legion_volley', 'wrath_of_the_realm', 'sovereign_field', 'reckoning', 'conquest', 'hellstorm', 'siegebreaker', 'shatterpoint', 'iron_tempest', 'gravewell', 'missile_storm', 'ruin_beam', 'tyrants_grasp', 'total_dominion', 'event_horizon', 'thunderhead', 'life_thief', 'sonic_boom', 'shackled_storm', 'blink_strike', 'gatekeeper_wrath']]),
	# SkyTalk: what's said of the pace (nextInt(REMARKS = 2)) and of the Gatekeeper's death (nextInt(LINES = 3))
	('talk.jaymoskingdoms.sky.again.sooner.{0}', [['0', '1']]),
	('message.jaymospowers.heart_shard.dir.{0}', [['north', 'northeast', 'east', 'southeast', 'south', 'southwest', 'west', 'northwest']]),
	('talk.jaymoskingdoms.sky.gone.{0}.{1}', [['first', 'hood', 'why'], ['0', '1', '2']]),
	('talk.jaymoskingdoms.sky.q.still{0}', [['', '.i_say']]),
	('talk.jaymoskingdoms.sky.q.two{0}', [['', '.i_say']]),
	('talk.jaymoskingdoms.sky.two.{0}', [['0', '1', '2']]),
	('talk.jaymoskingdoms.sky.people.{0}.{1}', [['living', 'dead', 'stripped'], ['0', '1', '2']]),
	('entity.jaymospowers.falling_world.{0}.{1}', [['champion', 'wroth', 'tyrant', 'raider'], ['0', '1', '2', '3', '4', '5']]),
	('talk.jaymospowers.incursion.stripped.spotted.{0}', [['0', '1', '2']]),
	('talk.jaymoskingdoms.sky.q.last_one{0}', [['', '.i_say']]),
	('talk.jaymoskingdoms.sky.last_one.{0}', [['0', '1', '2']]),
	('talk.jaymoskingdoms.sky.again.done.{0}', [['0', '1']]),
	('talk.jaymoskingdoms.sky.j_sealed.{0}', [['0', '1', '2']]),
	# SkyCouncil & ForgottenAdviser (LINES = 3)
	('message.jaymoskingdoms.sky_council.called.{0}', [['0', '1', '2']]),
	('talk.jaymoskingdoms.sky_council.{0}.{1}', [['won', 'lost'], ['push', 'break']]),
	('talk.jaymoskingdoms.sky_council.confront.{0}.{1}', [['yields', 'refuses'], ['0', '1', '2']]),
	('talk.jaymoskingdoms.sky_council.heard.{0}.{1}', [['sitting', 'push', 'break'], ['0', '1', '2']]),
	('talk.jaymoskingdoms.sky_council.after_culprit.{0}', [['0', '1', '2']]),
	('talk.jaymoskingdoms.sky.q.{0}{1}', [['vote', 'who_broke'], ['', '.i_say']]),
	('menu.jaymoskingdoms.sky_council.{0}{1}', [['push', 'break', 'confront'], ['', '.i_say']]),
	('talk.jaymoskingdoms.forgotten.argued.{0}', [['push', 'break']]),
	('talk.jaymoskingdoms.forgotten.q.{0}{1}', [['court', 'adviser', 'clue', 'confront', 'restore'], ['', '.i_say']]),
	('talk.jaymoskingdoms.forgotten.opt.{0}{1}', [['press', 'give_back', 'bury'], ['', '.i_say']]),
	('talk.jaymoskingdoms.forgotten.{0}.{1}', [['court', 'clue', 'blank', 'caster.admits', 'caster.word', 'ruler.admits', 'ruler.admits_plain', 'restored', 'buried'], ['0', '1', '2']]),
	# SkyDoubles (LINES = 3, LIVES = 6) and Powers' Parley, whose champions the others are (the same)
	('talk.jaymoskingdoms.sky.double.{0}.{1}', [['asks', 'met', 'together', 'left', 'gone', 'killed'], ['0', '1', '2']]),
	('talk.jaymoskingdoms.sky.double.life.{0}{1}', [['0', '1', '2', '3', '4', '5'], ['', '.i_say']]),
	('talk.jaymoskingdoms.sky.double.offer{0}', [['', '.i_say']]),
	('talk.jaymospowers.parley.{0}.{1}', [['hail', 'first', 'known', 'together', 'leaving', 'busy', 'fights', 'struck', 'betrayed', 'goes', 'agreed.push', 'agreed.leave'], ['0', '1', '2']]),
	# Charge and Survivor (LINES = 3)
	('talk.jaymospowers.charge.{0}.{1}', [['comes', 'sets', 'asks', 'refused', 'agreed', 'sees', 'going', 'busy', 'struck', 'yields', 'called', 'gone', 'off'], ['0', '1', '2']]),
	('talk.jaymospowers.survivor.{0}.{1}', [['comes', 'asks', 'carried', 'forgives', 'refuses', 'draws', 'beaten', 'won', 'going', 'busy', 'others'], ['0', '1', '2']]),
	('talk.jaymospowers.parley.life.{0}', [['0', '1', '2', '3', '4', '5']]),
	('dialogue.chat.jaymoskingdoms.zfighter_opening.falling_champion.{0}', [['0', '1', '2']]),
	('zfighter.jaymoskingdoms.{0}.falling_champion', [['part', 'bearing']]),
	# PlayerStory.wordings: each Kind's lines for who was there, who heard it with your name and who heard it without (3 each)
	('story.jaymoskingdoms.told.{0}.{1}.{2}', [['raid', 'siege', 'rescue', 'escape', 'rescuer', 'outlaw', 'broke_out', 'ate_dead', 'pit', 'aim', 'truth_told'], ['there', 'heard', 'far'], ['0', '1', '2']]),
	('story.jaymoskingdoms.told.aim_broken.{0}.{1}', [['heard', 'far'], ['0', '1', '2']]),
	# RopeMarks: what's said of the marks by tone, and what raiders have against you (LINES = 3)
	('story.jaymoskingdoms.marks.{0}.{1}', [['kind', 'hard', 'plain', 'child'], ['0', '1', '2']]),
	('story.jaymoskingdoms.marks.{0}', [['wrists', 'ankle']]),
	('story.jaymoskingdoms.foe.{0}.{1}', [['camp', 'raid', 'rescue'], ['0', '1', '2']]),
	# WoreTheRope: others who were held, and guards who ask (LINES = 3); CallForHelp.march and Mourners' one a camp took
	('story.jaymoskingdoms.fellow.{0}.{1}', [['bed', 'word'], ['0', '1', '2']]),
	('story.jaymoskingdoms.guard.{0}.{1}', [['ask', 'told', 'kept'], ['0', '1', '2']]),
	('story.jaymoskingdoms.guard.{0}', [['tell', 'keep']]),
	('speech.jaymoskingdoms.rescue.{0}.{1}', [['march', 'march.won'], ['0', '1']]),
	('talk.jaymoskingdoms.camp_march.{0}.{1}', [['won', 'won.reply', 'lost', 'lost.reply'], ['0', '1']]),
	('mourners.jaymoskingdoms.taken.{0}.{1}', [['shock', 'yes', 'hold', 'no', 'stare'], ['0', '1', '2']]),
	('mourners.jaymoskingdoms.{0}', [['ask', 'taken.ask']]),
	# OwnWord: what a player tells of themselves (LINES = 3); RopeMarks' covered marks
	('story.jaymoskingdoms.own.true.{0}', [['city', 'banished', 'cave', 'shipwreck', 'sworn', 'village', 'monolith', 'wild', 'skyfall', 'timelost', 'burned', 'snowed', 'captive', 'whalers', 'unarmed', 'chained', 'rock_bottom', 'sentenced', 'evicted', 'hideout', 'cast_out', 'greenskin', 'heirloom', 'trader', 'pup', 'nobodies', 'lab', 'android', 'moon_cursed', 'bitten', 'moon', 'verdant', 'rustfall', 'maw', 'demon', 'afterlife', 'haven', 'honor_squire', 'patrol', 'other']]),
	('story.jaymoskingdoms.own.{0}', [['none', 'fisherfolk', 'merchants', 'farmers', 'pilgrims']]),
	('story.jaymoskingdoms.own.as.{0}', [['fisherfolk', 'merchants', 'farmers', 'pilgrims']]),
	('story.jaymoskingdoms.own.reply.{0}.{1}', [['hurt', 'dark', 'dark_hard', 'story', 'none', 'made_up'], ['0', '1', '2']]),
	('story.jaymoskingdoms.own.heard.{0}.{1}', [['hurt', 'dark', 'story', 'made_up'], ['0', '1', '2']]),
	('story.jaymoskingdoms.own.caught.{0}.{1}', [['two', 'one', 'knew', 'why'], ['0', '1', '2']]),
	('story.jaymoskingdoms.own.{0}.{1}', [['go_on', 'table'], ['0', '1', '2']]),
	('story.jaymoskingdoms.own.price.{0}.{1}', [['ask', 'paid', 'refused'], ['0', '1', '2']]),
	('story.jaymoskingdoms.own.price.{0}', [['pay', 'refuse']]),
	('story.jaymoskingdoms.marks.covered.{0}.{1}', [['wrists', 'ankle'], ['0', '1', '2']]),
	# PlayerStory: every start's word (START_LINES = 2), aims with a line of their own, two of you (TWO_LINES = 3); RaisedHands (LINES = 2)
	('story.jaymoskingdoms.told.start.{0}.{1}.{2}', [['city', 'banished', 'cave', 'shipwreck', 'sworn', 'village', 'monolith', 'wild', 'skyfall', 'timelost', 'burned', 'snowed', 'captive', 'whalers', 'unarmed', 'chained', 'rock_bottom', 'sentenced', 'evicted', 'hideout', 'cast_out', 'greenskin', 'heirloom', 'trader', 'pup', 'nobodies', 'lab', 'android', 'moon_cursed', 'bitten', 'monsterborn', 'haven', 'honor_squire', 'patrol', 'other'], ['heard', 'far'], ['0', '1']]),
	('story.jaymoskingdoms.told.aim.own.{0}', [['city', 'village', 'sworn', 'banished', 'wild', 'cave', 'shipwreck', 'monolith', 'skyfall', 'timelost', 'burned', 'snowed', 'whalers', 'unarmed', 'rock_bottom', 'sentenced', 'evicted', 'hideout', 'cast_out', 'heirloom', 'trader', 'pup', 'nobodies', 'moon', 'verdant', 'rustfall', 'maw', 'demon', 'afterlife', 'lab', 'android', 'moon_cursed', 'bitten', 'greenskin', 'monsterborn', 'honor_squire', 'patrol']]),
	('story.jaymoskingdoms.told.two.{0}.{1}', [['apart', 'both', 'ropes'], ['0', '1', '2']]),
	('story.jaymoskingdoms.raised.{0}.{1}', [['farmers', 'smiths', 'fisherfolk', 'hunters', 'merchants', 'soldiers', 'healers', 'wizard', 'outlaws', 'nobles', 'acrobats', 'wolves', 'chieftain', 'master'], ['0', '1']]),
	('story.jaymoskingdoms.echo.{0}.{1}', [['rescuer', 'siege', 'raid', 'aim', 'rescue', 'escape', 'broke_out', 'pit', 'outlaw', 'start'], ['0', '1']]),
	# SolmeriKin.remark (GOLD_LINES = 4), SolmereConquests.kin; Powers' SolmereReturn: what the Solmeri say to one of their own
	('story.jaymoskingdoms.gold.{0}.{1}', [['plain', 'half'], ['0', '1', '2', '3']]),
	('story.jaymoskingdoms.raid_kin.ask.{0}', [['0', '1']]),
	('story.jaymoskingdoms.raid_kin.{0}', [['aside', 'with', 'against', 'aside.reply', 'with.reply', 'against.reply', 'share']]),
	('talk.jaymospowers.solmeri.kin.{0}', [['child.0', 'child.1', 'child.2', 'child.3', 'ruler.0', 'ruler.1', 'ruler.2', 'city.0', 'city.1', 'city.2', 'city.3',
		'city.4', 'warrior.0', 'warrior.1', 'warrior.2', 'stayed.0', 'stayed.1', 'stayed.2', 'ours.0', 'ours.1', 'ours.2', 'not_ours.0', 'not_ours.1', 'not_ours.2']]),
	('talk.jaymospowers.solmeri.kin.raised.{0}.{1}', [['farmers', 'smiths', 'soldiers', 'foundling', 'carrier', 'sleeves'], ['0', '1']]),
	('talk.jaymospowers.solmeri.home.{0}', [['first.0', 'first.1', 'first.2', 'city', 'islandborn', 'stayedblood', 'street.0', 'street.1', 'street.2', 'street.3']]),
	('talk.jaymospowers.solmeri.family.{0}', [['today.0', 'today.1', 'yes', 'unsure', 'no', 'say.yes', 'say.unsure', 'say.no']]),
	# TreeLocks.remark: every Fumble, nextInt(REMARK_LINES = 4); your past, nextInt(PAST_LINES = 2)
	('talk.jaymoskingdoms.tree_lock.fumble.{0}.{1}', [['leap', 'swim', 'glide', 'shield', 'fists', 'blade', 'cry', 'carry', 'lock', 'spell', 'forbidden',
		'sit', 'horse', 'night', 'forge', 'smelt', 'brew', 'saw', 'fish', 'alchemy', 'mill', 'gems', 'whale', 'rig'], ['0', '1', '2', '3']]),
	('talk.jaymoskingdoms.tree_lock.past.{0}.{1}', [['camp', 'cells', 'soldiers', 'hunters', 'fisherfolk', 'outlaws', 'wizard', 'nobles', 'smiths',
		'farmers', 'healers', 'merchants'], ['0', '1']]),
	# Strikes (Andy's destruction picks): a named meteor's gossip, nextInt(METEOR_BY_LINES = 4); a strike's memory, nextInt(LINES = 2),
	# named or not; an emigrant's fear, nextInt(FAREWELL_LINES = 3) and nextInt(STORY_LINES = 2)
	# PassingLines: the stock gossip that's so just now, what a child or a guard at dusk says to someone they've heard of; Stench: the smell of work
	('talk.jaymoskingdoms.gossip.{0}', [[k + m for k in ('king', 'queen', 'goblins', 'smith', 'raiders', 'raiders_you', 'bread', 'eggs', 'necromancer', 'caravan',
		'dragon', 'dragon_dead', 'nothing.0', 'nothing.1', 'nothing.2') for m in ('', '.more')]]),
	('talk.jaymoskingdoms.child.{0}', [['wall', 'wall.more', 'sworn', 'sworn.more']]),
	('quips.jaymoskingdoms.{0}.0', [['hold_known', 'goblin_raised', 'fly_again', 'tower_child', 'mage_known', 'nobody_saw']]),
	('speech.jaymoskingdoms.stench.work.{0}.{1}', [['fish', 'butcher', 'forge'], ['0', '1']]),
	# ClanPatrols.shout: what, the clan (BlossomClans.Clan.key), nextInt(LINES = 3)
	('speech.jaymoskingdoms.clan_patrol.{0}.{1}.{2}', [['meet', 'ambush'], ['akane', 'sumi'], ['0', '1', '2']]),
	# RoadRonin (offer and say, nextInt(LINES = 3)) and Highwaymen.AMBUSH (nextInt(LINES = 3)); RoadWord.who: their band kinds
	('speech.jaymoskingdoms.ronin.{0}.{1}', [['duel', 'work', 'won', 'lost', 'draw', 'leave', 'not_now'], ['0', '1', '2']]),
	('speech.jaymoskingdoms.highwaymen.spring.{0}', [['0', '1', '2']]),
	('word.jaymoskingdoms.who.{0}', [['ronin', 'ronin.of', 'highwaymen', 'highwaymen.of']]),
	# GuardianMonks: a click (nextInt(LINES * 2 = 6)), a warning and a thief (nextInt(LINES = 3))
	('talk.jaymoskingdoms.guardian_monk.{0}', [['0', '1', '2', '3', '4', '5']]),
	('speech.jaymoskingdoms.guardian_monk.{0}.{1}', [['warn', 'robber'], ['0', '1', '2']]),
	('talk.jaymoskingdoms.gossip.odd.meteor_by.{0}', [['0', '1', '2', '3']]),
	# DeadEaters: the cries (nextInt(CRIES = 6)), a beast's (SICKENED = 4), refusals (REFUSALS = 4); Suspicion.gossip (LINES = 8)
	('speech.jaymoskingdoms.dead_eater.cry.{0}.{1}', [['drink', 'eat'], ['0', '1', '2', '3', '4', '5']]),
	('speech.jaymoskingdoms.dead_eater.{0}.{1}', [['beast', 'refuse'], ['0', '1', '2', '3']]),
	('talk.jaymoskingdoms.gossip.suspect.fiend.{0}', [['0', '1', '2', '3', '4', '5', '6', '7']]),
	('recall.jaymoskingdoms.ate_dead.{0}', [['0', '1', '2']]),
	('recall.jaymoskingdoms.{0}.ate_dead.{1}', [['heard', 'about'], ['0', '1']]),
	('message.jaymoskingdoms.theft.cry.desecration.{0}', [['0', '1']]),
	('memory.jaymoskingdoms.strike.{0}', [['0', '1', 'by.0', 'by.1']]),
	('emigrant.jaymoskingdoms.farewell.fear.{0}', [['0', '1', '2']]),
	('emigrant.jaymoskingdoms.story.fear.{0}', [['0', '1']]),
	('message.jaymoskingdoms.theft.cry.wrecking.{0}', [['0', '1']]),
	('temper.jaymoskingdoms.{0}.line{1}', [[t for t in enum_names(TEMPERS, 'Temper') if t not in ('purist', 'noble_tyrant')],
		['0', '1', '2', '3']]),
	('temper.jaymoskingdoms.purist.line{0}', [['0', '1', '2', '3']]),
	('temper.jaymoskingdoms.purist.kin{0}', [['0', '1', '2', '3']]),
	# Tales.takenOn and Offers: SharedHistory.toneNoGreed (soft, plain, hard), nextInt(3)
	('tale.jaymoskingdoms.taken_on.{0}.{1}', [['soft', 'plain', 'hard'], ['0', '1', '2']]),
	('offer.jaymoskingdoms.{0}.{1}.{2}', [['food.declined', 'hungry'], ['soft', 'plain', 'hard'], ['0', '1', '2']]),
	('offer.jaymoskingdoms.food.{0}.{1}', [['given', 'table', 'gone'], ['0', '1', '2']]),
	# SharedHistory.thanked for a faint waking: every Tone, nextInt(LINES = 2); Recollections remarks, nextInt(REMARKS = 3)
	('history.jaymoskingdoms.thank.{0}.{1}.{2}', [['woke_you', 'fed_you'], ['soft', 'plain', 'hard', 'greedy'], ['0', '1']]),
	('recall.jaymoskingdoms.{0}.{1}', [['woke_you', 'fed_you'], ['0', '1', '2']]),
	# (BubbleTalk: the downed answers, a cut-off speech, a plain opening)
	('downed.jaymoskingdoms.{0}.{1}', [['help_me.tending', 'help_me.no', 'manage', 'leave_me.go', 'leave_me.ok', 'watch_out.fight',
		'watch_out.run', 'watch_out.none'], ['0', '1', '2']]),
	('cut_in.jaymoskingdoms.{0}.{1}.{2}', [['cut', 'left'], ['proud', 'hotheaded'], ['0', '1', '2']]),
	('talk_open.jaymoskingdoms.matter.{0}', [['0', '1', '2', '3']]),
	# WalledTowns: a player realm's wall tiers (Kind.REALM), and the steward's walling switch (Landlord)
	('camp.jaymoskingdoms.tier.realm.{0}', [['1', '2', '3', '4']]),
	('message.jaymoskingdoms.town.realm.{0}', [['2', '3', '4']]),
	('realm_walls.jaymoskingdoms.{0}.{1}', [['menu', 'words'], ['on', 'off']]),
	('hail.jaymoskingdoms.you.{0}.{1}', [['thank_help', 'help_me', 'manage', 'watch_out', 'leave_me'], ['0', '1', '2', '3']]),
	# Directions/HomeWay: Your Home on Ask the Way, nextInt(LINES = 3)
	('directions.jaymoskingdoms.home.{0}.{1}', [['point', 'close', 'guide', 'arrive', 'rest', 'chat', 'walk.on', 'walk.far', 'walk.never',
		'away', 'away.house', 'lost', 'gone', 'none', 'ask_local', 'local.knows', 'local.unknown', 'learned', 'learned.none', 'recognise'],
		['0', '1', '2']]),
	('talk.jaymoskingdoms.captive.ask.{0}.lost', [['folk', 'guard', 'kin', 'royal']]),
	# CaptorTalk: captive questions and the guards' and sellswords' replies.
	('hail.jaymoskingdoms.act.{0}', [['ask_rules', 'ask_gear']]),
	('hail.jaymoskingdoms.you.{0}.{1}', [['ask_rules', 'ask_gear'], ['0', '1', '2', '3']]),
	# SharedPot: the cook's and the sitters' lines, nextInt(LINES = 4)
	('sharedpot.jaymoskingdoms.{0}.{1}', [['start', 'ready', 'thanks', 'smell', 'ask', 'answer'], ['0', '1', '2', '3']]),
	# RecruitingHalls: the recruiter's hail, the offer's words (nextInt(LINES = 3)) and what the recruiter says
	('hail.jaymoskingdoms.act.{0}', [['recruit_squad']]),
	('hail.jaymoskingdoms.you.{0}.{1}', [['recruit_squad'], ['0', '1', '2', '3']]),
	('recruit.jaymoskingdoms.words.{0}', [['0', '1', '2']]),
	('speech.jaymoskingdoms.recruiter.{0}.{1}', [['refuse', 'hired', 'bye', 'no_hall'], ['0', '1', '2']]),
	('message.jaymoskingdoms.recruiting.{0}', [['standing', 'war']]),
	# ScoutReports: a runner's line for each kind of news (category), nextInt(LINES = 3); each kind of sighting (campKind and the rest)
	# PlagueDoctors.say: each thing the plague doctor says, nextInt(LINES = 3)
	('speech.jaymoskingdoms.plague_doctor.{0}.{1}', [['arrive', 'cure', 'burn', 'idle', 'leave'], ['0', '1', '2']]),
	('speech.jaymoskingdoms.scout_reports.{0}.{1}', [['camp', 'raid', 'war_party', 'horde', 'boss', 'soldiers'], ['0', '1', '2']]),
	('menu.jaymoskingdoms.scout_reports.kind.{0}', [['camp', 'camp_barbarian', 'camp_bandit', 'camp_smuggler', 'camp_illager', 'camp_goblin',
		'camp_orc', 'camp_pirate', 'raid', 'war_party', 'horde', 'boss', 'soldiers']]),
	('speech.jaymoskingdoms.captor.{0}.{1}', [['guard', 'sellsword', 'ask_rules', 'ask_gear', 'bow.ask_rules', 'bow.ask_gear'], ['0', '1', '2']]),
	# CutTalks: back/later lines per voice (CutTalks.voice) and Cause, nextInt(2); asking after you; what it was
	('cut_talk.jaymoskingdoms.{0}.{1}.{2}.{3}', [['back', 'later'], ['warm', 'cold', 'guard'],
		enum_names('kingdoms/src/main/java/com/jaymoskingdoms/CutTalks.java', 'Cause'), ['0', '1']]),
	('cut_talk.jaymoskingdoms.you_ok.{0}.{1}', [['warm', 'cold', 'guard'], ['0', '1']]),
	('cut_talk.jaymoskingdoms.something.{0}', [enum_names('kingdoms/src/main/java/com/jaymoskingdoms/CutTalks.java', 'Cause')]),
	# Unlit: their lines (say: kind, nextInt(n)), the Hierophant's learned harms (CaptainWays.Cause), ranks, stolen notes
	('speech.jaymoskingdoms.unlit.idle.{0}', [['0', '1', '2', '3', '4', '5']]),
	('speech.jaymoskingdoms.unlit.rite.{0}', [['0', '1', '2', '3', '4']]),
	('speech.jaymoskingdoms.unlit.spot.{0}', [['0', '1', '2', '3']]),
	('speech.jaymoskingdoms.unlit.{0}.{1}', [['take', 'pass'], ['0', '1', '2']]),
	('speech.jaymoskingdoms.unlit.learned.{0}', [['fire', 'shot', 'blunt', 'blade', 'magic', 'beast']]),
	# FightToSafety.say: nextInt(LINES = 4)
	('speech.jaymoskingdoms.fight_free.{0}', [['0', '1', '2', '3']]),
	('identity.jaymoskingdoms.unlit.{0}', [['acolyte', 'bonereader', 'gravewright', 'deacon', 'hierophant']]),
	('book.jaymoskingdoms.unlit_notes.{0}.{1}', [['0', '1', '2'], ['0', '1']]),
	# SickShunning: turned away from a talk or a trade, and stepping back (nextInt(TALK_LINES / TRADE_LINES / BACK_LINES))
	('sick_shunning.jaymoskingdoms.talk.{0}', [['0', '1', '2', '3', '4']]),
	('sick_shunning.jaymoskingdoms.trade.{0}', [['0', '1', '2', '3']]),
	('sick_shunning.jaymoskingdoms.back.{0}', [['0', '1', '2', '3']]),
	# RoadParleys, Manhunters, TavernLife, Frontierfolk, OutpostRule: frontier road & town encounters (LINES = 3)
	('parley.jaymoskingdoms.highway.{0}.{1}', [['open', 'paid', 'backed_down', 'attack'], ['0', '1', '2']]),
	('parley.jaymoskingdoms.starving.{0}.{1}', [['open', 'fed'], ['0', '1', '2']]),
	('parley.jaymoskingdoms.gate.{0}.{1}', [['body', 'mask', 'pack', 'steel', 'bounty_pass', 'body_barred', 'clean', 'seized',
		'bribed', 'bribe_refused', 'shove'], ['0', '1', '2']]),
	('parley.jaymoskingdoms.gate.opt.comply.{0}', [['body', 'mask', 'pack', 'steel']]),
	('parley.jaymoskingdoms.patrol.{0}.{1}', [['limbs', 'blood', 'sorcery', 'vouched_by', 'cleared', 'creed_ok', 'arrest'], ['0', '1', '2']]),
	('manhunt.jaymoskingdoms.bounty.{0}.{1}', [['open', 'yielded', 'bought', 'attack', 'lifted'], ['0', '1', '2']]),
	('manhunt.jaymoskingdoms.catcher.{0}.{1}', [['claim', 'march_self', 'march_ally', 'released', 'slipped', 'caught_cut'], ['0', '1', '2']]),
	('tavern.jaymoskingdoms.spec.{0}.story.{1}', [['veteran', 'surgeon', 'scout', 'apprentice'], ['0', '1']]),
	('tavern.jaymoskingdoms.spec.{0}.joined', [['veteran', 'surgeon', 'scout', 'apprentice']]),
	('tavern.jaymoskingdoms.heckle.{0}.{1}', [['limb', 'blood', 'stranger', 'round_toast', 'rumour', 'shut_down'], ['0', '1', '2']]),
	('tavern.jaymoskingdoms.brawl.{0}.{1}', [['start', 'foul', 'won', 'lost'], ['0', '1', '2']]),
	('tavern.jaymoskingdoms.merc.{0}.{1}', [['open', 'signed.escort', 'signed.home', 'expired'], ['0', '1', '2']]),
	('banter.jaymoskingdoms.react.{0}.{1}', [['wounded', 'threat', 'camp_border', 'purist_land', 'weather_night', 'hungry'], ['0', '1', '2']]),
	('banter.jaymoskingdoms.pair.{0}.{1}', [['lead', 'reply'], ['0', '1', '2']]),
	('frontier.jaymoskingdoms.triage.{0}.{1}', [['coming', 'revived', 'thank_now', 'thank_later'], ['0', '1', '2']]),
	('frontier.jaymoskingdoms.shop.{0}.{1}', [['closing', 'closed_shut', 'barred', 'forgiven', 'haggle_won', 'haggle_lost',
		'haggle_fair', 'haggle_done'], ['0', '1', '2']]),
	('frontier.jaymoskingdoms.envoy.{0}.{1}', [['tax.open', 'tax.paid', 'tax.waived', 'tax.warn', 'tax.enforce',
		'faith.open', 'faith.blessed', 'faith.cursed', 'faith.seize',
		'tribute.open', 'tribute.paid', 'tribute.war'], ['0', '1', '2']]),
	('outpost.jaymoskingdoms.{0}.shout.{1}', [['counter', 'splinter'], ['0', '1', '2']]),
	('work_orders.jaymoskingdoms.task.{0}', [['crops', 'haul', 'cook', 'mend', 'watch']]),
	# Foes: what a foe says (nextInt(LINES = 3)), by grudge step where it's glued; bynames; the challenge letter's three lines
	('foe.jaymoskingdoms.{0}.{1}', [['start.1', 'start.2', 'start.3', 'confront.1', 'confront.2', 'confront.3', 'drawn', 'back_off',
		'unmoved', 'stare', 'guard', 'finish', 'desert', 'desert.with', 'challenge.1', 'challenge.2', 'challenge.3'], ['0', '1', '2']]),
	('foe.jaymoskingdoms.nick.{0}', [['thrice_fled', 'twice_fled', 'tight_lipped', 'lame', 'bereft', 'forsworn', 'unforgiving',
		'downed_you', 'downed_you.at']]),
	('foe.jaymoskingdoms.nick.temper.{0}', [['kindhearted', 'cheerful', 'devout', 'dutiful', 'brave', 'proud', 'greedy', 'suspicious', 'timid',
		'hotheaded', 'spiteful', 'gloomy']]),
	('crier.jaymoskingdoms.town.{0}.{1}', [['challenge', 'burial'], ['0', '1', '2']]),
	('journal.jaymoskingdoms.people.returns.{0}', [['1', '2', '3']]),
	# Foes, Funerals, Truces, Questioning, FoeLetters: the dealings they write on the People page
	('journal.jaymoskingdoms.people.did.{0}', [['downed', 'hogtied', 'pet_hurt', 'pet_killed', 'home_robbed', 'jailed', 'broke_truce',
		'defiled', 'friend_hurt', 'friend_killed', 'unmasked', 'greeted', 'defused', 'respects', 'paid', 'escaped', 'backed_off',
		'heard_death', 'truce', 'watched', 'owes_you', 'heard_of', 'purse_taken', 'deserted', 'wrote_peace', 'wrote_threat',
		'wrote_coin', 'joined', 'saw_forsworn', 'buried']]),
	# Truces and Funerals (nextInt(LINES = 3)), the three hail acts, FoeHabits
	('truce.jaymoskingdoms.{0}.{1}', [['no', 'yes', 'join'], ['0', '1', '2']]),
	('funeral.jaymoskingdoms.{0}.{1}', [['grief', 'thanks', 'killer_came'], ['0', '1', '2']]),
	('funeral.jaymoskingdoms.ask.{0}', [['killer', 'today', 'tomorrow', 'days']]),
	('hail.jaymoskingdoms.act.{0}', [['offer_truce', 'ask_burial', 'ask_join']]),
	('hail.jaymoskingdoms.you.{0}.{1}', [['offer_truce', 'ask_burial', 'ask_join'], ['0', '1', '2', '3']]),
	('habit.jaymoskingdoms.{0}', [['tavern', 'road', 'kin', 'haunt', 'every.2', 'every.3', 'every.4', 'gossip.0', 'gossip.1', 'gossip.2']]),
	# SideWars: a war's goal (0 to 2) in its start and its win; Missed: the kinds PeopleLedger.news is given; FoeLetters
	('news.jaymoskingdoms.sidewar.{0}', [['start.0', 'start.1', 'start.2', 'won.0', 'won.1', 'won.2', 'broke.0', 'peace', 'burnt']]),
	('side.jaymoskingdoms.{0}', [['hollow', 'unlit']]),
	('missed.jaymoskingdoms.{0}', [['died', 'rose', 'rival', 'deserted', 'sacked', 'tell.0', 'tell.1', 'tell.2']]),
	('letter.jaymoskingdoms.foe.{0}.{1}', [['coin.proud', 'coin.settled', 'coin.some', 'threat.cowed', 'threat.angered', 'peace.refused',
		'peace.taken'], ['0', '1']]),
	# Questioning: the answers added with fear and the side's keeps (nextInt(LINES = 3)), and their menu lines
	('dialogue.chat.jaymoskingdoms.question.{0}.{1}', [['enough', 'purse', 'debt', 'kin.none', 'kin.some', 'why.coin', 'why.fear',
		'why.oath', 'why.glory', 'why.grudge', 'why.born', 'keeps.unknown', 'keeps.coin', 'keeps.stores', 'habit.none', 'habit.lie',
		'habit.told', 'kinhabit.none', 'trap'], ['0', '1', '2']]),
	('{0}.jaymoskingdoms_q_{1}', [['dialogue.main', 'talkwheel.jaymoskingdoms'], ['habit', 'kinhabit', 'coin', 'stores', 'kin', 'why', 'purse', 'debt']]),
	('journal.jaymoskingdoms.people.mood.{0}', [['fond', 'easy', 'wary', 'resentful', 'vengeful', 'murderous']]),
]

# <kind>.jaymos<mod>.<path>; not com.jaymos<mod>.<class> (a class name) nor a bare jaymos<mod>.<name> (a tag or data key)
KEY = re.compile(r'^(?!com\.)[a-z_]+\.jaymos(?:powers|kingdoms|kitchen)\.')
STRING = re.compile(r'"((?:[^"\\\n]|\\.)*)"')


def lang_keys():
	keys = set()
	for root in MODS.values():
		for p in glob.glob(os.path.join(ROOT, root, '**', 'lang', '**', '*.json'), recursive=True):
			if os.path.basename(p) != 'en_us.json' and os.sep + 'parts' + os.sep not in p:
				continue
			try:
				keys |= set(json.load(open(p, encoding='utf-8')))
			except ValueError:
				pass  # check_data_refs.py reports JSON that doesn't parse
	return keys


def operand_end(src, i):
	"""Where the operand starting at src[i] ends: the next + , ) ; : ? at depth 0 (outside strings)."""
	depth = 0
	while i < len(src):
		c = src[i]
		if c == '"':
			m = STRING.match(src, i)
			i = m.end() if m else i + 1
			continue
		if c in '([{':
			depth += 1
		elif c in ')]}':
			if depth == 0:
				return i
			depth -= 1
		elif depth == 0 and c in '+,;?:':
			return i
		i += 1
	return i


def chains(src):
	"""(pattern pieces, line) for each + chain holding one of our key strings: str pieces are literal, None is a value."""
	out = []
	pos = 0
	while True:
		m = STRING.search(src, pos)
		if not m:
			return out
		pos = m.end()
		if not KEY.match(m.group(1)):
			continue
		before = src[:m.start()].rstrip()
		pieces = [None] if before.endswith('+') and not before.endswith('++') else []
		pieces.append(m.group(1))
		i = m.end()
		while True:
			j = i
			while j < len(src) and src[j] in ' \t\r\n':
				j += 1
			if j >= len(src) or src[j] != '+' or src[j:j + 2] in ('++', '+='):
				break
			j += 1
			while j < len(src) and src[j] in ' \t\r\n':
				j += 1
			s = STRING.match(src, j)
			if s:
				pieces.append(s.group(1))
				i = s.end()
				continue
			end = operand_end(src, j)
			pieces.append(None)
			i = end
		pos = max(pos, i)
		out.append((pieces, src.count('\n', 0, m.start()) + 1))


def main():
	keys = lang_keys()
	known = set()
	if os.path.exists(KNOWN):
		for line in open(KNOWN, encoding='utf-8'):
			line = line.split('#', 1)[0].strip()
			if line:
				known.add(line)
	show_all = '--all' in sys.argv
	problems, old = [], []

	def report(key, where):
		(old if key in known else problems).append(f'{where}: {key}')

	for root in MODS.values():
		for p in sorted(glob.glob(os.path.join(ROOT, root, '**', '*.java'), recursive=True)):
			src = open(p, encoding='utf-8', errors='ignore').read()
			rel = os.path.relpath(p, ROOT)
			for pieces, line in chains(src):
				shown = ''.join('*' if x is None else x for x in pieces)
				if None not in pieces:
					if shown in keys:
						continue
					if shown.endswith('.') or shown.endswith('_'):
						continue  # a prefix handed on to be finished elsewhere
				# whole, or the stem a helper finishes (.0, _a, .<more>); one ending in . is only ever a stem. Dialects.tr
				# says a line in the speaker's dialect: dialect.jaymoskingdoms.<brood>.<key>
				tail = '' if shown.endswith('.') else r'(?:$|[._0-9])'
				body = ''.join('.+' if x is None else re.escape(x) for x in pieces) + tail
				rx = re.compile(r'(?:dialect\.jaymoskingdoms\.[a-z_]+\.)?' + body)
				if not any(rx.match(k) for k in keys):
					report(shown, f'{rel}:{line}')
	for pattern, values in FAMILIES:
		for combo in itertools.product(*values):
			key = pattern.format(*combo)
			if key not in keys:
				report(key, 'tools/check_lang_keys.py FAMILIES')

	if show_all and old:
		print(f'{len(old)} older gap(s) listed in tools/lang_keys_known.txt:')
		print('\n'.join('  ' + o for o in old))
	if problems:
		print(f'{len(problems)} lang key(s) with no en_us line (the game would show the raw key):')
		print('\n'.join('  ' + p for p in problems))
		print('Write the line in the mod\'s lang/parts/*.json (or list a misread string in tools/lang_keys_known.txt).')
		return 1
	print(f'lang keys: all found ({len(keys)} lines; {len(old)} older gaps listed in tools/lang_keys_known.txt)')
	return 0


if __name__ == '__main__':
	sys.exit(main())
