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
    if impact:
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

MEL, RNG = 'melee', 'ranged'
GOLD = 0xFFD966FF
smoke = [burst('spell_engine:smoke_medium', 3, None, 0.02, 'PILLAR')]
melee_hit = [burst('spell_engine:magic_spark', 12, GOLD, 0.25)]


def has_effect(effect_id):
    return [{'entity_predicate_id': 'spell_engine:has_effect', 'entity_predicate_param': effect_id}]


def on_melee(chance=None, caster=False, **extra):
    """Triggers: a melee blow, or a melee skill landing."""
    a = {'type': 'MELEE_IMPACT'}
    b = {'type': 'SPELL_IMPACT_SPECIFIC', 'spell': {'archetype': 'MELEE', 'type': 'ACTIVE'}}
    for t in (a, b):
        if caster:
            t['target_override'] = 'CASTER'
        if chance is not None:
            t['chance'] = chance
        t.update(extra)
    return [a, b]


def custom(handler):
    return {'action': {'type': 'CUSTOM', 'custom': {'handler': handler}}}


RANGER = [
    ('RA1', 'concussive_shot', 'Concussive Shot', 'Your arrows have a 1 in 5 chance to stun what they hit for 2 seconds. Once every 10 seconds.',
     {'': passive(RNG, [trig('ARROW_IMPACT', chance=0.2)], [effect('spell_engine:stun', 2)], 10, target=FROM_TRIGGER)}),
    ('RA2', 'hunters_rhythm', "Hunter's Rhythm", 'Each arrow into a target bearing your Hunter\'s Mark quickens your draw for 6 seconds, up to five times over.',
     {'': passive(RNG, [dict(trig('ARROW_IMPACT', caster=True), target_conditions=has_effect('archers:hunters_mark'))],
                  [effect(k('rhythm'), 6, amp=1, cap=4, add=True, caster=True)], target=FROM_TRIGGER)}),
    ('RA3', 'quick_draw', 'Quick Draw', 'A dodge quickens your draw as a marked hit does (Hunter\'s Rhythm), for 6 seconds, up to five times over. Once every 6 seconds.',
     {'': passive(RNG, [trig('ROLL')], [effect(k('rhythm'), 6, amp=1, cap=4, add=True, caster=True)], 6, target=FROM_TRIGGER)}),
    ('RA4', 'tactical_maneuver', 'Tactical Maneuver', 'A dodge has an even chance to make your next dodges cost half the stamina for 4 seconds. Once every 10 seconds.',
     {'': passive(RNG, [trig('ROLL', chance=0.5)], [effect(k('tactical_maneuver'), 4)], 10, target=FROM_TRIGGER)}),
    ('RA5', 'improved_power_shot', 'Improved Power Shot', 'What Power Shot leaves on its target lasts 2 seconds longer.',
     {'': mod(RNG, 'archers:power_shot', effect_duration_add=2.0)}),
    ('RA6', 'improved_hunters_mark', "Improved Hunter's Mark", 'Power Shot lays one more stack of Hunter\'s Mark.',
     {'': mod(RNG, 'archers:power_shot', effect_amplifier_cap_add=1, stash_amplifier_add=1)}),
    ('RA7', 'charged_shot', 'Charged Shot', 'Power Shot bursts where it strikes, hurting foes around the target for 50% of your spell power.',
     {'': mod(RNG, 'archers:power_shot', mutate_impacts='APPEND', impacts=[damage(0.5, 0.0, centre=False)],
              replacing_area_impact={'execute_action_type': 'DAMAGE', 'radius': 3.0, 'area': {'distance_dropoff': 'SQUARED'},
                                     'visuals': {'particles': [burst('spell_engine:magic_spark', 25, GOLD, 0.4), ring(GOLD)]},
                                     'sound': {'id': 'minecraft:entity.generic.explode', 'volume': 0.4, 'pitch': 1.6}})}),
    ('RA8', 'improved_entangling_roots', 'Improved Entangling Roots', 'Entangling Roots is ready 3 seconds sooner.',
     {'': mod(RNG, 'archers:entangling_roots', cooldown_duration_deduct=3.0)}),
    ('RA9', 'nettle_sprouts', 'Nettle Sprouts', 'Entangling Roots has an even chance to poison what it holds for 5 seconds, a stack at a time.',
     {'': append(RNG, 'archers:entangling_roots', {'chance': 0.5, 'action': {'type': 'STATUS_EFFECT', 'status_effect': {
         'effect_id': 'minecraft:poison', 'duration': 5.0, 'amplifier': 1, 'amplifier_cap': 1, 'amplifier_cap_power_multiplier': 0.2, 'apply_mode': 'ADD'}}})}),
    ('RA10', 'natures_grasp', "Nature's Grasp", 'Entangling Roots has a 3 in 10 chance to hold its victim fast for 2 seconds.',
     {'': append(RNG, 'archers:entangling_roots', dict(effect('spell_engine:immobilize', 2), chance=0.3))}),
    ('RA11', 'supercharge', 'Supercharge', 'An arrow that hits has a 1 in 5 chance to charge your next shot within 5 seconds: slower to draw, but twice as hard and throwing its target back. Once every 10 seconds.',
     {'': passive(RNG, [trig('ARROW_IMPACT', chance=0.2, caster=True)], [damage(0.0, 1.5)], 10, target=FROM_TRIGGER,
                  deliver={'type': 'STASH_EFFECT', 'stash_effect': {'id': k('supercharge'), 'duration': 5.0,
                                                                   'triggers': [{'type': 'ARROW_SHOT', 'arrow_shot': {'from_spell': False}}],
                                                                   'impact_mode': 'TRANSFER'}},
                  arrow_perks={'damage_multiplier': 2.0, 'travel_particles': [burst('spell_engine:magic_spark', 4, GOLD, 0.15)]})}),
    ('RA12', 'deflection', 'Deflection', 'Dropping below half health readies your guard: the next three melee blows on you within 45 seconds are parried for you. Once every 45 seconds.',
     {'': passive(RNG, [dict(trig('DAMAGE_TAKEN', caster=True), caster_conditions=[{'health_percent_above': 0.01, 'health_percent_below': 0.5}])],
                  [effect(k('deflection'), 45, amp=2)], 45, target=FROM_TRIGGER)}),
    ('RA13', 'improved_barrage', 'Improved Barrage', 'Barrage is ready a second sooner.',
     {'': mod(RNG, 'archers:barrage', cooldown_duration_deduct=1.0)}),
    ('RA14', 'extensive_barrage', 'Extensive Barrage', 'Barrage looses one more arrow, and needs one more of your arrows to cast (four).',
     {'': mod(RNG, 'archers:barrage', projectile_launch={'velocity': 0.0, 'extra_launch_count': 1, 'extra_launch_delay': 0})}),
    ('RA15', 'blood_barrage', 'Blood Barrage', 'Each Barrage arrow that hits mends you by 10% of your spell power.',
     {'': append(RNG, 'archers:barrage', dict(heal(0.1), action=dict(heal(0.1)['action'], apply_to_caster=True)))}),
    ('RA16', 'improved_spirit_wolf', 'Improved Spirit Wolf', 'Your Spirit Wolves are hardier, more so the better your bow.',
     {'': mod(RNG, 'archers:spirit_wolf', summon_attribute_scaling={'entries': [{'attribute_id': 'minecraft:max_health', 'modifiers': [
         {'attribute_id': 'ranged_weapon:damage', 'operation': 'ADD_VALUE', 'base': 2.0, 'coefficient': 0.1}]}]})}),
    ('RA17', 'leader_of_the_pack', 'Leader of the Pack', 'Spirit Wolf calls one more wolf.',
     {'': mod(RNG, 'archers:spirit_wolf', summon_spawn_count_add=1)}),
    ('RA18', 'enduring_bond', 'Enduring Bond', 'Spirit Wolf stays 10 seconds longer.',
     {'': mod(RNG, 'archers:spirit_wolf', summon_behaviour={'lifespan': {'active_seconds_add': 10}})}),
    ('RA19', 'improved_rain_of_arrows', 'Improved Rain of Arrows', 'Rain of Arrows has 5% more chance of a critical hit.',
     {'': mod(RNG, 'archers:rain_of_arrows', power_modifier={'critical_chance_bonus': 0.05})}),
    ('RA20', 'torrential_arrows', 'Torrential Arrows', 'Rain of Arrows brings down ten more, over a wider patch. Each one that falls is one of your arrows, as ever.',
     {'': mod(RNG, 'archers:rain_of_arrows', projectile_launch={'velocity': 0.0, 'extra_launch_count': 10, 'extra_launch_delay': 0},
              meteor_launch_radius_add=1.5)}),
    ('RA21', 'endless_volley', 'Endless Volley', 'Each Rain of Arrows hit makes it ready a second sooner.',
     {'': passive(RNG, [on_hit(spell='archers:rain_of_arrows', caster=True, cap=1)], [cooldown('archers:rain_of_arrows', add_ticks=-20)],
                  quiet=True, target=FROM_TRIGGER)}),
    ('RA22', 'improved_magic_arrow', 'Improved Magic Arrow', 'Magic Arrow hits 10% harder.',
     {'': mod(RNG, 'archers:magic_arrow', power_modifier={'power_multiplier': 0.1})}),
    ('RA23', 'conjured_arrow', 'Conjured Arrow', 'Loosing a Magic Arrow has a 2 in 5 chance to make it ready again at once. It still spends one of your arrows each time.',
     {'': passive(RNG, [dict(on_cast(spell='archers:magic_arrow', chance=0.4, caster=False), fire_delay=1)],
                  [cooldown('archers:magic_arrow', multiplier=0.0)], quiet=True)}),
    ('RA24', 'magic_punch', 'Magic Punch', 'Magic Arrow throws its targets back two and a half times as hard.',
     {'': mod(RNG, 'archers:magic_arrow', knockback_multiply_base=1.5)}),
]

