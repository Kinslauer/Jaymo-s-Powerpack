package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Skills;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** The three pillar sectors, snapped onto distinct cells with space for names and connector lanes. */
final class SkillWeb {
	/** The first ring, the gap between rings, how far out the pillar crests and the branch gates sit (web units). */
	static final double R0 = 240.0, STEP = 48.0, CREST_R = 80.0, GATE_R = 150.0;
	/** How far round the branch's wedge each column of three is set (a share of the wedge), and Meditation's. */
	static final double COLUMN_SPREAD = 0.34, MEDITATION_SPREAD = -0.42;
	/** How far out or in a branch's side columns sit from their ring, so three perks abreast never share a line for their names. */
	static final double STAGGER = 14.0;
	/** Will's second page (Killing Intent) starts this many rings out, past Will's own label. */
	static final int KILLING_INTENT_RING = 5;
	/** (0.7.516) The class-skill and Weapon Forms branches start this many rings out, where their narrow wedges have room. */
	static final int SKILL_BRANCH_RING = 3;
	/** The weapon skills' upgrades start this ring out, past the Weapon Forms. */
	static final int WEAPON_UPGRADE_RING = 8;
	/** The first bridge on a border sits on this ring, each next one this much further out. */
	static final double BRIDGE_RING = 2.0, BRIDGE_RING_STEP = 1.6;
	/** How far past a branch's last ring its name sits (rings). */
	static final double LABEL_RING = 1.5;
	/** The most rings drawn. */
	static final int RINGS = 10;

	/**
	 * Each pillar's wedge (degrees, clockwise from the right, y down): Strength on top, Survival lower right, Stealth lower
	 * left. The Scholar's pillar has none: it is learned in the Astronomer's Journal ({@link Skills.Pillar#web()}).
	 */
	static double from(Skills.Pillar pillar) {
		return switch (pillar) {
			case STRENGTH -> -155.0;
			case SURVIVAL -> -25.0;
			case STEALTH -> 90.0;
			case SCHOLAR -> throw new IllegalArgumentException("the Scholar pillar is not on the web");
		};
	}

	static double to(Skills.Pillar pillar) {
		return switch (pillar) {
			case STRENGTH -> -25.0;
			case SURVIVAL -> 90.0;
			case STEALTH -> 205.0;
			case SCHOLAR -> throw new IllegalArgumentException("the Scholar pillar is not on the web");
		};
	}

	/** The borders between pillars, as the angle each sits at. */
	static double border(Skills.Pillar a, Skills.Pillar b) {
		if (to(a) == from(b) || to(a) - 360.0 == from(b)) {
			return from(b);
		}
		return from(a);
	}

	/** A branch: a pillar's page, in order round its wedge. */
	enum Branch {
		// (0.7.516) the RPG Series' skills and the Weapon Forms (Learnables) sit in the middle of each wedge, clear of the bridges
		WILL(Skills.Pillar.STRENGTH), COMBAT_ARTS(Skills.Pillar.STRENGTH), WARFARE(Skills.Pillar.STRENGTH), WEAPON_FORMS(Skills.Pillar.STRENGTH),
		MIGHT(Skills.Pillar.STRENGTH),
		// the skill-tree locks' Trades and Heritage (Survival) and the Night page (Stealth, hidden until you're turned)
		FORAGING(Skills.Pillar.SURVIVAL), TRADES(Skills.Pillar.SURVIVAL), ARCHERY(Skills.Pillar.SURVIVAL), SPELLCRAFT(Skills.Pillar.SURVIVAL),
		HERITAGE(Skills.Pillar.SURVIVAL), MEDICINE(Skills.Pillar.SURVIVAL),
		FREERUNNING(Skills.Pillar.STEALTH), ROGUES_ARTS(Skills.Pillar.STEALTH), KNIFE_ARTS(Skills.Pillar.STEALTH), NIGHT(Skills.Pillar.STEALTH),
		THIEVERY(Skills.Pillar.STEALTH), SHADOWS(Skills.Pillar.STEALTH);

		final Skills.Pillar pillar;

