"""Writes the katana's Iai draws and Kendo strikes into player_animations/katana_forms.json (KatanaForms' clips).

    python3 -I tools/gen_katana_forms.py            (from the repo root)

The second page (2026-12-12): three kneeling forms (kneel_mae, the draw across and the rise to cut down; kneel_ushiro, the
turn on the knee and the cut behind; kneel_uke, a blow slid off the blade from the knee and cut back) and the blade lock
(blade_lock hilt to hilt, lock_push, and the winner's hiki_men and hiki_do backing off), written without the katana_form.
prefix since any two swords lock (HiltLock, FieryCombatClient).

Kinslauer's picks (2026-12-12, katana stances page): every blow of the Iai string is drawn from the scabbard (1 a draw
cut across, 2 a rising draw, 3 straight up and down, 4 both hands for the finishing cut, then the flick and the click
home); Kendo's strikes are men, kote, do and tsuki, with kaeshi-do and suriage-men after a perfect parry. The ideas are
iaido's and kendo's; the motions are our own. The other clips in the file (the charge, the draw slash, the dash and air
cuts) stay as they are. Bones and signs are Player Animation Library's: torso yaw + turns right; an arm's pitch below 0
lifts it forward, its yaw below 0 brings it across to the left.
"""
import json
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FILE = os.path.join(ROOT, "src", "main", "resources", "assets", "jaymospowers", "player_animations", "katana_forms.json")
Z = [0, 0, 0]
# the hand on the hilt at the left hip and the hips coiled (the charge's own pose)
COIL = dict(torso=[8, -35, 0], right_arm=[-48, -52, 30], left_arm=[-52, 22, -30])
COIL_ITEM = ([-10, 6, 14], [0.22, 0.28, -0.28])


def clip(length, keys, item=None, loop="once", end=None):
    """keys: [(t, {bone: rotation})], each bone eased from 0 at the start to 0 at the end (or to the frame {@code end});
    item: [(t, rot, pos)]. A leg or the head is in the clip only if some frame moves it."""
    bones = {}
    names = ["torso", "right_arm", "left_arm"] + sorted({b for _, f in keys for b in f} - {"torso", "right_arm", "left_arm"})
    for t, frame in [(0.0, {})] + keys + [(length, end or {})]:
        for bone in names:
            bones.setdefault(bone, {"rotation": {}})["rotation"][str(round(t, 4))] = list(frame.get(bone, Z))
    if item:
        rot, pos = {}, {}
        for t, r, p in [(0.0, Z, Z)] + item + [(length, Z, Z)]:
            rot[str(round(t, 4))] = {"vector": list(r)}
            pos[str(round(t, 4))] = {"vector": list(p)}
        bones["right_item"] = {"rotation": rot, "position": pos}
    return {"loop": loop, "animation_length": length, "bones": bones}


def both(pitch, yaw=0, roll=0):
    """Both hands on the hilt: the arms side by side, the left a little in."""
    return dict(right_arm=[pitch, yaw - 6, roll + 6], left_arm=[pitch + 4, yaw + 8, roll - 6])