THIEF = [
    ('TH1', 'coated_blades', 'Coated Blades', 'Your melee blows have a 1 in 5 chance to poison for 8 seconds, stacking higher the harder you hit.',
     {'': passive(MEL, on_melee(0.2), [effect('minecraft:poison', 8, amp=1, cap=1, add=True) | {}], target=FROM_TRIGGER)}),
    ('TH2', 'fracture', 'Fracture', 'Your melee blows have a 1 in 4 chance to wound, dealing 50% of your spell power more and cracking the foe\'s armour (a third weaker) for 6 seconds. Once every 6 seconds.',
     {'': passive(MEL, on_melee(0.25), [damage(0.5, 0.0), effect(k('fracture'), 6)], 6, target=FROM_TRIGGER, deliver={'delay': 1})}),
    ('TH3', 'sidestep', 'Sidestep', 'Each dodge gives you a stack of Sidestep, up to five: a 6% chance each that a blow glances off you. Being hurt takes them all away.',
     {'': passive(MEL, [trig('ROLL')], [effect(k('side_step'), 12, amp=1, cap=4, add=True, caster=True)], target=FROM_TRIGGER)}),
    ('TH4', 'opportunist', 'Opportunist', 'A dodge has an even chance to make your next melee blow within 5 seconds land half again as hard, as a critical blow does. Once every 10 seconds.',
     {'': passive(MEL, [trig('ROLL', chance=0.5)], None, 10, target=FROM_TRIGGER,
                  deliver={'type': 'STASH_EFFECT', 'stash_effect': {'id': k('opportunist'), 'duration': 5.0,
                                                                   'triggers': [{'type': 'MELEE_IMPACT'}], 'consumed_next_tick': True}})}),
    ('TH5', 'improved_shock_powder', 'Improved Shock Powder', 'What Shock Powder leaves on foes lasts a second longer.',
     {'': mod(MEL, 'rogues:shock_powder', effect_duration_add=1.0)}),
    ('TH6', 'explosive_powder', 'Explosive Powder', 'Shock Powder has an even chance to go off again around each foe it catches, for 60% of your spell power, and its stun lasts a second longer.',
     {'': passive(MEL, [on_hit(spell='rogues:shock_powder', chance=0.5, impact=None)], [damage(0.6)], quiet=True, target=FROM_TRIGGER,
                  area_impact=blast(2.5, [burst('spell_engine:smoke_medium', 10, None, 0.2), burst('spell_engine:magic_spark', 15, GOLD, 0.4)],
                                    'minecraft:entity.generic.explode')),
      'stun': mod(MEL, 'rogues:shock_powder', effect_duration_add=1.0)}),
    ('TH7', 'smoke_screen', 'Smoke Screen', 'Shock Powder leaves a cloud of smoke for 5 seconds; you and your friends inside it are harder to hit (one blow in five glances off).',
     {'': passive(MEL, [dict(on_cast(spell='rogues:shock_powder'), aoe_source_override='CASTER')], [effect(k('smoke_screen'), 1)], quiet=True,
                  target=FROM_TRIGGER, deliver={'type': 'CLOUD', 'clouds': [{'volume': {'radius': 5.0}, 'time_to_live_seconds': 5.0,
                                                                             'impact_tick_interval': 10, 'client_data': {'particles': smoke},
                                                                             'spawn': {}}]})}),
    ('TH8', 'improved_slice_and_dice', 'Improved Slice and Dice', 'Slice and Dice is ready 2 seconds sooner.',
     {'': mod(MEL, 'rogues:slice_and_dice', cooldown_duration_deduct=2.0)}),
    ('TH9', 'blade_fury', 'Blade Fury', 'Slice and Dice stacks two higher.',
     {'': mod(MEL, 'rogues:slice_and_dice', effect_amplifier_cap_add=2)}),
    ('TH10', 'fleet_footed', 'Fleet Footed', 'Slice and Dice quickens your feet for 4 seconds, up to five times over.',
     {'': append(MEL, 'rogues:slice_and_dice', effect(k('fleet_footed'), 4, amp=1, cap=4, add=True))}),
    ('TH12', 'preparation', 'Preparation', 'Each blow your dodge slips has a 1 in 10 chance to make all your rogue\'s arts ready again. Once every 30 seconds.',
     {'': passive(MEL, [trig('EVASION', chance=0.1, caster=True)], [cooldown('#rogues:spell_book/rogue', multiplier=0.0)], 30, target=FROM_TRIGGER)}),
    ('TH13', 'improved_shadow_step', 'Improved Shadow Step', 'Shadow Step reaches 3 blocks further.',
     {'': mod(MEL, 'rogues:shadow_step', range_add=3.0)}),
    ('TH14', 'cloak_of_shadows', 'Cloak of Shadows', 'Shadow Step wraps you in shadow for 5 seconds: the next blow that would land on you is turned aside.',
     {'': append(MEL, 'rogues:shadow_step', effect(k('cloak_of_shadows'), 5, caster=True))}),
    ('TH15', 'shadows_edge', "Shadow's Edge", 'After Shadow Step, your next melee blow within 5 seconds lands half again as hard.',
     {'': append(MEL, 'rogues:shadow_step', effect(k('ambush'), 5, caster=True))}),
    ('TH16', 'improved_bear_trap', 'Improved Bear Trap', 'Bear Trap has 5% more chance of a critical hit.',
     {'': mod(MEL, 'rogues:bear_trap', power_modifier={'critical_chance_bonus': 0.05})}),
    ('TH17', 'serrated_traps', 'Serrated Traps', 'Your bear traps bite deep: whoever springs one is left with an open, bleeding wound on the leg.',
     {'': append(MEL, 'rogues:bear_trap', custom('jaymospowers:open_leg_wound'))}),
    ('TH18', 'extensive_coverage', 'Extensive Coverage', 'Bear Trap sets three more traps in a ring further out, between the first ones.',
     {'': mod(MEL, 'rogues:bear_trap', additional_placements=[
         {'delay_ticks': 9, 'location_offset_by_look': 4.0, 'location_yaw_offset': 60.0, 'apply_yaw': True},
         {'delay_ticks': 12, 'location_offset_by_look': 4.0, 'location_yaw_offset': 180.0, 'apply_yaw': True},
         {'delay_ticks': 15, 'location_offset_by_look': 4.0, 'location_yaw_offset': 300.0, 'apply_yaw': True}])}),
    ('TH19', 'improved_vanish', 'Improved Vanish', 'What Vanish gives you lasts 2 seconds longer.',
     {'': mod(MEL, 'rogues:vanish', effect_duration_add=2.0)}),
    ('TH20', 'stealth_speed', 'Stealth Speed', 'Vanish no longer slows you.',
     {'': append(MEL, 'rogues:vanish', effect('rogues:stealth_speed', 8, caster=True))}),
    ('TH21', 'deep_stealth', 'Deep Stealth', 'Vanish keeps you hidden 8 seconds longer.',
     {'': mod(MEL, 'rogues:vanish', effect_duration_add=8.0)}),
    ('TH22', 'improved_mutilate', 'Improved Mutilate', 'Mutilate is ready 2 seconds sooner.',
     {'': mod(MEL, 'rogues:mutilate', cooldown_duration_deduct=2.0)}),
    ('TH23', 'crimson_strikes', 'Crimson Strikes', 'Mutilate mends you by 10% of your spell power for each foe it cuts.',
     {'': append(MEL, 'rogues:mutilate', dict(heal(0.1), action=dict(heal(0.1)['action'], apply_to_caster=True)))}),
    ('TH24', 'envenom', 'Envenom', 'Mutilate poisons for 8 seconds, stacking higher the harder you hit.',
     {'': append(MEL, 'rogues:mutilate', effect('minecraft:poison', 8, amp=1, cap=1, add=True))}),
]

