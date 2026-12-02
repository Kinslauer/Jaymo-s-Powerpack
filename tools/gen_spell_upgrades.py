#!/usr/bin/env python3
"""Class-tree spell upgrades (Andy's Skill Tree picks, 2026-12-02; vault Picklists, page "skill-tree-picks").

Writes, from the tables below:
  kingdoms/src/main/resources/data/jaymoskingdoms/spell/up_*.json   our Spell Engine passives and modifiers
  kingdoms/src/main/java/com/jaymoskingdoms/trees/SpellUpgradeNodes.java   where each sits on its class tree
  kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/spell-upgrades.json   names and what they do

Every upgrade is our own Spell Engine data (Spell Engine is GPL and shipped): the mod the ideas came from (Skill Tree,
All Rights Reserved) is not copied, only its ideas. Run it from the repository root, then build Kingdoms.

Layout (M1, M2 on the page): each spell gets a row of three below the class's own nodes, its "Improved" node in the
middle (needs the spell) and its two upgrades either side (need the Improved node, and shut each other). Each tier of
passives is a pair on a row of its own, one or the other.
"""
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SPELL_DIR = os.path.join(ROOT, 'kingdoms/src/main/resources/data/jaymoskingdoms/spell')
JAVA = os.path.join(ROOT, 'kingdoms/src/main/java/com/jaymoskingdoms/trees/SpellUpgradeNodes.java')
LANG = os.path.join(ROOT, 'kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/spell-upgrades.json')
NS = 'jaymoskingdoms'

SCHOOLS = {'arcane': 'spell_power:arcane', 'fire': 'spell_power:fire', 'frost': 'spell_power:frost',
           'healing': 'spell_power:healing', 'melee': 'spell_power:physical_melee', 'ranged': 'spell_power:physical_ranged'}
COLOURS = {'arcane': 0xFF66FFFF, 'fire': 0xFF8A33FF, 'frost': 0x99D6FFFF, 'healing': 0xFFF2A6FF}

# ---- spell JSON pieces ---------------------------------------------------------------------------------------------


def base(school, kind, **rest):
    out = {'school': SCHOOLS[school], 'range': rest.pop('range', 0.0), 'tier': 1, 'type': kind}
    out.update(rest)
    return out


def mod(school, pattern, **fields):
    """A MODIFIER on {pattern} (a spell id or #tag)."""
    m = {'spell_pattern': pattern}
    m.update(fields)
    return base(school, 'MODIFIER', modifiers=[m])


def append(school, pattern, *impacts, **fields):
    """A MODIFIER adding impacts to {pattern}'s own."""
    return mod(school, pattern, mutate_impacts='APPEND', impacts=list(impacts), **fields)


def passive(school, triggers, impacts=None, cooldown=None, quiet=False, **rest):
    out = base(school, 'PASSIVE', passive={'triggers': triggers}, **rest)
    if quiet:
        out['tooltip'] = {'show_activation': False}
    if impacts is not None:
        out['impacts'] = impacts
    out['cost'] = {'durability': 0}
    if cooldown:
        out['cost']['cooldown'] = {'duration': float(cooldown)}
    return out


def on_hit(school=None, spell=None, chance=None, caster=False, cap=None, batching=False, impact='DAMAGE'):
    """Trigger: one of our spells landing (any of a school's actives, or one spell by id)."""
    t = {'type': 'SPELL_IMPACT_SPECIFIC'}
    if caster:
        t['target_override'] = 'CASTER'
    if cap:
        t['cap_per_tick'] = cap
    if chance is not None:
        t['chance'] = chance
        if batching:
            t['chance_batching'] = True
    t['spell'] = {'id': spell} if spell else {'school': school, 'type': 'ACTIVE'}
    t['impact'] = {'impact_type': impact}
    return t


def on_cast(school=None, spell=None, chance=None, caster=True):
    t = {'type': 'SPELL_CAST'}
    if caster:
        t['target_override'] = 'CASTER'
    if chance is not None:
        t['chance'] = chance
    t['spell'] = {'id': spell} if spell else {'school': SCHOOLS[school], 'type': 'ACTIVE'}
    return t


def trig(kind, chance=None, caster=False):
    t = {'type': kind}
    if caster:
        t['target_override'] = 'CASTER'
    if chance is not None:
        t['chance'] = chance
    return t


def damage(coef, knockback=0.2, centre=True):
    a = {'type': 'DAMAGE', 'damage': {'spell_power_coefficient': coef, 'knockback': knockback}}
    if not centre:
        a['allow_on_center_target'] = False
    return {'action': a}


def heal(coef):
    return {'action': {'type': 'HEAL', 'heal': {'spell_power_coefficient': coef}}}


def effect(effect_id, seconds, amp=None, cap=None, add=False, caster=False, power=None):
    s = {'effect_id': effect_id, 'duration': float(seconds)}
    if amp is not None:
        s['amplifier'] = amp
    if power is not None:
        s['amplifier_power_multiplier'] = power
    if cap is not None:
        s['amplifier_cap'] = cap
    if add:
        s['apply_mode'] = 'ADD'
    a = {'type': 'STATUS_EFFECT', 'status_effect': s}
    if caster:
        a['apply_to_caster'] = True
    return {'action': a}


def cleanse_one():
    """Takes one harmful effect off the target."""
    return {'action': {'type': 'STATUS_EFFECT', 'status_effect': {'amplifier': -1, 'apply_mode': 'REMOVE', 'remove': {'id': '!minecraft:bad_omen'}}}}


def cooldown(spell_id, multiplier=None, add_ticks=None, caster=True):
    c = {'id': spell_id}
    if multiplier is not None:
        c['duration_multiplier'] = multiplier
    if add_ticks is not None:
        c['duration_add'] = float(add_ticks)
    a = {'type': 'COOLDOWN', 'cooldown': {'actives': c}}
    if caster:
        a['apply_to_caster'] = True
    return {'action': a}