		Branch(Skills.Pillar pillar) {
			this.pillar = pillar;
		}

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** (0.7.516) The branches that start {@link #SKILL_BRANCH_RING} rings out. */
	static final java.util.Set<Branch> LATE_BRANCHES = java.util.EnumSet.of(Branch.WARFARE, Branch.WEAPON_FORMS, Branch.ARCHERY,
		Branch.SPELLCRAFT, Branch.ROGUES_ARTS, Branch.KNIFE_ARTS, Branch.TRADES, Branch.HERITAGE, Branch.NIGHT);

	/**
	 * The rings the skill-tree locks' perks sit on (they open on nothing, so their depth would put them all on the first
	 * ring): each page's new perks spread out over the rings its own perks leave free.
	 */
	private static final Map<Skills.Perk, Integer> RING = new EnumMap<>(Skills.Perk.class);

	static {
		ring(2, Skills.Perk.CHARGE_JUMP, Skills.Perk.LONG_JUMP);
		ring(3, Skills.Perk.SLIDE, Skills.Perk.STRONG_SWIMMER, Skills.Perk.BACKFLIP);
		ring(0, Skills.Perk.SHOVE, Skills.Perk.AIM_PARTS);
		ring(2, Skills.Perk.SWEEP_KICK, Skills.Perk.AIR_COMBO);
		ring(3, Skills.Perk.BOXER, Skills.Perk.COMMAND, Skills.Perk.BATTLE_RHYTHM, Skills.Perk.KEEN_TIMING);
		ring(4, Skills.Perk.TWO_BLADES, Skills.Perk.SHIELDBEARER, Skills.Perk.THROWER, Skills.Perk.SNATCH, Skills.Perk.BREAKING_PARRY);
		ring(5, Skills.Perk.HAUL_BOUND, Skills.Perk.PATH_STRENGTH, Skills.Perk.IRON_GUARD);
		ring(6, Skills.Perk.SECOND_STRENGTH, Skills.Perk.AGAINST_THE_ODDS);
		ring(2, Skills.Perk.HORSEMAN);
		ring(3, Skills.Perk.SKYFARER);
		ring(4, Skills.Perk.PATH_SURVIVAL, Skills.Perk.PATH_STEALTH);
		ring(5, Skills.Perk.SECOND_SURVIVAL, Skills.Perk.SECOND_STEALTH);
		ring(2, Skills.Perk.READ_SCROLLS, Skills.Perk.SORCERY);
		ring(1, Skills.Perk.SWAT);
		ring(SKILL_BRANCH_RING, Skills.Perk.SMITH, Skills.Perk.BREWER, Skills.Perk.SAWYER, Skills.Perk.BLOOD_AWAKENING,
			Skills.Perk.LIFELEECH, Skills.Perk.NIGHT_SENSE);
		ring(SKILL_BRANCH_RING + 1, Skills.Perk.ANGLER, Skills.Perk.ALCHEMIST, Skills.Perk.SMELTER, Skills.Perk.NIGHT_POUND, Skills.Perk.BAT_WINGS);
		ring(SKILL_BRANCH_RING + 2, Skills.Perk.MILLWRIGHT, Skills.Perk.GEMCUTTER, Skills.Perk.WHALER);
		ring(SKILL_BRANCH_RING + 3, Skills.Perk.RIGWRIGHT);
		// the weapon skills' upgrades, three a ring beyond the Weapon Forms
		for (int i = 0; i < com.jaymoskingdoms.WeaponUpgradePerks.ROWS.size(); i++) {
			ring(WEAPON_UPGRADE_RING + i / 3, com.jaymoskingdoms.WeaponUpgradePerks.ROWS.get(i).perk());
		}
	}

	private static void ring(int ring, Skills.Perk... perks) {
		for (Skills.Perk perk : perks) {
			RING.put(perk, ring);
		}
	}

	/** A point on the web (web units). */
	record Spot(double x, double y) {
	}

	/** A branch label: its name, where it sits. */
	record Label(String key, Skills.Pillar pillar, Spot at) {
	}

	static final Map<Skills.Perk, Spot> SPOTS = new EnumMap<>(Skills.Perk.class);
	static final Map<Skills.Perk, Branch> BRANCHES = new EnumMap<>(Skills.Perk.class);
	static final Map<Branch, Spot> GATES = new EnumMap<>(Branch.class);
	static final Map<Skills.Pillar, Spot> CRESTS = new EnumMap<>(Skills.Pillar.class);
	static final List<Label> LABELS = new ArrayList<>();
	private static final Map<Skills.Perk, Integer> DEPTH = new EnumMap<>(Skills.Perk.class);

	private static final SkillRoutes ROUTES = new SkillRoutes(2);

	static List<SkillRoutes.Point> route(Spot from, Spot to) {
		return ROUTES.between(point(from), point(to));
	}

	private static SkillRoutes.Point point(Spot s) {
		return new SkillRoutes.Point((int)s.x() / CELL_W * SkillRoutes.STEP, (int)s.y() / CELL_H * SkillRoutes.STEP);
	}

	private SkillWeb() {
	}

	private static int page(Skills.Perk perk) {
		return perk.tier / Skills.Perk.PAGE_TIERS;
	}

	/** The branch a (non-bridge) perk grows on. */
	static Branch branch(Skills.Perk perk) {
		int page = page(perk);
		return switch (perk.pillar) {
			case STRENGTH -> page >= 5 ? Branch.WEAPON_FORMS : page == 4 ? Branch.WARFARE : page >= 2 ? Branch.WILL
				: page == 1 || perk == Skills.Perk.WEAPON_FORMS ? Branch.COMBAT_ARTS : Branch.MIGHT;
			case SURVIVAL -> page >= 6 ? Branch.HERITAGE : page == 5 ? Branch.TRADES : page >= 3 ? Branch.SPELLCRAFT : page == 2 ? Branch.ARCHERY : page == 1 ? Branch.MEDICINE : Branch.FORAGING;
			case STEALTH -> page >= 5 ? Branch.NIGHT : page == 4 ? Branch.KNIFE_ARTS : page == 3 ? Branch.ROGUES_ARTS : page == 1 ? Branch.FREERUNNING
				: page == 2 ? Branch.SHADOWS : Branch.THIEVERY;
			case SCHOLAR -> throw new IllegalArgumentException("the Scholar pillar is not on the web");
		};
	}

	/** The perks {@code perk} grows from on its own page (the same branch), Weapon Forms leading the Combat Arts. */
	private static List<Skills.Perk> parents(Skills.Perk perk) {
		List<Skills.Perk> out = new ArrayList<>();
		for (Skills.Perk need : perk.requires) {
			// (0.7.516) Spellcraft runs over two pages as one branch
			boolean samePage = page(need) == page(perk) || branch(perk) == Branch.SPELLCRAFT && branch(need) == Branch.SPELLCRAFT;
			if (!need.bridge() && samePage && (need == Skills.Perk.WEAPON_FORMS) == (perk == Skills.Perk.WEAPON_FORMS)) {
				out.add(need);
			}
		}
		if (out.isEmpty() && perk.requires.contains(Skills.Perk.WEAPON_FORMS)) {
			out.add(Skills.Perk.WEAPON_FORMS);
		}
		return out;
	}

	/** The ring {@code perk} sits on: one past the deepest perk it grows from. */
	static int depth(Skills.Perk perk) {
		Integer known = DEPTH.get(perk);
		if (known != null) {
			return known;
		}
		List<Skills.Perk> parents = parents(perk);
		int d = 0;
		for (Skills.Perk p : parents) {
			d = Math.max(d, depth(p) + 1);
		}
		if (parents.isEmpty() && perk.pillar == Skills.Pillar.STRENGTH && page(perk) == 3) {
			d = KILLING_INTENT_RING;
		}
		if (parents.isEmpty() && LATE_BRANCHES.contains(branch(perk))) {
			d = SKILL_BRANCH_RING;
		}
		Integer ring = RING.get(perk);
		if (ring != null) {
			d = ring;
		}
		DEPTH.put(perk, d);
		return d;
	}

	static final int CELL_W = 88, CELL_H = 64;
	static final Spot HUB = new Spot(0, 0);
	private static final java.util.Set<Spot> occupied = new java.util.HashSet<>(List.of(HUB));

	/** Keep the direction and depth of a branch, resolving collisions in the nearest vacant cell. */
	private static Spot polar(double degrees, double r) {
		double a = Math.toRadians(degrees);
		double x = r * Math.cos(a) / STEP, y = r * Math.sin(a) / STEP;
		int col = (int)Math.round(x), row = (int)Math.round(y);
		for (int radius = 0; ; radius++) {
			Spot best = null;
			double distance = Double.MAX_VALUE;
			for (int i = col - radius; i <= col + radius; i++) {
				for (int j = row - radius; j <= row + radius; j++) {
					Spot cell = new Spot(i * CELL_W, j * CELL_H);
					double d = (i - x) * (i - x) + (j - y) * (j - y);
					if (d < distance && !occupied.contains(cell)) {
						best = cell;
						distance = d;
					}
				}
			}
			if (best != null) {
				occupied.add(best);
				return best;
			}
		}
	}

	private static Spot direction(double degrees, double r) {
		double a = Math.toRadians(degrees);
		return new Spot(r * Math.cos(a) * CELL_W / STEP, r * Math.sin(a) * CELL_H / STEP);
	}

	static {
		for (Skills.Pillar pillar : Skills.Pillar.values()) {
			if (!pillar.web()) {
				continue;
			}
			CRESTS.put(pillar, polar((from(pillar) + to(pillar)) / 2.0, CREST_R));
			List<Branch> branches = new ArrayList<>();
			for (Branch b : Branch.values()) {
				// (class trees) a page that moved wholly into the classes' own trees leaves no branch behind
				if (b.pillar == pillar && java.util.Arrays.stream(Skills.Perk.values()).anyMatch(p -> onWeb(p) && branch(p) == b)) {
					branches.add(b);
				}
			}
			double wedge = (to(pillar) - from(pillar)) / branches.size();
			for (int i = 0; i < branches.size(); i++) {
				Branch b = branches.get(i);
				double mid = from(pillar) + wedge * (i + 0.5);
				GATES.put(b, polar(mid, GATE_R));
				int deepest = 0, deepestWill = 0;
				Map<Integer, Integer> taken = new java.util.HashMap<>();
				for (Skills.Perk perk : Skills.Perk.values()) {
					if (!onWeb(perk) || branch(perk) != b) {
						continue;
					}
					BRANCHES.put(perk, b);
					int d = depth(perk);
					deepest = Math.max(deepest, d);
					if (b == Branch.WILL && page(perk) == 2) {
						deepestWill = Math.max(deepestWill, d);
					}
					double off = perk == Skills.Perk.MEDITATION ? wedge * MEDITATION_SPREAD : (perk.column - 1) * wedge * COLUMN_SPREAD;
					// a second perk on the same ring and column of a branch sits half a ring out and half a column over, not on top of the first
					int shared = perk == Skills.Perk.MEDITATION ? 0 : taken.merge(d * 3 + perk.column, 1, Integer::sum) - 1;
					SPOTS.put(perk, polar(mid + off + shared * wedge * COLUMN_SPREAD * 0.5,
						R0 + (d + shared * 0.5) * STEP + (perk == Skills.Perk.MEDITATION ? 0.0 : (perk.column - 1) * STAGGER)));
				}
				if (b == Branch.WILL) {
					LABELS.add(new Label(Branch.WILL.key(), pillar, polar(mid, R0 + (deepestWill + LABEL_RING) * STEP)));
					LABELS.add(new Label("killing_intent", pillar, polar(mid, R0 + (deepest + LABEL_RING) * STEP)));
				} else {
					LABELS.add(new Label(b.key(), pillar, polar(mid, R0 + (deepest + LABEL_RING) * STEP)));
				}
			}
		}
		// the bridges: on their border, each next one further out
		Map<Double, Integer> onBorder = new java.util.HashMap<>();
		for (Skills.Perk perk : Skills.Perk.values()) {
			if (!perk.bridge() || perk.other == null) {
				continue;
			}
			double angle = border(perk.pillar, perk.other);
			int n = onBorder.merge(angle, 1, Integer::sum) - 1;
			SPOTS.put(perk, polar(angle, R0 + (BRIDGE_RING + BRIDGE_RING_STEP * n) * STEP));
		}
		for (Spot spot : occupied) {
			ROUTES.block(point(spot));
		}
	}

	/** Whether {@code perk} sits on a pillar's branch of the web: not a bridge, not the Scholar's, not moved into a class tree. */
	private static boolean onWeb(Skills.Perk perk) {
		return !perk.bridge() && perk.pillar.web() && com.jaymoskingdoms.ClassTrees.moved(perk) == null;
	}

	/** The point to look at for a pillar: the middle of its wedge, between its first rings. */
	static Spot focus(Skills.Pillar pillar) {
		return direction((from(pillar) + to(pillar)) / 2.0, R0 + STEP);
	}

	/** The web's bounds (web units): its perks and branch names, {min x, min y, max x, max y}. */
	static double[] bounds() {
		double[] b = {0.0, 0.0, 0.0, 0.0};
		List<Spot> all = new ArrayList<>(SPOTS.values());
		LABELS.forEach(l -> all.add(l.at()));
		for (Spot s : all) {
			b[0] = Math.min(b[0], s.x());
			b[1] = Math.min(b[1], s.y());
			b[2] = Math.max(b[2], s.x());
			b[3] = Math.max(b[3], s.y());
		}
		return b;
	}

	/** The perks that need {@code perk} (whose requirements name it). */
	static List<Skills.Perk> leadsTo(Skills.Perk perk) {
		List<Skills.Perk> out = new ArrayList<>();
		for (Skills.Perk p : Skills.Perk.values()) {
			if (p.requires.contains(perk)) {
				out.add(p);
			}
		}
		return out;
	}
}