WARRIOR = [
    ('WB1', 'killing_spree', 'Killing Spree', 'Each foe you fell makes you hit 10% harder for 8 seconds, up to three times over.',
     {'': passive(MEL, on_melee(target_conditions=[{'health_percent_below': 0.0}]),
                  [effect(k('killing_spree'), 8, amp=1, cap=2, add=True, caster=True)], 1, target=FROM_TRIGGER)}),
    ('WB2', 'vitality', 'Vitality', 'A blow you parry has an even chance to make the next ones likelier to glance off you (5% a stack, up to three) for 8 seconds.',
     {'': passive(MEL, [trig('SHIELD_BLOCK', chance=0.5, caster=True)], [effect(k('vitality'), 8, amp=1, cap=2, add=True)], 1, target=FROM_TRIGGER)}),
    ('WB3', 'intercept', 'Intercept', 'A dodge has a 1 in 4 chance to make Charge ready again.',
     {'': passive(MEL, [trig('ROLL', chance=0.25)], [cooldown('rogues:charge', multiplier=0.0)], target=FROM_TRIGGER)}),
    ('WB4', 'catch_your_breath', 'Catch Your Breath', 'A dodge has an even chance to mend you a little (10% of your spell power). Once every 5 seconds.',
     {'': passive(MEL, [trig('ROLL', chance=0.5, caster=True)], [dict(heal(0.1), action=dict(heal(0.1)['action'], apply_to_caster=True))], 5,
                  target=FROM_TRIGGER)}),
    ('WB5', 'improved_shattering_throw', 'Improved Shattering Throw', 'Shattering Throw hits 10% harder.',
     {'': mod(MEL, 'rogues:throw', power_modifier={'power_multiplier': 0.1})}),
    ('WB6', 'bouncing_throw', 'Bouncing Throw', 'Your thrown weapon glances on to one more foe before it comes down.',
     {'': mod(MEL, 'rogues:throw', projectile_perks={'ricochet': 1})}),
    ('WB7', 'punching_throw', 'Punching Throw', 'Shattering Throw throws foes back half again as hard.',
     {'': mod(MEL, 'rogues:throw', knockback_multiply_base=0.5)}),
    ('WB8', 'improved_throw_net', 'Improved Throw Net', 'Throw Net carries 5 blocks further.',
     {'': mod(MEL, 'rogues:throw_net', range_add=5.0)}),
    ('WB9', 'ricocheting_net', 'Ricocheting Net', 'Your net spreads to catch up to two more foes close by. Still one net a cast.',
     {'': mod(MEL, 'rogues:throw_net', projectile_perks={'ricochet': 2})}),
    ('WB10', 'reinforced_nets', 'Reinforced Nets', 'Your net holds its catch 2 seconds longer.',
     {'': mod(MEL, 'rogues:throw_net', effect_duration_add=2.0)}),
    ('WB11', 'enrage', 'Enrage', 'Blows you take fill your Rage half again as fast, and while you rage you swell a little bigger.', {}),
    ('WB12', 'shockwave', 'Shockwave', 'Being hurt below a third of your health sends out a shockwave that stuns foes around you for 4 seconds. Once every 30 seconds.',
     {'': passive(MEL, [dict(trig('DAMAGE_TAKEN'), aoe_source_override='CASTER',
                            caster_conditions=[{'health_percent_above': 0.01, 'health_percent_below': 0.3}])],
                  [dict(effect('spell_engine:stun', 4), visuals={'particles': [burst('spell_engine:magic_spark', 12, GOLD, 0.3)]})], 30, range=5.0,
                  target={'type': 'AREA', 'area': {}})}),
    ('WB13', 'improved_charge', 'Improved Charge', 'Charging shakes off whatever slows or holds you.',
     {'': passive(MEL, [{'type': 'EFFECT_TICK', 'effect': {'id': 'rogues:charge'}}],
                  [{'action': {'type': 'STATUS_EFFECT', 'apply_to_caster': True, 'status_effect': {'apply_mode': 'REMOVE',
                                                                                                   'remove': {'selector': 'ALL', 'movement_impairing': True}}}}],
                  quiet=True, target=FROM_TRIGGER)}),
    ('WB14', 'long_charge', 'Long Charge', 'Charge lasts a second longer.',
     {'': mod(MEL, 'rogues:charge', effect_duration_add=1.0)}),
    ('WB15', 'concussion_blow', 'Concussion Blow', 'Your first blow after a Charge stuns its target for 2 seconds. Once every 10 seconds.',
     {'': passive(MEL, [on_cast(spell='rogues:charge', caster=False)], [effect('spell_engine:stun', 2)], 10, quiet=True,
                  deliver={'type': 'STASH_EFFECT', 'stash_effect': {'id': k('concussion_blow'), 'duration': 5.0,
                                                                   'triggers': [{'type': 'MELEE_IMPACT'}], 'consumed_next_tick': True}})}),
    ('WB16', 'improved_shout', 'Improved Shout', 'Shout carries 2 blocks further.',
     {'': mod(MEL, 'rogues:shout', range_add=2.0)}),
    ('WB17', 'battle_shout', 'Battle Shout', 'Your Shout stirs you and your friends near you to hit 20% harder for 6 seconds.',
     {'': passive(MEL, [on_cast(spell='rogues:shout', caster=False)], [effect(k('battle_shout'), 6)], quiet=True, range=12.0,
                  target={'type': 'AREA', 'area': {'include_caster': True}})}),
    ('WB18', 'challenging_shout', 'Challenging Shout', 'Everything your Shout reaches turns on you.',
     {'': append(MEL, 'rogues:shout', {'action': {'type': 'AGGRO', 'aggro': {}}})}),
    ('WB19', 'improved_mortal_strike', 'Improved Mortal Strike', 'Mortal Strike hits 10% harder.',
     {'': mod(MEL, 'rogues:mortal_strike', melee_damage_multiplier=0.1)}),
    ('WB20', 'recklessness', 'Recklessness', 'Mortal Strike leaves you reckless for 6 seconds: you hit 30% harder, and take 30% more.',
     {'': append(MEL, 'rogues:mortal_strike', effect(k('recklessness'), 6, caster=True))}),
    ('WB21', 'impaling_spikes', 'Impaling Spikes', 'Mortal Strike tears a line of stone spikes up the ground ahead, hurting for 50% of your spell power and throwing foes into the air.',
     {'': passive(MEL, [dict(on_cast(spell='rogues:mortal_strike'), aoe_source_override='CASTER')],
                  [damage(0.5), {'action': {'type': 'VELOCITY', 'velocity': {'frame': 'LOOK', 'push': {'x': 0.0, 'y': 0.8, 'z': 0.0}, 'reset_velocity': True}}}],
                  quiet=True, target=FROM_TRIGGER,
                  deliver={'type': 'CLOUD', 'clouds': [{'volume': {'radius': 0.9, 'area': {'vertical_range_multiplier': 2.0}}, 'time_to_live_seconds': 0.45,
                                                       'placement_delay_stacks': False,
                                                       'placement': {'delay_ticks': 6, 'location_offset_by_look': 1.5, 'apply_yaw': True},
                                                       'additional_placements': placements((3.0, 0, 9), (4.5, 0, 12), (6.0, 0, 15), (7.5, 0, 18)),
                                                       'spawn': {'visuals': {'particles': [burst('block_crumble', 1, None, 0.0)]}},
                                                       'client_data': {'particles': [burst('spell_engine:smoke_medium', 2, None, 0.1, 'PILLAR')]}}]})}),
    ('WB22', 'improved_last_stand', 'Improved Last Stand', 'Last Stand is ready 5 seconds sooner.',
     {'': mod(MEL, 'rogues:last_stand', cooldown_duration_deduct=5.0)}),
    ('WB23', 'juggernaut', 'Juggernaut', 'Each stack of Last Stand makes you a little bigger and a little harder to hurt.',
     {'': append(MEL, 'rogues:last_stand', effect(k('juggernaut'), 10, amp=1, cap=4, add=True))}),
    ('WB24', 'revenge', 'Revenge', 'While Last Stand holds, each blow you take or turn aside quickens your swings for 3 seconds, up to three times over.',
     {'': passive(MEL, [dict(trig('DAMAGE_TAKEN', caster=True), caster_conditions=has_effect('rogues:last_stand'),
                             damage={'damage_type': '!#minecraft:bypasses_armor'}),
                        dict(trig('SHIELD_BLOCK', caster=True), caster_conditions=has_effect('rogues:last_stand'))],
                  [effect(k('revenge'), 3, amp=1, cap=2, add=True, caster=True)], target=FROM_TRIGGER)}),
]