def burst(particle, count, colour=None, speed=0.3, shape='SPHERE'):
    app = {}
    if colour is not None:
        app['color'] = colour
    return {'id': particle, 'appearance': app, 'batch': {'count': float(count), 'shape': shape, 'anchor': 'ENTITY',
                                                       'min_speed': speed, 'max_speed': speed}}


def ring(colour):
    """A flat glowing circle on the ground, as the RPG Series' own blasts leave."""
    return {'id': 'spell_engine:area_effect_642', 'appearance': {'color': colour, 'facing': 'CAMERA'},
            'batch': {'count': 1.0, 'shape': 'SPHERE', 'anchor': 'ENTITY'}}


def blast(radius, particles, sound, indirect=False):
    a = {'radius': radius, 'area': {'distance_dropoff': 'SQUARED'}, 'visuals': {'particles': particles}, 'sound': {'id': sound}}
    if indirect:
        a['force_indirect'] = True
    return a


def pool(radius, seconds, particles, every=4, cap=None, delay=None):
    """A lingering patch on the ground (a trap, a burning splash) that hits what stands in it every {every} ticks."""
    cloud = {'volume': {'radius': radius, 'area': {'vertical_range_multiplier': 0.3}}, 'time_to_live_seconds': float(seconds),
             'impact_tick_interval': every, 'client_data': {'particles': particles}, 'spawn': {}}
    if cap:
        cloud['impact_cap'] = cap
    d = {'type': 'CLOUD', 'clouds': [cloud]}
    if delay:
        d['delay'] = delay
    return d


def stash(effect_id, seconds, triggers, power=None, consume=None):
    s = {'id': effect_id, 'duration': float(seconds), 'triggers': triggers}
    if power is not None:
        s['amplifier_power_multiplier'] = power
    if consume is not None:
        s['consume'] = consume
    return {'type': 'STASH_EFFECT', 'stash_effect': s}


def placements(*points):
    """Extra places a spell's cloud or spike goes: (blocks along the look, yaw offset, delay ticks)."""
    out = []
    for look, yaw, delay in points:
        p = {'location_offset_by_look': look, 'apply_yaw': True}
        if yaw:
            p['location_yaw_offset'] = yaw
        if delay:
            p['delay_ticks'] = delay
        out.append(p)
    return out


FROM_TRIGGER = {'type': 'FROM_TRIGGER'}

# ---- the upgrades --------------------------------------------------------------------------------------------------
# Each row: (pick id, our key, name, what it does in our words, {spell id suffix: spell JSON}).
# A suffix '' makes the spell jaymoskingdoms:up_<key>.

A, F, R = 'arcane', 'fire', 'frost'
ARC = COLOURS['arcane']
FIR = COLOURS['fire']
FRO = COLOURS['frost']
arcane_pop = [burst('spell_engine:magic_arcane', 30, ARC, 0.5), ring(ARC)]
fire_pop = [burst('spell_engine:fire_explosion', 1, None, 0.0, 'SPHERE'), burst('spell_engine:flame', 20, None, 0.2)]
frost_pop = [burst('spell_engine:frost_shard', 25, None, 0.4), burst('spell_engine:snowflake', 25, None, 0.3), ring(FRO)]
arcane_trap = [burst('spell_engine:magic_arcane', 2, ARC, 0.05, 'PILLAR')]
fire_trap = [burst('spell_engine:flame_ground', 2, None, 0.02, 'PILLAR'), burst('spell_engine:flame_spark', 2, None, 0.1, 'PILLAR')]
frost_trap = [burst('spell_engine:snowflake', 3, None, 0.05, 'PILLAR'), burst('spell_engine:frost_shard', 1, None, 0.1, 'PILLAR')]


def k(name):
    return f'{NS}:{name}'