CLIPS = {
    # 1: the draw cut across (nukitsuke): from the hip straight out to the right, the scabbard pulled back
    "slash_1": clip(0.34, [(0.07, COIL), (0.19, dict(torso=[0, 35, 0], right_arm=[-85, 40, -40], left_arm=[-35, -10, -20]))],
                    [(0.07,) + COIL_ITEM, (0.19, [0, 38, -30], [0.5, -0.1, -0.5])]),
    # 2: the rising draw (kiriage): from low at the hip up past the right shoulder
    "slash_2": clip(0.36, [(0.08, dict(torso=[12, -30, 0], right_arm=[-30, -50, 35], left_arm=[-45, 22, -28])),
                           (0.22, dict(torso=[-12, 30, -6], right_arm=[-160, 35, -30], left_arm=[-30, -10, -15]))],
                    [(0.08,) + COIL_ITEM, (0.22, [-25, 30, -40], [0.4, -0.3, -0.3])]),
    # 3: straight up out of the scabbard and down again (the launcher)
    "slash_3_launcher": clip(0.42, [(0.08, COIL), (0.2, dict(torso=[-15, 0, 0], **both(-175))),
                                    (0.32, dict(torso=[20, 0, 0], **both(-70)))],
                             [(0.08,) + COIL_ITEM, (0.2, [0, 0, 0], [0.0, -0.2, 0.0]), (0.32, [10, 0, 0], [0.0, 0.0, -0.3])]),
    # 4: both hands for the finishing cut (kirioroshi), the whole body behind it
    "slash_4_finisher": clip(0.5, [(0.1, COIL), (0.22, dict(torso=[-10, 0, 0], **both(-170))),
                                   (0.36, dict(torso=[25, 0, 0], **both(-55)))],
                             [(0.1,) + COIL_ITEM, (0.22, [0, 0, 0], [0.0, -0.2, 0.0]), (0.36, [12, 0, 0], [0.0, 0.0, -0.35])]),
    # the flick (chiburi) and the slide home (noto): the blade snapped out to the right, then back along the scabbard to
    # the click
    "noto": clip(0.7, [(0.05, dict(right_arm=[-50, 10, -10], left_arm=[-45, 15, -25])),
                       (0.14, dict(torso=[0, 15, 0], right_arm=[-70, 50, -45], left_arm=[-45, 15, -25])),
                       (0.22, dict(torso=[0, 12, 0], right_arm=[-55, 45, -30], left_arm=[-50, 20, -28])),
                       (0.45, dict(torso=[6, -25, 0], right_arm=[-45, -50, 28], left_arm=[-52, 22, -30])),
                       (0.62, dict(torso=[6, -20, 0], right_arm=[-40, -45, 25], left_arm=[-50, 22, -30]))],
                 [(0.14, [0, 40, -30], [0.4, -0.1, -0.3]), (0.45, [40, -20, 20], [0.1, 0.25, 0.0]), (0.62, [45, -20, 20], [0.1, 0.3, 0.05])]),
    # a perfect parry answered at once with a draw cut
    "iai_counter": clip(0.3, [(0.05, COIL), (0.15, dict(torso=[0, 38, 0], right_arm=[-88, 42, -40], left_arm=[-35, -10, -20]))],
                        [(0.05,) + COIL_ITEM, (0.15, [0, 40, -30], [0.5, -0.1, -0.5])]),
    # Kendo: a guard changed on the kata key
    "kamae_swap": clip(0.3, [(0.12, dict(**both(-75))), (0.2, dict(**both(-55)))]),
    # men: up over the head (furikaburi) and straight down to the crown
    "kendo_men": clip(0.36, [(0.12, dict(torso=[-8, 0, 0], **both(-165))), (0.22, dict(torso=[10, 0, 0], **both(-100)))],
                      [(0.22, [8, 0, 0], [0.0, 0.0, -0.3])]),
    # kote: a short lift and snap down to the wrist
    "kendo_kote": clip(0.3, [(0.08, dict(**both(-125))), (0.17, dict(torso=[6, -8, 0], **both(-85, -8)))],
                       [(0.17, [10, 0, 0], [0.0, 0.0, -0.25])]),
    # do: up, and across to the body on the left
    "kendo_do": clip(0.38, [(0.12, dict(**both(-160))), (0.26, dict(torso=[8, -30, 0], **both(-80, -45, 30)))],
                     [(0.26, [0, -30, 25], [-0.2, 0.0, -0.3])]),
    # tsuki: the hands driven straight out, the point at the throat
    "kendo_tsuki": clip(0.4, [(0.1, dict(**both(-70))), (0.2, dict(torso=[12, 0, 0], **both(-92)))],
                        [(0.2, [0, 0, 0], [0.0, 0.0, -0.6])]),
    # kaeshi-do: the blow taken on the blade above, turned over and cut across to the body
    "kendo_kaeshi_do": clip(0.42, [(0.1, dict(torso=[-6, 15, 0], **both(-150, 20))),
                                   (0.28, dict(torso=[8, -30, 0], **both(-80, -45, 30)))],
                            [(0.1, [-20, 30, 0], [0.0, -0.2, 0.0]), (0.28, [0, -30, 25], [-0.2, 0.0, -0.3])]),
    # suriage-men: the blade swept up into the blow and on down to the crown
    "kendo_suriage_men": clip(0.42, [(0.1, dict(**both(-120, -20))), (0.2, dict(torso=[-8, 0, 0], **both(-170))),
                                     (0.3, dict(torso=[10, 0, 0], **both(-100)))],
                              [(0.1, [-15, -20, 0], [0.0, -0.1, -0.2]), (0.3, [8, 0, 0], [0.0, 0.0, -0.3])]),
    # kneeling, in front: the draw across from the knee, then up onto the foot to cut down with both hands
    "kneel_mae": clip(0.7, [(0.07, COIL), (0.2, dict(torso=[0, 35, 0], right_arm=[-85, 40, -40], left_arm=[-35, -10, -20])),
                            (0.38, dict(torso=[-10, 0, 0], **both(-170))), (0.5, dict(torso=[25, 0, 0], **both(-55))),
                            (0.6, dict(torso=[20, 0, 0], **both(-55)))],
                      [(0.07,) + COIL_ITEM, (0.2, [0, 38, -30], [0.5, -0.1, -0.5]), (0.38, [0, 0, 0], [0.0, -0.2, 0.0]),
                       (0.5, [12, 0, 0], [0.0, 0.0, -0.35])]),
    # kneeling, a foe behind: the hips turned round on the knee and the blade drawn out behind on the right
    "kneel_ushiro": clip(0.5, [(0.08, COIL), (0.22, dict(torso=[5, 80, 0], right_arm=[-90, 80, -40], left_arm=[-40, -5, -20])),
                               (0.34, dict(torso=[10, 95, 0], right_arm=[-70, 95, -30], left_arm=[-35, 0, -20]))],
                         [(0.08,) + COIL_ITEM, (0.22, [0, 60, -30], [0.5, -0.1, -0.4]), (0.34, [0, 80, -25], [0.5, 0.0, -0.3])]),
    # kneeling, a blow blocked: the blade up and slanted so the blow slides off it (uke-nagashi), then cut down
    "kneel_uke": clip(0.4, [(0.06, dict(torso=[-6, 15, 0], **both(-160, 20))), (0.16, dict(torso=[-4, -10, 0], **both(-150, -30))),
                            (0.28, dict(torso=[20, -10, 0], **both(-60)))],
                      [(0.06, [-20, 30, 40], [0.0, -0.2, 0.0]), (0.16, [-20, -30, 40], [0.0, -0.2, 0.0]),
                       (0.28, [10, 0, 0], [0.0, 0.0, -0.3])]),
}