# The effects the upgrades lay (SpellUpgradeEffects): name, icon colour, icon shape.
# ---- Paladin and Cleric (Paladins & Priests shipped unchanged, P1) ----------------------------------------------------
# Rows that ride our own gifts (Lay on Hands, Smite, Shield of Faith, Judgment, the Aura, the Healer's prayers, Sanctify)
# are Java (HolyUpgrades): their spell dict is empty. The rest ride Paladins & Priests' own spells.
H = 'healing'
HOLY = COLOURS['healing']
holy_spark = [burst('spell_engine:magic_spark', 15, HOLY, 0.25)]
REMOVE_SLOWS = {'action': {'type': 'STATUS_EFFECT', 'status_effect': {'apply_mode': 'REMOVE', 'remove': {'selector': 'ALL', 'movement_impairing': True}}}}

PALADIN = [
    ('PA1', 'redoubt', 'Redoubt', 'Each blow you parry or block hardens you: more armour for 8 seconds, up to three times over.',
     {'': passive(H, [trig('SHIELD_BLOCK', caster=True)], [effect(k('redoubt'), 8, amp=1, cap=2, add=True)], target=FROM_TRIGGER)}),
    ('PA2', 'vengeance', 'Vengeance', 'Each critical blow you land makes you hit harder (5% a stack, up to three) for 8 seconds.',
     {'': passive(H, [{'type': 'MELEE_IMPACT', 'melee': {'critical': True}},
                      {'type': 'SPELL_IMPACT_SPECIFIC', 'spell': {'archetype': 'MELEE', 'type': 'ACTIVE'}, 'impact': {'critical': True}}],
                  [effect(k('vengeance'), 8, amp=1, cap=2, add=True, caster=True)], quiet=True, target=FROM_TRIGGER)}),
    ('PA3', 'conviction', 'Conviction', 'A dodge has a 1 in 4 chance to give you back a smite spent today, or, with all your smites in hand, some of your Lay on Hands. Once every 10 seconds.',
     {'': passive(H, [trig('ROLL', chance=0.25)], [custom(k('conviction'))], 10, target=FROM_TRIGGER)}),
    ('PA4', 'blessing_of_freedom', 'Blessing of Freedom', 'A dodge shakes off whatever slows or holds you.',
     {'': passive(H, [trig('ROLL')], [REMOVE_SLOWS], quiet=True, target=FROM_TRIGGER)}),
    ('PA5', 'improved_lay_on_hands', 'Improved Lay on Hands', 'Lay on Hands mends 10% more for the same from your pool.', {}),
    ('PA6', 'divine_strength', 'Divine Strength', 'Whoever your Lay on Hands mends is stronger for 8 seconds.', {}),
    ('PA7', 'cleanse', 'Cleanse', 'Lay on Hands also weakens one harmful thing on whoever it mends (a level off it, or gone if it was the last).', {}),
    ('PA9', 'seal_of_wrath', 'Seal of Wrath', 'Your smites hit 20% harder.', {}),
    ('PA10', 'seal_of_light', 'Seal of Light', 'Each smite you land mends you by a quarter of what it added.', {}),
    ('PA11', 'ardent_defender', 'Ardent Defender', 'Hurt below a third of your health, you gain golden hearts (four) for a minute. Once a minute.',
     {'': passive(H, [dict(trig('DAMAGE_TAKEN', caster=True), caster_conditions=[{'health_percent_above': 0.01, 'health_percent_below': 0.3}])],
                  [dict(effect('minecraft:absorption', 60, amp=3), visuals={'particles': [burst('spell_engine:magic_spark', 30, HOLY, 0.2, 'CIRCLE')]})],
                  60, target=FROM_TRIGGER)}),
    ('PA13', 'improved_shield_of_faith', 'Improved Shield of Faith', 'Your Shield of Faith holds 20 seconds longer.', {}),
    ('PA14', 'pursuit_of_justice', 'Pursuit of Justice', 'Laying a Shield of Faith quickens you and your friend for 4 seconds.', {}),
    ('PA15', 'blessed_protection', 'Blessed Protection', 'Your Shield of Faith soaks one more blow.', {}),
    ('PA16', 'improved_judgment', 'Improved Judgment', 'Justice\'s Judgment adds 10% more to a smite on a lawbreaker.', {}),
    ('PA17', 'empowered_judgment', 'Empowered Judgment', 'Justice\'s Judgment adds 20% more again to a smite on a lawbreaker.', {}),
    ('PA21', 'protective_banner', 'Protective Banner', 'You and your friends in your aura take 10% less from every blow.', {}),
    ('PA22', 'improved_immolation', 'Improved Immolation', 'Immolation reaches a block further.',
     {'': mod(H, 'paladins:immolation', range_add=1.0)}),
    ('PA23', 'condemn', 'Condemn', 'Immolation drags the foes it burns towards you.',
     {'': append(H, 'paladins:immolation', {'action': {'type': 'VELOCITY', 'velocity': {'frame': 'ORIGIN', 'push': {'x': 0.0, 'y': 0.15, 'z': -0.8},
                                                                                        'reset_velocity': True, 'intent': 'HARMFUL'}}})}),
    ('PA24', 'consecration', 'Consecration', 'Immolation leaves the ground round you holy for 5 seconds: foes standing on it take 20% of your spell power each second.',
     {'': passive(H, [dict(on_cast(spell='paladins:immolation'), aoe_source_override='CASTER')], [damage(0.2, 0.0)], quiet=True, target=FROM_TRIGGER,
                  deliver=pool(3.0, 5, [burst('spell_engine:magic_spark', 2, HOLY, 0.05, 'PILLAR')], every=20))}),
]