MAGE = [
    # Arcane: tier 1 passives
    ('AR1', 'fissile_magic', 'Fissile Magic', 'Your arcane spells sometimes (1 in 5) burst where they land, hurting foes close by for 40% of your spell power.',
     {'': passive(A, [on_hit(A, chance=0.2, batching=True)], [damage(0.4, centre=False)], 1, target=FROM_TRIGGER,
                  area_impact=blast(2.5, arcane_pop, 'wizards:arcane_blast_impact'))}),
    ('AR2', 'arcane_radiance', 'Arcane Radiance', 'Your arcane spells sometimes (1 in 10) mend you as they land, for 10% of your spell power.',
     {'': passive(A, [on_hit(A, chance=0.1, caster=True, batching=True)], [heal(0.1)], 1, target=FROM_TRIGGER)}),
    # tier 2 passives (our dodge on Left Alt is their "roll")
    ('AR3', 'arcane_trap', 'Arcane Trap', 'When you dodge, you leave an arcane snare where you stood for 5 seconds; the first foe to cross it takes 75% of your spell power. Once every 4 seconds.',
     {'': passive(A, [trig('ROLL')], [damage(0.75, 0.5)], 4, deliver=pool(1.5, 5, arcane_trap, cap=1), area_impact={'radius': 1.5})}),
    ('AR4', 'phase_shift', 'Phase Shift', 'When you dodge, you slip out of reach for a breath longer: no blow lands on you for about half a second more. Once every 4 seconds.',
     {'': passive(A, [trig('ROLL')], [effect(k('phase_shift'), 0.6)], 4)}),
    # Arcane Missile
    ('AR5', 'improved_arcane_missile', 'Improved Arcane Missiles', 'Arcane Missile hits 10% harder.',
     {'': mod(A, 'wizards:arcane_missile', power_modifier={'power_multiplier': 0.1})}),
    ('AR6', 'conjured_missile', 'Conjured Missile', 'Arcane Missile looses one more missile each volley. It is the spell\'s own bolt, not an arrow or an item.',
     {'': mod(A, 'wizards:arcane_missile', projectile_launch={'velocity': 0.0, 'extra_launch_mod': 3, 'extra_launch_count': 1})}),
    ('AR7', 'crippling_missiles', 'Crippling Missiles', 'Arcane Missile slows what it hits for 4 seconds, up to three times over.',
     {'': append(A, 'wizards:arcane_missile', effect(k('arcane_slow'), 4, amp=1, cap=2, add=True))}),
    # Arcane Explosion
    ('AR8', 'improved_arcane_explosion', 'Improved Arcane Explosion', 'Arcane Explosion reaches one block further.',
     {'': mod(A, 'wizards:arcane_explosion', range_add=1.0)}),
    ('AR9', 'echoing_blast', 'Echoing Blast', 'A hit with Arcane Explosion has a 1 in 4 chance to make it ready again at once. Once every 10 seconds.',
     {'': passive(A, [on_hit(spell='wizards:arcane_explosion', chance=0.25, caster=True, cap=1, batching=True)],
                  [cooldown('wizards:arcane_explosion', multiplier=0.0)], 10, quiet=True, target=FROM_TRIGGER)}),
    ('AR10', 'chain_detonation', 'Chain Detonation', 'Arcane Explosion sets off up to four smaller blasts on foes nearby, each 50% of your spell power.',
     {'': passive(A, [on_hit(spell='wizards:arcane_explosion')], [damage(0.5)], range=6.0, quiet=True,
                  target={'type': 'AREA', 'cap': 4, 'area': {}}, deliver={'delay': 7},
                  area_impact=blast(4.0, arcane_pop, 'wizards:arcane_blast_impact', indirect=True))}),
    # tier 3 passives
    ('AR11', 'presence_of_mind', 'Presence of Mind', 'Casting Arcane Blink or Evocation has an even chance to make your next arcane spell within 5 seconds cast at once. Once every 15 seconds.',
     {'': passive(A, [on_cast(spell='wizards:arcane_blink', chance=0.5, caster=False), on_cast(spell='wizards:arcane_evocation', chance=0.5, caster=False)],
                  None, 15, target=FROM_TRIGGER,
                  deliver=stash(k('presence_of_mind'), 5, [{'type': 'SPELL_CAST', 'spell': {'id': '#wizards:arcane'}}]))}),
    ('AR12', 'arcane_ward', 'Arcane Ward', 'Your arcane spells have a 1 in 4 chance to wrap you in a ward for 8 seconds that soaks blows (golden hearts, more with more spell power). Once every 16 seconds.',
     {'': passive(A, [on_cast(A, chance=0.25)], [effect(k('arcane_ward'), 8, power=0.4, caster=True)], 16, target=FROM_TRIGGER)}),
    # Arcane Beam
    ('AR13', 'improved_arcane_beam', 'Improved Arcane Beam', 'Arcane Beam has 5% more chance to strike true (a critical hit).',
     {'': mod(A, 'wizards:arcane_beam', power_modifier={'critical_chance_bonus': 0.05})}),
    ('AR14', 'beam_exposure', 'Beam Exposure', 'Arcane Beam leaves its target open to arcane harm: 2% more arcane damage taken per stack, up to ten, for 6 seconds.',
     {'': append(A, 'wizards:arcane_beam', effect(k('arcane_exposure'), 6, amp=1, cap=9, add=True))}),
    ('AR15', 'beam_propulsion', 'Beam Propulsion', 'Each Arcane Beam hit quickens your feet and lightens your jump for 3 seconds, up to five times over.',
     {'': append(A, 'wizards:arcane_beam', effect(k('arcane_speed'), 3, amp=1, cap=4, add=True, caster=True))}),
    # Arcane Barrage
    ('AR16', 'improved_arcane_barrage', 'Improved Arcane Barrage', 'Arcane Barrage\'s emitters have 10% more chance of a critical hit.',
     {'': mod(A, 'wizards:arcane_barrage', summon_attribute_scaling={'entries': [{'attribute_id': 'spell_power:critical_chance', 'modifiers': [
         {'attribute_id': 'spell_power:critical_chance', 'operation': 'ADD_VALUE', 'base': 10.0, 'coefficient': 0.0}]}]})}),
    ('AR17', 'arcane_battery', 'Arcane Battery', 'Arcane Barrage conjures one more emitter.',
     {'': mod(A, 'wizards:arcane_barrage', summon_spawn_count_add=1)}),
    ('AR18', 'attuned_emitters', 'Attuned Emitters', 'Arcane Barrage\'s emitters fire as fast as you cast: they take your spell haste.',
     {'': mod(A, 'wizards:arcane_barrage', summon_attribute_scaling={'entries': [{'attribute_id': 'spell_power:haste', 'modifiers': [
         {'attribute_id': 'spell_power:haste', 'operation': 'ADD_VALUE', 'base': -100.0, 'coefficient': 1.0}]}]})}),
    # Arcane Blink
    ('AR19', 'improved_blink', 'Improved Blink', 'Arcane Blink carries you 3 blocks further.',
     {'': mod(A, 'wizards:arcane_blink', teleport_distance_add=3.0)}),
    ('AR20', 'slipstream', 'Slipstream', 'Arcane Blink is ready 4 seconds sooner.',
     {'': mod(A, 'wizards:arcane_blink', cooldown_duration_deduct=4.0)}),
    ('AR21', 'purge', 'Purge', 'Arcane Blink tries to shake off two harmful effects on you.',
     {'': append(A, 'wizards:arcane_blink', cleanse_one(), cleanse_one())}),
    # Arcane Evocation
    ('AR22', 'improved_evocation', 'Improved Evocation', 'Arcane Evocation is ready 5 seconds sooner.',
     {'': mod(A, 'wizards:arcane_evocation', cooldown_duration_deduct=5.0)}),
    ('AR23', 'rapid_evocation', 'Rapid Evocation', 'Arcane Evocation channels two more times, for more stacks.',
     {'': mod(A, 'wizards:arcane_evocation', channel_ticks_add=2)}),
    ('AR24', 'lasting_evocation', 'Lasting Evocation', 'What Arcane Evocation gives you lasts 2 seconds longer.',
     {'': mod(A, 'wizards:arcane_evocation', effect_duration_add=2.0)}),

    # Fire: tier 1
    ('FI1', 'scorching_flames', 'Scorching Flames', 'Your fire spells have an even chance to leave the target scorched: 5% more fire damage taken per stack, up to five, for 8 seconds.',
     {'': passive(F, [on_hit(F, chance=0.5)], [effect(k('fire_vulnerability'), 8, amp=1, cap=4, add=True)], target=FROM_TRIGGER)}),
    ('FI2', 'hot_impact', 'Hot Impact', 'Your fire spells have a 1 in 5 chance to stun the target for 2 seconds. Once every 10 seconds.',
     {'': passive(F, [on_hit(F, chance=0.2)], [effect('spell_engine:stun', 2)], 10, target=FROM_TRIGGER)}),
    # tier 2
    ('FI3', 'flame_trap', 'Flame Trap', 'When you dodge, you leave a patch of fire where you stood for 5 seconds; the first foe to cross it takes 50% of your spell power and is scorched. Once every 4 seconds.',
     {'': passive(F, [trig('ROLL')], [damage(0.5, 0.5), effect(k('fire_vulnerability'), 8, amp=1, cap=4, add=True)], 4,
                  deliver=pool(1.5, 5, fire_trap, cap=1), area_impact={'radius': 1.5})}),
    ('FI4', 'blazing_speed', 'Blazing Speed', 'When you dodge, you have an even chance to run faster for 2 seconds.',
     {'': passive(F, [trig('ROLL', chance=0.5)], [effect(k('blazing_speed'), 2)])}),
    # Fire Breath
    ('FI5', 'improved_fire_breath', 'Improved Fire Breath', 'Fire Breath has 5% more chance of a critical hit.',
     {'': mod(F, 'wizards:fire_breath', power_modifier={'critical_chance_bonus': 0.05})}),
    ('FI6', 'explosive_breath', 'Explosive Breath', 'Fire Breath sometimes (1 in 10) makes a target burst, hurting foes nearby for 50% of your spell power.',
     {'': passive(F, [on_hit(spell='wizards:fire_breath', chance=0.1)], [damage(0.5)], 0.5, quiet=True, target=FROM_TRIGGER,
                  area_impact=blast(2.5, fire_pop, 'wizards:fireball_impact'))}),
    ('FI7', 'flame_throwing', 'Flame Throwing', 'Fire Breath reaches 2 blocks further.',
     {'': mod(F, 'wizards:fire_breath', range_add=2.0)}),
    # Fire Slash
    ('FI8', 'improved_flame_slash', 'Improved Flame Slash', 'Flame Slash flies 5 blocks further.',
     {'': mod(F, 'wizards:fire_slash', range_add=5.0)}),
    ('FI9', 'towering_slash', 'Towering Slash', 'Flame Slash is a third bigger.',
     {'': mod(F, 'wizards:fire_slash', projectile_scale_multiply=0.33)}),
    ('FI10', 'wave_after_wave', 'Wave after Wave', 'Each foe Flame Slash hits makes it ready a second sooner.',
     {'': append(F, 'wizards:fire_slash', cooldown('wizards:fire_slash', add_ticks=-20))}),
    # tier 3
    ('FI11', 'eruption', 'Eruption', 'Being hurt has an even chance to make you erupt, throwing back and burning foes around you for 50% of your spell power. Once every 5 seconds.',
     {'': passive(F, [trig('DAMAGE_TAKEN', chance=0.5)], [dict(damage(0.5, 1.2), visuals={'particles': fire_pop}, sound={'id': 'wizards:fireball_impact'})],
                  5, range=5.0, target={'type': 'AREA', 'area': {'distance_dropoff': 'SQUARED'}})}),
    ('FI12', 'flame_ward', 'Flame Ward', 'Your fire spells have a 1 in 4 chance to wrap you in a burning ward for 8 seconds: it soaks blows, and whoever strikes you is burnt for 30% of your spell power. Once every 16 seconds.',
     {'': passive(F, [on_cast(F, chance=0.25)], [damage(0.3)], 16, target=FROM_TRIGGER,
                  deliver=stash(k('flame_ward'), 8, [{'type': 'DAMAGE_TAKEN'}], power=0.2, consume=0))}),
    # Meteor
    ('FI13', 'improved_meteor', 'Improved Meteor', 'Meteor is ready 2 seconds sooner.',
     {'': mod(F, 'wizards:fire_meteor', cooldown_duration_deduct=2.0)}),
    ('FI14', 'meteor_shower', 'Meteor Shower', 'Meteor brings down a second stone a moment after the first.',
     {'': mod(F, 'wizards:fire_meteor', projectile_launch={'velocity': 0.0, 'extra_launch_count': 1, 'extra_launch_delay': 6})}),
    ('FI15', 'meteor_splash', 'Meteor Splash', 'Where Meteor lands the ground burns for 6 seconds, hurting what stands in it.',
     {'': passive(F, [{'type': 'SPELL_AREA_IMPACT', 'spell': {'id': 'wizards:fire_meteor'}}], [damage(0.3)], quiet=True, target=FROM_TRIGGER,
                  deliver=pool(3.0, 6, fire_trap, every=8, delay=10))}),
    # Fire Storm
    ('FI16', 'improved_firestorm', 'Improved Firestorm', 'Firestorm hits 10% harder.',
     {'': mod(F, 'wizards:fire_storm', power_modifier={'power_multiplier': 0.1})}),
    ('FI17', 'flame_whirlpool', 'Flame Whirlpool', 'Firestorm drags foes in towards you and slows them for a moment.',
     {'': append(F, 'wizards:fire_storm', effect('minecraft:slowness', 1),
                 {'action': {'type': 'VELOCITY', 'velocity': {'push': {'x': 0.0, 'y': 0.1, 'z': -0.35}}}})}),
    ('FI18', 'raging_firestorm', 'Raging Firestorm', 'Firestorm channels two more times and throws foes back twice as hard.',
     {'': mod(F, 'wizards:fire_storm', channel_ticks_add=2, knockback_multiply_base=1.0)}),
    # Wall of Flames
    ('FI19', 'improved_wall_of_flames', 'Improved Wall of Flames', 'Wall of Flames burns 2 seconds longer.',
     {'': mod(F, 'wizards:fire_wall', spawn_duration_add=2.0)}),
    ('FI20', 'great_wall', 'Great Wall', 'Wall of Flames raises two more columns, one at each end.',
     {'': mod(F, 'wizards:fire_wall', additional_placements=placements((6.325, -71.565, 4), (6.325, 71.565, 4)))}),
    ('FI21', 'healing_flames', 'Healing Flames', 'Wall of Flames mends you and your friends standing in it, by 2% of your spell power each time it flares.',
     {'': append(F, 'wizards:fire_wall', heal(0.02))}),
    # Fire Hydra
    ('FI22', 'improved_fire_hydra', 'Improved Fire Hydra', 'Fire Hydra lasts 5 seconds longer.',
     {'': mod(F, 'wizards:fire_hydra', summon_behaviour={'lifespan': {'active_seconds_add': 5}})}),
    ('FI23', 'hydra_brood', 'Hydra Brood', 'Fire Hydra raises one more head.',
     {'': mod(F, 'wizards:fire_hydra', summon_spawn_count_add=1)}),
    ('FI24', 'ancient_hydra', 'Ancient Hydra', 'Fire Hydra lasts 15 seconds longer.',
     {'': mod(F, 'wizards:fire_hydra', summon_behaviour={'lifespan': {'active_seconds_add': 15}})}),

    # Frost: tier 1
    ('FR1', 'winters_chill', "Winter's Chill", 'Your frost spells have an even chance to chill the target: frost critical hits on it do 10% more per stack, up to five, for 8 seconds.',
     {'': passive(R, [on_hit(R, chance=0.5)], [effect(k('winters_chill'), 8, amp=1, cap=4, add=True)], target=FROM_TRIGGER)}),
    ('FR2', 'frostbite', 'Frostbite', 'Your frost spells have a 1 in 20 chance to freeze the target solid for 3 seconds. Once every 10 seconds.',
     {'': passive(R, [on_hit(R, chance=0.05)], [effect('wizards:frozen', 3)], 10, target=FROM_TRIGGER)}),
    # tier 2
    ('FR3', 'frost_trap', 'Frost Trap', 'When you dodge, you leave a patch of rime where you stood for 5 seconds; the first foe to cross it is frozen for 3 seconds. Once every 4 seconds.',
     {'': passive(R, [trig('ROLL')], [effect('wizards:frozen', 3)], 4, deliver=pool(1.5, 5, frost_trap, cap=1), area_impact={'radius': 1.5})}),
    ('FR4', 'arctic_reflex', 'Arctic Reflex', 'When you dodge, you have a 1 in 4 chance that your next frost spell within 5 seconds casts at once. Once every 10 seconds.',
     {'': passive(R, [trig('ROLL', chance=0.25)], None, 10, target=FROM_TRIGGER,
                  deliver=stash(k('arctic_reflex'), 5, [{'type': 'SPELL_CAST', 'spell': {'id': '#wizards:frost'}}]))}),
    # Frost Nova
    ('FR5', 'improved_frost_nova', 'Improved Frost Nova', 'What Frost Nova leaves on foes lasts a second longer.',
     {'': mod(R, 'wizards:frost_nova', effect_duration_add=1.0)}),
    ('FR6', 'frost_splinters', 'Frost Splinters', 'Frost Nova\'s hits shatter a moment later, hurting foes near each for 50% of your spell power.',
     {'': passive(R, [on_hit(spell='wizards:frost_nova')], [damage(0.5)], quiet=True, target=FROM_TRIGGER, deliver={'delay': 7},
                  area_impact=blast(3.0, frost_pop, 'wizards:frost_shard_impact', indirect=True))}),
    ('FR7', 'deep_freeze', 'Deep Freeze', 'Frost Nova lays one more stack of its freeze.',
     {'': mod(R, 'wizards:frost_nova', effect_amplifier_add=1)}),
    # Frost Spikes
    ('FR8', 'improved_frost_spikes', 'Improved Frost Spikes', 'Frost Spikes hit 10% harder.',
     {'': mod(R, 'wizards:frost_spikes', power_modifier={'power_multiplier': 0.1})}),
    ('FR9', 'glacial_ridge', 'Glacial Ridge', 'Frost Spikes raises four more spikes, running the row on.',
     {'': mod(R, 'wizards:frost_spikes', additional_placements=placements((9.0, 0, 10), (10.5, 0, 12), (12.0, 0, 14), (13.5, 0, 16)))}),
    ('FR10', 'frost_fan', 'Frost Fan', 'Frost Spikes raises two more rows, fanning out either side.',
     {'': mod(R, 'wizards:frost_spikes', additional_placements=placements(
         *[(1.5 * (i + 1), side, 2 * i) for side in (-30.0, 30.0) for i in range(5)]))}),
    # tier 3
    ('FR11', 'cold_snap', 'Cold Snap', 'Being hurt has a 1 in 10 chance to make all your frost spells ready at once. Once every 30 seconds.',
     {'': passive(R, [trig('DAMAGE_TAKEN', chance=0.1, caster=True)], [cooldown('#wizards:frost', multiplier=0.0, caster=False)], 30, target=FROM_TRIGGER)}),
    ('FR12', 'frost_ward', 'Frost Ward', 'Your frost spells have a 1 in 4 chance to wrap you in a ward of ice for 8 seconds: it soaks blows, and whoever strikes you is slowed. Once every 16 seconds.',
     {'': passive(R, [on_cast(R, chance=0.25)], [effect('wizards:frost_slowness', 5, amp=2, cap=9, add=True)], 16, target=FROM_TRIGGER,
                  deliver=stash(k('frost_ward'), 8, [{'type': 'DAMAGE_TAKEN'}], power=0.2, consume=0))}),
    # Frost Shield
    ('FR13', 'improved_frost_shield', 'Improved Frost Shield', 'Frost Shield is ready 3 seconds sooner.',
     {'': mod(R, 'wizards:frost_shield', cooldown_duration_deduct=3.0)}),
    ('FR14', 'nimble_shield', 'Nimble Shield', 'You move at your full pace inside Frost Shield.',
     {'': append(R, 'wizards:frost_shield', effect(k('nimble_shield'), 8))}),
    ('FR15', 'durable_shield', 'Durable Shield', 'Frost Shield lasts 2 seconds longer.',
     {'': mod(R, 'wizards:frost_shield', effect_duration_add=2.0)}),
    # Ice Lance
    ('FR16', 'improved_ice_lance', 'Improved Ice Lance', 'Ice Lance is ready 2 seconds sooner.',
     {'': mod(R, 'wizards:frost_lance', cooldown_duration_deduct=2.0)}),
    ('FR17', 'colossal_lance', 'Colossal Lance', 'Ice Lance is half again as big and has 15% more chance of a critical hit.',
     {'': mod(R, 'wizards:frost_lance', projectile_scale_multiply=0.5, power_modifier={'critical_chance_bonus': 0.15})}),
    ('FR18', 'shattering_lance', 'Shattering Lance', 'Ice Lance shatters where it strikes, hurting foes close by.',
     {'': mod(R, 'wizards:frost_lance', replacing_area_impact={'triggering_action_type': 'DAMAGE', 'radius': 2.5,
                                                                 'area': {'distance_dropoff': 'SQUARED'},
                                                                 'visuals': {'particles': frost_pop}, 'sound': {'id': 'wizards:frost_lance_impact'}})}),
    # Blizzard
    ('FR19', 'improved_blizzard', 'Improved Blizzard', 'Blizzard pours down three more times while you channel it.',
     {'': mod(R, 'wizards:frost_blizzard', channel_ticks_add=3)}),
    ('FR20', 'hail_storm', 'Hail Storm', 'Blizzard hits 20% harder.',
     {'': mod(R, 'wizards:frost_blizzard', power_modifier={'power_multiplier': 0.2})}),
    ('FR21', 'snow_storm', 'Snow Storm', 'Blizzard slows what it hits for 3 seconds, up to three times over.',
     {'': append(R, 'wizards:frost_blizzard', effect(k('blizzard_slow'), 3, amp=1, cap=2, add=True))}),
    # Frost Elemental
    ('FR22', 'improved_frost_elemental', 'Improved Frost Elemental', 'Frost Elemental stays 5 seconds longer.',
     {'': mod(R, 'wizards:frost_elemental', summon_behaviour={'lifespan': {'active_seconds_add': 5}})}),
    ('FR23', 'elemental_legion', 'Elemental Legion', 'Frost Elemental calls up one more elemental.',
     {'': mod(R, 'wizards:frost_elemental', summon_spawn_count_add=1)}),
    ('FR24', 'elemental_colossus', 'Elemental Colossus', 'Your Frost Elemental grows bigger and far tougher the more frost spell power you have.',
     {'': mod(R, 'wizards:frost_elemental', summon_attribute_scaling={'entries': [
         {'attribute_id': 'minecraft:scale', 'modifiers': [{'attribute_id': 'spell_power:frost', 'operation': 'ADD_VALUE', 'base': 0.0, 'coefficient': 0.03}]},
         {'attribute_id': 'minecraft:max_health', 'modifiers': [{'attribute_id': 'spell_power:frost', 'operation': 'ADD_VALUE', 'base': 0.0, 'coefficient': 1.0}]},
         {'attribute_id': 'minecraft:armor', 'modifiers': [{'attribute_id': 'spell_power:frost', 'operation': 'ADD_VALUE', 'base': 5.0, 'coefficient': 0.05}]},
         {'attribute_id': 'minecraft:knockback_resistance', 'modifiers': [{'attribute_id': 'spell_power:frost', 'operation': 'ADD_VALUE', 'base': 0.25, 'coefficient': 0.01}]}]})}),

    # the staffs' own bolts (Mage only, as the bolts are)
    ('WE25', 'arcane_staff_specialisation', 'Arcane Staff Specialisation', 'Arcane Blast, the arcane staff\'s own bolt, hits 5% harder.',
     {'': mod(A, 'wizards:arcane_blast', power_modifier={'power_multiplier': 0.05})}),
    ('WE26', 'conjured_arcane_charge', 'Conjured Arcane Charge', 'Arcane Blast can stack one more Arcane Charge on you.',
     {'': mod(A, 'wizards:arcane_blast', effect_amplifier_cap_add=1)}),
    ('WE27', 'arcane_endurance', 'Arcane Endurance', 'Arcane Charges from Arcane Blast last 2 seconds longer.',
     {'': mod(A, 'wizards:arcane_blast', effect_duration_add=2.0)}),
    ('WE28', 'fire_staff_specialisation', 'Fire Staff Specialisation', 'Pyroblast, the fire staff\'s own bolt, has 4% more chance of a critical hit.',
     {'': mod(F, 'wizards:fire_blast', power_modifier={'critical_chance_bonus': 0.04})}),
    ('WE29', 'blast_radius', 'Blast Radius', 'Pyroblast\'s blast is half again as wide.',
     {'': mod(F, 'wizards:fire_blast', replacing_area_impact={'radius': 3.75, 'area': {'distance_dropoff': 'SQUARED'},
                                                             'visuals': {'particles': [{'id': 'spell_engine:fire_explosion', 'appearance': {'scale': 1.5},
                                                                                         'batch': {'count': 1.0, 'shape': 'SPHERE', 'anchor': 'ENTITY'}}]},
                                                             'sound': {'id': 'wizards:fireball_impact'}})}),
    ('WE30', 'blast_punch', 'Blast Punch', 'Pyroblast throws foes back half again as hard.',
     {'': mod(F, 'wizards:fire_blast', knockback_multiply_base=0.5)}),
    ('WE31', 'frost_staff_specialisation', 'Frost Staff Specialisation', 'Frostbolt, the frost staff\'s own bolt, does 8% more on a critical hit.',
     {'': mod(R, 'wizards:frostbolt', power_modifier={'critical_damage_bonus': 0.08})}),
    ('WE32', 'frost_bounce', 'Frost Bounce', 'Frostbolt glances on to one more foe.',
     {'': mod(R, 'wizards:frostbolt', projectile_perks={'ricochet': 1})}),
    ('WE33', 'lingering_chill', 'Lingering Chill', 'Frostbolt\'s slow lasts 2 seconds longer.',
     {'': mod(R, 'wizards:frostbolt', effect_duration_add=2.0)}),
]