# blade to blade: hilt to hilt, leaning in, the front foot forward
LOCK = dict(torso=[12, 0, 0], head=[-10, 0, 0], right_leg=[-18, 0, 0], left_leg=[14, 0, 0], **both(-68))
LOCK_ITEM = ([-35, 0, 0], [0.0, -0.1, -0.15])
LOCKS = {
    "blade_lock": clip(4.0, [(0.15, LOCK)], [(0.15,) + LOCK_ITEM, (4.0,) + LOCK_ITEM], loop="hold_on_last_frame", end=LOCK),
    # a push: the weight thrown into the hilts
    "lock_push": clip(0.25, [(0.0, LOCK), (0.08, dict(LOCK, torso=[22, 0, 0], right_leg=[-28, 0, 0], left_leg=[24, 0, 0],
                                                       **both(-80)))],
                      [(0.0,) + LOCK_ITEM, (0.08, [-30, 0, 0], [0.0, -0.1, -0.25])], loop="hold_on_last_frame", end=LOCK),
    # the winner backs off cutting: hiki-men straight back to the head
    "hiki_men": clip(0.5, [(0.0, LOCK), (0.12, dict(torso=[-8, 0, 0], left_leg=[25, 0, 0], **both(-170))),
                           (0.26, dict(torso=[10, 0, 0], left_leg=[20, 0, 0], **both(-95)))],
                     [(0.0,) + LOCK_ITEM, (0.26, [8, 0, 0], [0.0, 0.0, -0.3])]),
    # ...or hiki-do, stepping aside and across to the body
    "hiki_do": clip(0.5, [(0.0, LOCK), (0.12, dict(torso=[-4, 15, 0], **both(-160, 20))),
                          (0.3, dict(torso=[8, -30, 0], right_leg=[-10, 0, -10], left_leg=[10, 0, 10], **both(-80, -45, 30)))],
                    [(0.0,) + LOCK_ITEM, (0.3, [0, -30, 25], [-0.2, 0.0, -0.3])]),
}


def main():
    with open(FILE, encoding="utf-8") as f:
        data = json.load(f)
    animations = data["animations"]
    for name, animation in CLIPS.items():
        animations["katana_form." + name] = animation
    for name, animation in LOCKS.items():
        animations[name] = animation
    with open(FILE, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2)
        f.write("\n")
    print("%d katana clips and %d blade lock clips written to %s" % (len(CLIPS), len(LOCKS), os.path.relpath(FILE, ROOT)))


if __name__ == "__main__":
    main()