CLERIC = [
    ('CL1', 'healing_focus', 'Healing Focus', 'Whoever your healing reaches heals better (a stack each, up to five) for 5 seconds: your holy spells and your healing prayers alike.',
     {'': passive(H, [{'type': 'SPELL_IMPACT_SPECIFIC', 'spell': {'type': 'ACTIVE'}, 'impact': {'impact_type': 'HEAL'}}],
                  [effect(k('healing_focus'), 5, amp=1, cap=4, add=True)], quiet=True, target=FROM_TRIGGER)}),
    ('CL2', 'incanters_cadence', "Incanters' Cadence", 'Your spells landing have an even chance to quicken your casting (a stack each, up to three) for 8 seconds.',
     {'': passive(A, [{'type': 'SPELL_IMPACT_SPECIFIC', 'target_override': 'CASTER', 'chance': 0.5, 'spell': {'type': 'ACTIVE'}, 'impact': {'impact_type': 'DAMAGE'}}],
                  [effect(k('incanters_cadence'), 8, amp=1, cap=2, add=True)], 1, quiet=True, target=FROM_TRIGGER)}),
    ('CL3', 'fade', 'Fade', 'A dodge makes the foes after you lose you for a moment: they turn on whoever else is closest. Once every 10 seconds.',
     {'': passive(H, [trig('ROLL')], [custom(k('fade'))], 10, target=FROM_TRIGGER)}),
    ('CL5', 'improved_holy_light', 'Improved Holy Light', 'Holy Light is ready 2 seconds sooner.',
     {'': mod(H, 'paladins:holy_beam', cooldown_duration_deduct=2.0)}),
    ('CL6', 'graceful_channeling', 'Graceful Channeling', 'Holy Light pours out twice more before it ends.',
     {'': mod(H, 'paladins:holy_beam', channel_ticks_add=2)}),
    ('CL7', 'searing_light', 'Searing Light', 'Holy Light hits 10% harder and sets the foes it burns alight.',
     {'': mod(H, 'paladins:holy_beam', power_modifier={'power_multiplier': 0.1}, mutate_impacts='APPEND',
              impacts=[{'action': {'type': 'FIRE', 'fire': {'duration': 3.0}}}])}),
    ('CL8', 'improved_levitate', 'Improved Levitate', 'Levitate holds you up 2 seconds longer.',
     {'': mod(H, 'paladins:levitate', effect_duration_add=2.0)}),
    ('CL9', 'uplift', 'Uplift', 'Levitate lifts your friends near you too.',
     {'': passive(H, [dict(on_cast(spell='paladins:levitate', caster=False), aoe_source_override='CASTER')],
                  [{'action': {'type': 'VELOCITY', 'velocity': {'frame': 'LOOK', 'push': {'x': 0.0, 'y': 0.15, 'z': 0.0}, 'reset_velocity': True,
                                                                'intent': 'HELPFUL'}}},
                   effect('paladins:levitate', 5)], quiet=True, range=4.0, target={'type': 'AREA', 'area': {}})}),
    ('CL10', 'serenity', 'Serenity', 'While you channel Levitate you grow calm: each stack, up to four, takes 5% off every blow on you, for 6 seconds.',
     {'': append(H, 'paladins:levitate', effect(k('serenity'), 6, amp=1, cap=3, add=True, caster=True))}),
    ('CL11', 'pain_suppression', 'Pain Suppression', 'Healing someone below a third of their health eases their pain: they take a fifth less from every blow for 30 seconds.',
     {'': passive(H, [{'type': 'SPELL_IMPACT_SPECIFIC', 'stage': 'PRE', 'target_conditions': [{'health_percent_above': 0.01, 'health_percent_below': 0.3}],
                       'spell': {'type': 'ACTIVE'}, 'impact': {'impact_type': 'HEAL'}}],
                  [dict(effect(k('pain_suppression'), 30), visuals={'particles': holy_spark})], quiet=True, target=FROM_TRIGGER)}),
    ('CL12', 'celestial_orbs', 'Celestial Orbs', 'Your heals and your spells\' critical hits call three orbs of light round you for 30 seconds; each strikes back at whoever hits you, for half your healing power.',
     {'': passive(H, [{'type': 'SPELL_IMPACT_SPECIFIC', 'target_override': 'CASTER', 'spell': {'type': 'ACTIVE'}, 'impact': {'impact_type': 'HEAL'}},
                      {'type': 'SPELL_IMPACT_SPECIFIC', 'target_override': 'CASTER', 'spell': {'type': 'ACTIVE'}, 'impact': {'critical': True}}],
                  [effect(k('celestial_orbs'), 30, amp=2)], 10, quiet=True, target=FROM_TRIGGER)}),
    ('CL13', 'improved_healing_prayers', 'Improved Healing Prayers', 'Your Healer\'s prayers mend 10% more.', {}),
    ('CL14', 'mass_dispel', 'Mass Dispel', 'Sanctuary takes one harmful thing off each friend in its circle as you call it.', {}),
    ('CL15', 'sheltering_light', 'Sheltering Light', 'Sanctuary wraps each friend in its circle in golden hearts (two) for 6 seconds as you call it.', {}),
    ('CL16', 'improved_penance', 'Improved Penance', 'What Penance leaves lasts 2 seconds longer.',
     {'': mod(H, 'paladins:penance', effect_duration_add=2.0)}),
    ('CL17', 'hysteria', 'Hysteria', 'Penance\'s bolts stir your friends near the foe: quicker swings, draws and casting (a stack each, up to three) for 5 seconds.',
     {'': append(H, 'paladins:penance', effect(k('hysteria'), 5, amp=1, cap=2, add=True))}),
    ('CL18', 'chastise', 'Chastise', 'Penance\'s bolts leave the foe more open: it takes 5% more from everything (a stack each, up to three) for 5 seconds.',
     {'': append(H, 'paladins:penance', effect(k('chastise'), 5, amp=1, cap=2, add=True))}),
    ('CL19', 'improved_sanctify', 'Improved Sanctify', 'Your holy ground lasts 20 seconds longer.', {}),
    ('CL20', 'cleansing_light', 'Cleansing Light', 'Your holy ground also takes a harmful thing off each friend it mends.', {}),
    ('CL21', 'empowered_ground', 'Empowered Ground', 'Your holy ground mends half again as much.', {}),
    ('CL22', 'improved_barrier', 'Improved Barrier', 'Barrier is ready 5 seconds sooner.',
     {'': mod(H, 'paladins:barrier', cooldown_duration_deduct=5.0)}),
    ('CL23', 'sacred_refuge', 'Sacred Refuge', 'While your Barrier stands (10 seconds), the ground inside it mends friends for 10% of your spell power and takes a harmful thing off them every 2 seconds.',
     {'': passive(H, [dict(on_cast(spell='paladins:barrier'), aoe_source_override='CASTER')], [heal(0.1), cleanse_one()], quiet=True, target=FROM_TRIGGER,
                  deliver=pool(4.0, 10, [burst('spell_engine:magic_spark', 2, HOLY, 0.05, 'PILLAR')], every=40))}),
    ('CL24', 'lasting_barrier', 'Lasting Barrier', 'Barrier stands 4 seconds longer.',
     {'': mod(H, 'paladins:barrier', spawn_duration_add=4.0)}),
    # the holy staff (Paladins & Priests' holy staff spell, Holy Shock), on both holy classes
    ('WE34', 'holy_staff_specialisation', 'Holy Staff Specialisation', 'Holy Shock is ready a second sooner (a third of its wait).',
     {'': mod(H, 'paladins:holy_shock', cooldown_duration_deduct=1.0)}),
    ('WE35', 'improved_holy_shock', 'Improved Holy Shock', 'Holy Shock mends and burns 20% more.',
     {'': mod(H, 'paladins:holy_shock', power_modifier={'power_multiplier': 0.2})}),
    ('WE36', 'holy_blast', 'Holy Blast', 'Holy Shock bursts where it burns a foe, hurting foes close by for 40% of your spell power.',
     {'': passive(H, [on_hit(spell='paladins:holy_shock', caster=False)], [damage(0.4, centre=False)], 1, quiet=True, target=FROM_TRIGGER,
                  area_impact=blast(2.5, [burst('spell_engine:magic_spark', 25, HOLY, 0.4), ring(HOLY)], 'minecraft:entity.generic.explode'))}),
]

# Paladins & Priests' own spells, learned on the trees (Andy, 2026-12-02: "Yes, both", the ones like our gifts too):
# (key, spell id, classes, row, column, its tier there, name, what it does in our words)
LEARN = [
    ('pp_flash_heal', 'paladins:flash_heal', ['PALADIN'], 0, 0, 2, 'Flash Heal', 'Paladins & Priests\' quick heal on you or a friend, beside your own Lay on Hands.'),
    ('pp_blessed_strikes', 'paladins:blessed_strikes', ['PALADIN'], 1, 0, 2, 'Blessed Strikes', 'Paladins & Priests\': bless your weapon; your next blows each spend a blessing for holy harm. Beside your Smite.'),
    ('pp_divine_protection', 'paladins:divine_protection', ['PALADIN'], 2, 4, 3, 'Divine Protection', 'Paladins & Priests\': the next few blows on you are turned aside. Beside your Shield of Faith.'),
    ('pp_battle_banner', 'paladins:battle_banner', ['PALADIN'], 3, 3, 4, 'Battle Banner', 'Paladins & Priests\': plant a banner; you and friends near it swing faster and stand firmer. Beside your Aura.'),
    ('pp_judgement', 'paladins:judgement', ['PALADIN'], 4, 3, 3, 'Judgement', 'Paladins & Priests\': a hammer of light falls on your foe and those round it, stunning them. Beside your oath.'),
    ('pp_immolation', 'paladins:immolation', ['PALADIN'], 5, 3, 4, 'Immolation', 'Paladins & Priests\': burst into holy fire, burning foes round you and mending friends.'),
    ('pp_circle_of_healing', 'paladins:circle_of_healing', ['CLERIC'], 4, 0, 3, 'Circle of Healing', 'Paladins & Priests\': mend yourself and friends round you. Beside your Healer\'s prayers.'),
    ('pp_lightwell', 'paladins:lightwell', ['CLERIC'], 2, 4, 4, 'Lightwell', 'Paladins & Priests\': raise a well of light that mends the wounded near it. Beside your Sanctify.'),
    ('pp_holy_beam', 'paladins:holy_beam', ['CLERIC'], 8, 0, 2, 'Holy Light', 'Paladins & Priests\': a beam of light that mends friends and burns foes while you hold it.'),
    ('pp_levitate', 'paladins:levitate', ['CLERIC'], 8, 1, 2, 'Levitate', 'Paladins & Priests\': rise on holy light, then drift gently down.'),
    ('pp_penance', 'paladins:penance', ['CLERIC'], 8, 3, 3, 'Penance', 'Paladins & Priests\': three holy bolts at a foe, each shielding friends near it.'),
    ('pp_barrier', 'paladins:barrier', ['CLERIC'], 8, 4, 4, 'Barrier', 'Paladins & Priests\': raise a dome that keeps out arrows, spells and foes.'),
]
LEARN_LEVEL = {0: 1, 1: 3, 2: 5, 3: 9, 4: 13}