# The effects the upgrades lay (SpellUpgradeEffects): name, icon colour, icon shape.
EFFECTS = {
    'phase_shift': ('Phase Shift', 0x9C8CFF, 'ghost'),
    'arcane_slow': ('Arcane Slow', 0xC890FF, 'down'),
    'arcane_exposure': ('Arcane Exposure', 0x9C8CFF, 'crack'),
    'arcane_speed': ('Arcane Speed', 0xB0A0FF, 'up'),
    'presence_of_mind': ('Presence of Mind', 0xD0B8FF, 'star'),
    'arcane_ward': ('Arcane Ward', 0x9C8CFF, 'shield'),
    'flame_ward': ('Flame Ward', 0xFF8A33, 'shield'),
    'frost_ward': ('Frost Ward', 0x99D6FF, 'shield'),
    'fire_vulnerability': ('Scorched', 0xFF6A1A, 'crack'),
    'blazing_speed': ('Blazing Speed', 0xFFA040, 'up'),
    'winters_chill': ("Winter's Chill", 0x99D6FF, 'crack'),
    'arctic_reflex': ('Arctic Reflex', 0xBFE8FF, 'star'),
    'nimble_shield': ('Nimble Shield', 0xBFE8FF, 'up'),
    'blizzard_slow': ('Blizzard Slow', 0x99D6FF, 'down'),
}
ICON_DIR = os.path.join(ROOT, 'kingdoms/src/main/resources/assets/jaymoskingdoms/textures/mob_effect')