PALADIN_PLAN = [
    (10, ('pair', 'PA1', 'PA2', 1, [])), (11, ('pair', 'PA3', 'PA4', 2, [])),
    (12, ('spell', 'PA5', None, 1)),                 # Lay on Hands: every Paladin's from the start
    (13, ('spell', 'PA8', 'pal_smite', 3)),          # Improved Blessed Strikes was left unticked: the seals need the Smite
    (14, ('spell', 'PA13', 'pal_shield', 5)),
    (15, ('spell', 'PA16', 'pal_oath', 10)),         # Judgement of Command was left unticked
    (16, ('one', 'PA11', 3, [])),                    # its partner, Divine Hammer, was left unticked
    (17, ('spell', 'PA19', 'pal_aura', 8)),          # only Protective Banner was ticked under the Aura
    (18, ('spell', 'PA22', 'pp_immolation', 13)),
]
CLERIC_PLAN = [
    (10, ('one', 'CL1', 1, [])),                     # its partner, Incanters' Cadence, went to the Mage
    (11, ('one', 'CL3', 2, [])),                     # Divine Favor was left unticked
    (12, ('spell', 'CL5', 'pp_holy_beam', 5)), (13, ('spell', 'CL8', 'pp_levitate', 5)),
    (14, ('pair', 'CL11', 'CL12', 3, [])),
    (15, ('spell', 'CL13', 'cle_healer', 10)), (16, ('spell', 'CL16', 'pp_penance', 9)),
    (17, ('spell', 'CL19', 'cle_sanctify', 5)), (18, ('spell', 'CL22', 'pp_barrier', 13)),
]
HOLY_STAFF_PLAN = [(19, ('spell', 'WE34', None, 1))]


# ---- weapon skills (Weapon Forms, Strength: anyone) ------------------------------------------------------------------
# The RPG Series' weapon skills every melee weapon carries (forms/WeaponSkills), and the bow and crossbow. Perks on the
# skill web, not a class tree: (pick id, our key, name, what it does, spells, icon item). Each pair shuts the other
# (Skills.FORKS).
M = 'melee'
RG = 'ranged'
BOW = '#minecraft:enchantable/bow'
CROSSBOW = '#minecraft:enchantable/crossbow'
WEAPON = [
    ('WE1', 'frequent_strikes', 'Frequent Strikes', 'Swift Strikes (swords and other blades) is ready 3 seconds sooner.',
     {'': mod(M, 'rpg_series:swift_strikes', cooldown_duration_deduct=3.0)}, 'minecraft:clock'),
    ('WE2', 'keen_edge', 'Keen Edge', 'Swift Strikes (swords and other blades) cuts 10% harder.',
     {'': mod(M, 'rpg_series:swift_strikes', melee_damage_multiplier=0.1)}, 'minecraft:iron_sword'),
    ('WE3', 'relentless_flurry', 'Relentless Flurry', 'Flurry (claymores and greatswords) swings once more.',
     {'': mod(M, 'rpg_series:flurry', channel_ticks_add=1)}, 'minecraft:netherite_sword'),
    ('WE4', 'frenzied_strikes', 'Frenzied Strikes', 'Each Flurry swing that lands makes you hit harder for a second, up to four times over.',
     {'': append(M, 'rpg_series:flurry', effect(k('frenzied_strikes'), 1, amp=1, cap=3, add=True, caster=True))}, 'minecraft:blaze_powder'),
    ('WE5', 'whirlwind_mastery', 'Whirlwind Mastery', 'Whirlwind (battleaxes, double axes, war axes) hits 20% harder.',
     {'': mod(M, 'rpg_series:whirlwind', power_modifier={'power_multiplier': 0.2})}, 'minecraft:iron_axe'),
    ('WE6', 'hamstring', 'Hamstring', 'Whirlwind has a 1 in 5 chance to hold what it cuts in place for 3 seconds.',
     {'': append(M, 'rpg_series:whirlwind', dict(effect('spell_engine:immobilize', 3), chance=0.2))}, 'minecraft:lead'),
    ('WE7', 'aftershock', 'Aftershock', 'Ground Slam (warhammers and mauls) has an even chance to stun what it hits for 2 seconds.',
     {'': append(M, 'rpg_series:ground_slam', dict(effect('spell_engine:stun', 2), chance=0.5))}, 'minecraft:mace'),
    ('WE8', 'punishment', 'Punishment', 'Ground Slam has an even chance to make your next melee blow within 5 seconds land half again as hard.',
     {'': passive(M, [on_cast(spell='rpg_series:ground_slam', chance=0.5)], None, quiet=True, target=FROM_TRIGGER,
                  deliver={'type': 'STASH_EFFECT', 'stash_effect': {'id': k('punishment'), 'duration': 5.0,
                                                                   'triggers': [{'type': 'MELEE_IMPACT'}], 'consumed_next_tick': True}})}, 'minecraft:anvil'),
    ('WE9', 'full_thrust', 'Full Thrust', 'Thrust (halberds, glaives, rapiers) carries you further forward.',
     {'': mod(M, 'rpg_series:thrust', melee_momentum_add=1.0)}, 'minecraft:feather'),
    ('WE10', 'impaling_thrust', 'Impaling Thrust', 'Thrust hits 20% harder.',
     {'': mod(M, 'rpg_series:thrust', melee_damage_multiplier=0.2)}, 'minecraft:pointed_dripstone'),
    ('WE11', 'pierce', 'Pierce', 'Impale (spears, lances, javelins) passes through three foes. It is still your own spear that flies.',
     {'': mod(M, 'rpg_series:impale', projectile_perks={'pierce': 3})}, 'minecraft:trident'),
    ('WE12', 'pin_down', 'Pin Down', 'Impale pins its target: nailed to a wall behind it for 4 seconds, or held where it stands for 3.',
     {'': append(M, 'rpg_series:impale', custom(k('pin_down')))}, 'minecraft:tripwire_hook'),
    ('WE13', 'evasive_swipe', 'Evasive Swipe', 'The first moment of a Swipe (scythes, sickles, claws), nothing can touch you.',
     {'': passive(M, [on_cast(spell='rpg_series:swipe')], [effect(k('phase_shift'), 0.4)], quiet=True, target=FROM_TRIGGER)}, 'minecraft:phantom_membrane'),
    ('WE14', 'sequential_swipes', 'Sequential Swipes', 'Each Swipe that lands has a 1 in 5 chance to make Swipe ready again.',
     {'': passive(M, [dict(on_hit(spell='rpg_series:swipe', chance=0.2, caster=True, cap=1))], [cooldown('rpg_series:swipe', multiplier=0.0)],
                  quiet=True, target=FROM_TRIGGER)}, 'minecraft:repeater'),
    ('WE15', 'ricochet', 'Ricochet', 'Each knife of your Fan of Knives (daggers and knives) glances on to one more foe.',
     {'': mod(M, 'rpg_series:fan_of_knives', projectile_perks={'ricochet': 1})}, 'minecraft:slime_ball'),
    ('WE16', 'expanded_fan', 'Expanded Fan', 'Fan of Knives throws up to four of your own knives instead of three. Only knives you carry fly.',
     {'': mod(M, 'rpg_series:fan_of_knives', projectile_launch={'velocity': 0.0, 'extra_launch_count': 1, 'extra_launch_delay': 0})}, 'minecraft:iron_ingot'),
    ('WE17', 'challenging_blow', 'Challenging Blow', 'Smash (maces, flails, clubs, quarterstaffs) has an even chance to turn what it hits on you.',
     {'': append(M, 'rpg_series:smash', {'chance': 0.5, 'action': {'type': 'AGGRO', 'aggro': {}}})}, 'minecraft:goat_horn'),
    ('WE18', 'shatter', 'Shatter', 'Smash cracks the foe\'s armour (a third weaker) for 6 seconds.',
     {'': append(M, 'rpg_series:smash', effect(k('fracture'), 6))}, 'minecraft:cracked_stone_bricks'),
    ('WE19', 'wide_cleave', 'Wide Cleave', 'Cleave (cleavers, hatchets, axes) reaches half a block further.',
     {'': mod(M, 'rpg_series:cleave', range_add=0.5)}, 'minecraft:stone_axe'),
    ('WE20', 'hot_hatchet', 'Hot Hatchet', 'Cleave is ready 2 seconds sooner.',
     {'': mod(M, 'rpg_series:cleave', cooldown_duration_deduct=2.0)}, 'minecraft:magma_cream'),
    ('WE21', 'dazing_arrow', 'Dazing Arrow', 'Arrows from a bow have a 1 in 4 chance to slow what they hit for 3 seconds. Once every 3 seconds.',
     {'': passive(RG, [dict(trig('ARROW_IMPACT', chance=0.25), weapon_condition=BOW)], [effect('minecraft:slowness', 3, amp=1)], 3, target=FROM_TRIGGER)},
     'minecraft:cobweb'),
    ('WE22', 'poison_arrow', 'Poison Arrow', 'Arrows from a bow have a 1 in 4 chance to poison what they hit for 4 seconds. Once every 3 seconds.',
     {'': passive(RG, [dict(trig('ARROW_IMPACT', chance=0.25), weapon_condition=BOW)], [effect('minecraft:poison', 4)], 3, target=FROM_TRIGGER)},
     'minecraft:spider_eye'),
    ('WE23', 'weakening_bolt', 'Weakening Bolt', 'Crossbow bolts have a 1 in 4 chance to weaken what they hit for 4 seconds. Once every 3 seconds.',
     {'': passive(RG, [dict(trig('ARROW_IMPACT', chance=0.25), weapon_condition=CROSSBOW)], [effect('minecraft:weakness', 4)], 3, target=FROM_TRIGGER)},
     'minecraft:fermented_spider_eye'),
    ('WE24', 'fuse_bolt', 'Fuse Bolt', 'Crossbow bolts have a 1 in 5 chance to burst where they hit, hurting foes close by for 60% of your spell power. Once every 3 seconds.',
     {'': passive(RG, [dict(trig('ARROW_IMPACT', chance=0.2), weapon_condition=CROSSBOW)], [damage(0.6)], 3, target=FROM_TRIGGER,
                  area_impact=blast(2.5, [burst('spell_engine:smoke_medium', 10, None, 0.2), burst('spell_engine:magic_spark', 15, GOLD, 0.4)],
                                    'minecraft:entity.generic.explode'))}, 'minecraft:tnt'),
]
WEAPON_JAVA = os.path.join(ROOT, 'kingdoms/src/main/java/com/jaymoskingdoms/player/skills/WeaponUpgradePerks.java')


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
    'rhythm': ("Hunter's Rhythm", 0xC8E08C, 'up'),
    'tactical_maneuver': ('Tactical Maneuver', 0x99CCFF, 'up'),
    'supercharge': ('Supercharge', 0xFFD966, 'star'),
    'deflection': ('Deflection', 0xDDDDDD, 'shield'),
    'fracture': ('Fracture', 0xFF6666, 'crack'),
    'side_step': ('Sidestep', 0x99CCFF, 'ghost'),
    'opportunist': ('Opportunist', 0xFFCC66, 'star'),
    'smoke_screen': ('Smoke Screen', 0x999999, 'ghost'),
    'fleet_footed': ('Fleet Footed', 0x33CCFF, 'up'),
    'cloak_of_shadows': ('Cloak of Shadows', 0x553366, 'shield'),
    'ambush': ("Shadow's Edge", 0x99CC66, 'star'),
    'killing_spree': ('Killing Spree', 0xFFCC66, 'up'),
    'vitality': ('Vitality', 0x99CCFF, 'ghost'),
    'concussion_blow': ('Concussion Blow', 0xFFCC66, 'star'),
    'battle_shout': ('Battle Shout', 0xFF9933, 'up'),
    'recklessness': ('Recklessness', 0xCC0000, 'crack'),
    'juggernaut': ('Juggernaut', 0xCC6600, 'shield'),
    'revenge': ('Revenge', 0xFF6633, 'up'),
    'redoubt': ('Redoubt', 0xFFE9A0, 'shield'),
    'vengeance': ('Vengeance', 0xFFD24D, 'up'),
    'healing_focus': ('Healing Focus', 0xFFF2A6, 'up'),
    'incanters_cadence': ("Incanters' Cadence", 0xD0B8FF, 'up'),
    'serenity': ('Serenity', 0xFFF2A6, 'shield'),
    'pain_suppression': ('Pain Suppression', 0xFFFFFF, 'shield'),
    'celestial_orbs': ('Celestial Orbs', 0xFFF2A6, 'star'),
    'hysteria': ('Hysteria', 0xFFB347, 'up'),
    'chastise': ('Chastise', 0xFFE9A0, 'crack'),
    'frenzied_strikes': ('Frenzied Strikes', 0xFF7744, 'up'),
    'punishment': ('Punishment', 0xFFCC66, 'star'),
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
# Each class's plan: (row, entry). Entries:
#   ('pair', id, id, tier, needs)   a passive pair at columns 1 and 3, one or the other
#   ('one', id, tier, needs)        a passive with no partner (its pair went to another class, or was left unticked)
#   ('spell', first id, spell perk key, the spell's level on the tree)   Improved (col 2), then its two upgrades (cols 1, 3)
# A row shared by two classes' trees (a spell both cast) sits on the same row in each.
TIER_LEVEL = {1: 3, 2: 8, 3: 14}
TIER_COST = {1: 1, 2: 1, 3: 2}
MAX_LEVEL = 25


class Node:
    def __init__(self, rid, key, classes, row, col, level, cost, requires, forks):
        self.rid, self.key, self.classes, self.row, self.col = rid, key, classes, row, col
        self.level, self.cost, self.requires, self.forks = min(level, MAX_LEVEL), cost, requires, forks


def nodes_of(rows, classes, plan):
    by = {r[0]: 'up_' + r[1] for r in rows}
    out = []

    def bump(rid, step):
        head = rid.rstrip('0123456789')
        return f'{head}{int(rid[len(head):]) + step}'

    for row, entry in plan:
        kind = entry[0]
        if kind == 'pair':
            _, i1, i2, tier, needs = entry
            out.append(Node(i1, by[i1], classes, row, 1, TIER_LEVEL[tier], TIER_COST[tier], list(needs), [by[i2]]))
            out.append(Node(i2, by[i2], classes, row, 3, TIER_LEVEL[tier], TIER_COST[tier], list(needs), [by[i1]]))
        elif kind == 'one':
            _, i1, tier, needs = entry
            out.append(Node(i1, by[i1], classes, row, 2, TIER_LEVEL[tier], TIER_COST[tier], list(needs), []))
        else:
            # an Improved node, then its two upgrades; any of the three Andy left unticked is left out (the upgrades then
            # need the spell itself, and one left alone shuts nothing)
            _, i1, perk, level = entry
            imp, m1, m2 = by.get(i1), by.get(bump(i1, 1)), by.get(bump(i1, 2))
            first = [perk] if perk else []
            if imp:
                out.append(Node(i1, imp, classes, row, 2, level + 1, 1, first, []))
            need = [imp] if imp else first
            if m1:
                out.append(Node(bump(i1, 1), m1, classes, row, 1, level + 3, 1, need, [m2] if m2 else []))
            if m2:
                out.append(Node(bump(i1, 2), m2, classes, row, 3, level + 3, 1, need, [m1] if m1 else []))
    return out


def mage_plan():
    plan = []
    row = 12  # below the Mage's own nodes (spells 1-6, storage 7, extras 8, crossroads 10)
    for p, spells in (('AR', ['arcane_missile', 'arcane_explosion', 'arcane_beam', 'arcane_barrage', 'arcane_blink', 'arcane_evocation']),
                      ('FI', ['fire_breath', 'fire_slash', 'fire_meteor', 'fire_storm', 'fire_wall', 'fire_hydra']),
                      ('FR', ['frost_nova', 'frost_spikes', 'frost_shield', 'frost_lance', 'frost_blizzard', 'frost_elemental'])):
        # a school's passives need one of its spells first (Arcane Missile, Fire Breath, Frost Nova)
        first = [spells[0]]
        plan += [(row, ('pair', f'{p}1', f'{p}2', 1, first)), (row + 1, ('pair', f'{p}3', f'{p}4', 2, first)),
                 (row + 2, ('spell', f'{p}5', spells[0], 5)), (row + 3, ('spell', f'{p}8', spells[1], 5)),
                 (row + 4, ('pair', f'{p}11', f'{p}12', 3, first))]
        for n, s in enumerate(spells[2:]):
            plan.append((row + 5 + n, ('spell', f'{p}{13 + 3 * n}', s, [9, 9, 13, 13][n])))
        row += 9
    # the staffs' bolts need no perk: any Mage casts them
    for i in (25, 28, 31):
        plan.append((row, ('spell', f'WE{i}', None, 1)))
        row += 1
    return plan