def icon(name, colour, shape):
    """An 18x18 status icon: a plain shape in the effect's colour with a dark rim, in the vanilla icons' manner."""
    from PIL import Image, ImageDraw
    big = Image.new('RGBA', (18, 18), (0, 0, 0, 0))
    d = ImageDraw.Draw(big)
    c = ((colour >> 16) & 255, (colour >> 8) & 255, colour & 255, 255)
    dark = tuple(v // 3 for v in c[:3]) + (255,)
    light = tuple(min(255, v + 70) for v in c[:3]) + (255,)
    if shape == 'shield':
        pts = [(3, 2), (14, 2), (14, 9), (8.5, 15), (3, 9)]
        d.polygon(pts, fill=c, outline=dark)
        d.line([(8, 4), (8, 12)], fill=light)
    elif shape == 'up':
        d.polygon([(8.5, 2), (15, 9), (11, 9), (11, 15), (6, 15), (6, 9), (2, 9)], fill=c, outline=dark)
    elif shape == 'down':
        d.polygon([(8.5, 15), (15, 8), (11, 8), (11, 2), (6, 2), (6, 8), (2, 8)], fill=c, outline=dark)
    elif shape == 'crack':
        d.ellipse([2, 2, 15, 15], fill=c, outline=dark)
        d.line([(6, 3), (9, 8), (7, 10), (11, 15)], fill=dark, width=1)
    elif shape == 'star':
        pts = [(8.5, 1), (10.5, 6.5), (16, 6.5), (11.5, 10), (13.5, 16), (8.5, 12.5), (3.5, 16), (5.5, 10), (1, 6.5), (6.5, 6.5)]
        d.polygon(pts, fill=c, outline=dark)
    else:  # ghost: a fading figure
        d.ellipse([5, 2, 12, 9], fill=c[:3] + (200,), outline=dark)
        d.polygon([(4, 9), (13, 9), (14, 16), (11, 14), (8.5, 16), (6, 14), (3, 16)], fill=c[:3] + (150,), outline=dark)
    big.save(os.path.join(ICON_DIR, name + '.png'))


# ---- layout ---------------------------------------------------------------------------------------------------------
# A Mage school: (first spell perk key, the six spell perk keys with their minLevel on the tree).
MAGE_SCHOOLS = [
    ('AR', ['arcane_missile', 'arcane_explosion', 'arcane_beam', 'arcane_barrage', 'arcane_blink', 'arcane_evocation']),
    ('FI', ['fire_breath', 'fire_slash', 'fire_meteor', 'fire_storm', 'fire_wall', 'fire_hydra']),
    ('FR', ['frost_nova', 'frost_spikes', 'frost_shield', 'frost_lance', 'frost_blizzard', 'frost_elemental']),
]
SPELL_LEVELS = [5, 5, 9, 9, 13, 13]
TIER_LEVEL = {1: 3, 2: 8, 3: 14}
TIER_COST = {1: 1, 2: 1, 3: 2}
MAX_LEVEL = 25


class Node:
    def __init__(self, rid, key, classes, row, col, level, cost, requires, forks):
        self.rid, self.key, self.classes, self.row, self.col = rid, key, classes, row, col
        self.level, self.cost, self.requires, self.forks = min(level, MAX_LEVEL), cost, requires, forks


def layout_school(rows, classes, start, schoolrows, spells, prefix):
    """One school's block of nine rows: tier 1 pair, tier 2 pair, two spells, tier 3 pair, four spells."""
    by = {r[0]: r for r in rows}
    out = []
    first = spells[0]

    def pair(i1, i2, row, tier):
        a, b = 'up_' + by[i1][1], 'up_' + by[i2][1]
        out.append(Node(i1, a, classes, row, 1, TIER_LEVEL[tier], TIER_COST[tier], [first], [b]))
        out.append(Node(i2, b, classes, row, 3, TIER_LEVEL[tier], TIER_COST[tier], [first], [a]))

    def spell(i, row, s):
        imp, m1, m2 = ('up_' + by[f'{prefix}{i + j}'][1] for j in range(3))
        lvl = SPELL_LEVELS[s]
        out.append(Node(f'{prefix}{i}', imp, classes, row, 2, lvl + 1, 1, [spells[s]], []))
        out.append(Node(f'{prefix}{i + 1}', m1, classes, row, 1, lvl + 3, 1, [imp], [m2]))
        out.append(Node(f'{prefix}{i + 2}', m2, classes, row, 3, lvl + 3, 1, [imp], [m1]))

    pair(f'{prefix}1', f'{prefix}2', start, 1)
    pair(f'{prefix}3', f'{prefix}4', start + 1, 2)
    spell(5, start + 2, 0)
    spell(8, start + 3, 1)
    pair(f'{prefix}11', f'{prefix}12', start + 4, 3)
    for n, s in enumerate(range(2, 6)):
        spell(13 + 3 * n, start + 5 + n, s)
    return out


def weapon_row(rows, classes, row, i, requires=(), level=2):
    by = {r[0]: r for r in rows}
    imp, m1, m2 = ('up_' + by[f'WE{i + j}'][1] for j in range(3))
    return [Node(f'WE{i}', imp, classes, row, 2, level, 1, list(requires), []),
            Node(f'WE{i + 1}', m1, classes, row, 1, level + 3, 1, [imp], [m2]),
            Node(f'WE{i + 2}', m2, classes, row, 3, level + 3, 1, [imp], [m1])]


def mage_nodes():
    nodes = []
    row = 12  # below the Mage's own nodes (spells 1-6, storage 7, extras 8, crossroads 10)
    for prefix, spells in MAGE_SCHOOLS:
        nodes += layout_school(MAGE, ['MAGE'], row, None, spells, prefix)
        row += 9
    for i in (25, 28, 31):
        nodes += weapon_row(MAGE, ['MAGE'], row, i)
        row += 1
    return nodes


# ---- output ---------------------------------------------------------------------------------------------------------


def write():
    tables = [(MAGE, mage_nodes())]
    names, lang, spells_of = {}, {}, {}
    for rows, nodes in tables:
        for rid, key, name, desc, spells in rows:
            names[rid] = key
            lang[f'classtree.{NS}.up_{key}'] = name
            lang[f'classtree.{NS}.up_{key}.desc'] = desc
            ids = []
            for suffix, data in spells.items():
                sid = f'up_{key}' + (f'_{suffix}' if suffix else '')
                ids.append(f'{NS}:{sid}')
                lang[f'spell.{NS}.{sid}.name'] = name
                lang[f'spell.{NS}.{sid}.description'] = desc
            spells_of['up_' + key] = ids
    for eid, (name, colour, shape) in EFFECTS.items():
        lang[f'effect.{NS}.{eid}'] = name
        icon(eid, colour, shape)
    # spell files: drop the old ones first
    os.makedirs(SPELL_DIR, exist_ok=True)
    for f in os.listdir(SPELL_DIR):
        if f.startswith('up_') and f.endswith('.json'):
            os.remove(os.path.join(SPELL_DIR, f))
    count = 0
    for rows, _ in tables:
        for rid, key, name, desc, spells in rows:
            for suffix, data in spells.items():
                sid = f'up_{key}' + (f'_{suffix}' if suffix else '')
                with open(os.path.join(SPELL_DIR, sid + '.json'), 'w') as fh:
                    json.dump(data, fh, indent=2)
                    fh.write('\n')
                count += 1
    # the tree
    lines = []
    seen = set()
    for _, nodes in tables:
        for n in nodes:
            assert (n.classes[0], n.row, n.col) not in seen, f'two nodes at {n.classes} {n.row},{n.col}'
            seen.add((n.classes[0], n.row, n.col))
            cls = ', '.join(n.classes)
            req = ', '.join(f'"{r}"' for r in n.requires)
            fork = ', '.join(f'"{f}"' for f in n.forks)
            sp = ', '.join(f'"{s}"' for s in spells_of[n.key])
            lines.append(f'\t\tSpellUpgrades.node("{n.key}", EnumSet.of({cls}), {n.level}, {n.cost}, {n.row}, {n.col}, '
                         f'List.of({req}), List.of({fork}), {sp}); // {n.rid}')
    java = f'''package com.jaymoskingdoms.trees;

import static com.jaymoskingdoms.Classes.PlayerClass.*;

import com.jaymoskingdoms.SpellUpgrades;
import java.util.EnumSet;
import java.util.List;

/**
 * Written by tools/gen_spell_upgrades.py (edit the script, not this file): the spell upgrades on the class trees
 * ({{@link SpellUpgrades}}). The comment on each line is its row on Andy's Skill Tree pick page.
 */
final class SpellUpgradeNodes {{
	private SpellUpgradeNodes() {{
	}}

	static void build() {{
{chr(10).join(lines)}
	}}
}}
'''
    with open(JAVA, 'w') as fh:
        fh.write(java)
    with open(LANG, 'w') as fh:
        json.dump(lang, fh, indent=2, ensure_ascii=False)
        fh.write('\n')
    print(f'{count} spell files, {len(lines)} nodes, {len(lang)} lang lines')


if __name__ == '__main__':
    write()