RANGER_PLAN = [
    (9, ('spell', 'WB8', 'throw_net', 8)),          # shared with the Warlord (row 9 on both)
    (10, ('pair', 'RA1', 'RA2', 1, [])), (11, ('pair', 'RA3', 'RA4', 2, [])),
    (12, ('spell', 'RA5', 'power_shot', 5)), (13, ('spell', 'RA8', 'entangling_roots', 5)),
    (14, ('spell', 'TH16', 'bear_trap', 9)),        # shared with the Thief (row 14 on both)
    (15, ('pair', 'RA11', 'RA12', 3, [])),
    (16, ('spell', 'RA13', 'barrage', 9)), (17, ('spell', 'RA16', 'spirit_wolf', 9)),
    (18, ('spell', 'RA19', 'rain_of_arrows', 13)), (19, ('spell', 'RA22', 'magic_arrow', 13)),
]
THIEF_PLAN = [
    (8, ('pair', 'TH1', 'TH2', 1, [])), (9, ('pair', 'TH3', 'TH4', 2, [])),
    (10, ('spell', 'TH5', 'shock_powder', 5)), (11, ('spell', 'TH8', 'slice_and_dice', 5)),
    (12, ('one', 'TH12', 3, [])),                    # its partner, Cheat Death, was left unticked
    (13, ('spell', 'TH13', 'shadow_step', 9)),
    (15, ('spell', 'TH19', 'vanish', 13)), (16, ('spell', 'TH22', 'mutilate', 13)),
]
WARLORD_PLAN = [
    (10, ('one', 'WB2', 1, [])), (11, ('one', 'WB4', 2, [])),
    (12, ('spell', 'WB16', 'shout', 5)),
    (13, ('spell', 'WB19', 'mortal_strike', 13)),   # shared with the Brute (row 13 on both)
]
BRUTE_PLAN = [
    (9, ('one', 'WB1', 1, [])), (10, ('one', 'WB3', 2, [])),
    (11, ('spell', 'WB5', 'throw', 5)), (12, ('spell', 'WB13', 'warrior_charge', 8)),
    (14, ('pair', 'WB11', 'WB12', 3, [])),
    (15, ('spell', 'WB22', 'warrior_last_stand', 20)),
]


# ---- output ---------------------------------------------------------------------------------------------------------


def write_weapon_perks():
    """The weapon upgrades' perks: their enum entries in Skills (between the markers, last so no ordinal moves) and the
    class that ties each to its spell, the perk it shuts and its picture."""
    skills_path = os.path.join(ROOT, 'kingdoms/src/main/java/com/jaymoskingdoms/player/skills/Skills.java')
    src = open(skills_path).read()
    start, end = '\t\t// <weapon-upgrades> (tools/gen_spell_upgrades.py)\n', '\t\t// </weapon-upgrades>\n'
    entries = []
    for i, (rid, key, name, desc, spells, item) in enumerate(WEAPON):
        # (always a comma: perks added later follow the end marker, and the last of those ends the list)
        entries.append(f'\t\tWE_{key.upper()}(Pillar.STRENGTH, 1, 1, 4, {24 + i // 3}, {i % 3}), // {rid}\n')
    a, b = src.index(start), src.index(end)
    src = src[:a + len(start)] + ''.join(entries) + src[b:]
    open(skills_path, 'w').write(src)
    rows = []
    for i, (rid, key, name, desc, spells, item) in enumerate(WEAPON):
        partner = WEAPON[i + 1 if i % 2 == 0 else i - 1][1]
        rows.append(f'\t\tnew Row(Perk.WE_{key.upper()}, "{NS}:up_{key}", Perk.WE_{partner.upper()}, "{item}"), // {rid}')
    java = f"""package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.player.skills.Skills.Perk;
import java.util.List;

/**
 * Generated by {{@code tools/gen_spell_upgrades.py}}: do not edit by hand. The weapon skills' upgrades (Andy's Skill Tree
 * picks, WE1-24) as perks on Strength's Weapon Forms, for anyone: each perk's Spell Engine spell (handed over with the
 * spells learned, {{@link Learnables}}), the perk of its pair it shuts ({{@link Skills.Progress#blocked}}), and its picture.
 */
public final class WeaponUpgradePerks {{
	/** A perk, its spell, the other of its pair, and its picture (an item id). */
	public record Row(Perk perk, String spell, Perk fork, String icon) {{
	}}

	public static final List<Row> ROWS = List.of(
{chr(10).join(rows)[:-len(' // ' + WEAPON[-1][0])].rstrip(',')} // {WEAPON[-1][0]}
	);

	private WeaponUpgradePerks() {{
	}}

	/** The perk {{@code perk}} shuts (the other of its pair), or null. */
	public static @org.jspecify.annotations.Nullable Perk fork(Perk perk) {{
		for (Row row : ROWS) {{
			if (row.perk() == perk) {{
				return row.fork();
			}}
		}}
		return null;
	}}
}}
"""
    open(WEAPON_JAVA, 'w').write(java)


def write():
    tables = [(MAGE, nodes_of(MAGE, ['MAGE'], mage_plan())),
              (RANGER, nodes_of(RANGER + THIEF + WARRIOR, ['RANGER'], [e for e in RANGER_PLAN if e[1][1].startswith('RA')])),
              (THIEF, nodes_of(THIEF, ['THIEF'], THIEF_PLAN)),
              (WARRIOR, nodes_of(WARRIOR, ['WARLORD'], WARLORD_PLAN) + nodes_of(WARRIOR, ['BRUTE'], BRUTE_PLAN)),
              (PALADIN, nodes_of(PALADIN, ['PALADIN'], PALADIN_PLAN)),
              (CLERIC, nodes_of(CLERIC, ['CLERIC'], CLERIC_PLAN)),
              # the rows two trees share, on both; and Incanters' Cadence, a Cleric's row that went to the Mage
              ([], nodes_of(THIEF, ['THIEF', 'RANGER'], [(14, ('spell', 'TH16', 'bear_trap', 9))])
               + nodes_of(WARRIOR, ['WARLORD', 'RANGER'], [(9, ('spell', 'WB8', 'throw_net', 8))])
               + nodes_of(CLERIC, ['CLERIC', 'PALADIN'], HOLY_STAFF_PLAN)
               + nodes_of(CLERIC, ['MAGE'], [(42, ('one', 'CL2', 1, []))]))]
    # the Warlord's Mortal Strike row is the Brute's too (Mortal Strike is both theirs)
    for n in tables[3][1]:
        if n.rid in ('WB19', 'WB20', 'WB21'):
            n.classes = ['WARLORD', 'BRUTE']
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
    # the weapon skills' upgrades: skill-web perks (Weapon Forms), not tree nodes
    for rid, key, name, desc, spells, item in WEAPON:
        lang[f'skill.{NS}.perk.we_{key}'] = name
        lang[f'skill.{NS}.perk.we_{key}.desc'] = desc
        for suffix, data in spells.items():
            sid = f'up_{key}' + (f'_{suffix}' if suffix else '')
            lang[f'spell.{NS}.{sid}.name'] = name
            lang[f'spell.{NS}.{sid}.description'] = desc
    tables.append(([r[:5] for r in WEAPON], []))
    write_weapon_perks()
    # Paladins & Priests' spells, learned on the trees
    learned = []
    for key, sid, classes, row, col, tier, name, desc in LEARN:
        learned.append(Node(key, key, classes, row, col, LEARN_LEVEL[tier], 1 if tier <= 2 else 2, [], []))
        lang[f'classtree.{NS}.{key}'] = name
        lang[f'classtree.{NS}.{key}.desc'] = desc
        spells_of[key] = [sid]
    tables.append(([], learned))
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
            for c in n.classes:
                assert (c, n.row, n.col) not in seen, f'two nodes at {c} {n.row},{n.col} ({n.rid})'
                seen.add((c, n.row, n.col))
            cls = ', '.join(n.classes)
            req = ', '.join(f'"{r}"' for r in n.requires)
            fork = ', '.join(f'"{f}"' for f in n.forks)
            sp = ''.join(f', "{s}"' for s in spells_of[n.key])
            lines.append(f'\t\tSpellUpgrades.node("{n.key}", EnumSet.of({cls}), {n.level}, {n.cost}, {n.row}, {n.col}, '
                         f'List.of({req}), List.of({fork}){sp}); // {n.rid}')
    java = f'''package com.jaymoskingdoms.trees;

import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.*;

import com.jaymoskingdoms.player.skills.SpellUpgrades;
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
