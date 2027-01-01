package com.jaymoskingdoms.client;

import com.jaymoskingdoms.player.skills.Skills;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The skill web as a star map (Andy's skill tree hub picks, 2026-12-21): the three pillars round the middle, each page a big
 * named hub round its pillar's crest, and the page's skills branching off its hub in short straight links ({@link SkillLayout}).
 * Skills that need nothing hang off their hub in small groups by theme; the weapon skills' pick-one pairs hang off a spine
 * as forks; the bridge perks sit halfway between the two skills that open them.
 */
final class SkillWeb {
	/** How far out the pillar crests sit (web units). */
	static final double CREST_R = 80.0;
	/** The room a skill's name has under it (web units): the least gap between two skills side by side. */
	static final double NAME_ROOM = SkillLayout.SLOT;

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

	/** A branch: a pillar's page, in order round its wedge. */
	enum Branch {
		// the RPG Series' skills and the Weapon Forms (Learnables) sit in the middle of each wedge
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

	/**
	 * The groups the skills that need nothing hang in, off their hub (Andy's pick: "in small groups by theme"). A page with
	 * none listed here groups them by column.
	 */
	private static final Map<Branch, List<List<Skills.Perk>>> GROUPS = new EnumMap<>(Branch.class);

	static {
		GROUPS.put(Branch.MIGHT, List.of(
			// hand to hand
			List.of(Skills.Perk.SHOVE, Skills.Perk.SWEEP_KICK, Skills.Perk.AIR_COMBO, Skills.Perk.BOXER),
			// guard and parry
			List.of(Skills.Perk.KEEN_TIMING, Skills.Perk.IRON_GUARD, Skills.Perk.SNATCH),
			// arms and gear
			List.of(Skills.Perk.TWO_BLADES, Skills.Perk.SHIELDBEARER, Skills.Perk.THROWER),
			// the fight and the field
			List.of(Skills.Perk.BATTLE_RHYTHM, Skills.Perk.AGAINST_THE_ODDS, Skills.Perk.COMMAND, Skills.Perk.HAUL_BOUND)));
		GROUPS.put(Branch.FORAGING, List.of(
			List.of(Skills.Perk.HORSEMAN, Skills.Perk.SKYFARER),
			List.of(Skills.Perk.MEDITATION, Skills.Perk.DEVOTION)));
		GROUPS.put(Branch.FREERUNNING, List.of(
			List.of(Skills.Perk.LONG_JUMP, Skills.Perk.CHARGE_JUMP, Skills.Perk.COYOTE_TIME),
			List.of(Skills.Perk.SLIDE, Skills.Perk.STRONG_SWIMMER)));
		GROUPS.put(Branch.TRADES, List.of(
			List.of(Skills.Perk.SMITH, Skills.Perk.SMELTER, Skills.Perk.GEMCUTTER),
			List.of(Skills.Perk.SAWYER, Skills.Perk.MILLWRIGHT, Skills.Perk.RIGWRIGHT),
			List.of(Skills.Perk.ANGLER, Skills.Perk.WHALER),
			List.of(Skills.Perk.BREWER, Skills.Perk.ALCHEMIST)));
		GROUPS.put(Branch.SPELLCRAFT, List.of(List.of(Skills.Perk.READ_SCROLLS, Skills.Perk.SORCERY)));
	}

	/** A point on the web (web units). */
	record Spot(double x, double y) {
	}

	/** A link off a hub that isn't a skill's own need (hub to joint, joint to skill, the forks' spine): lit for any of {@code covers}. */
	record Path(Branch branch, Spot from, Spot to, List<Skills.Perk> covers) {
	}

	static final Map<Skills.Perk, Spot> SPOTS = new EnumMap<>(Skills.Perk.class);
	static final Map<Skills.Perk, Branch> BRANCHES = new EnumMap<>(Skills.Perk.class);
	/** Each page's hub. */
	static final Map<Branch, Spot> GATES = new EnumMap<>(Branch.class);
	static final Map<Skills.Pillar, Spot> CRESTS = new EnumMap<>(Skills.Pillar.class);
	/** The small dots on the paths (group joints, the forks' spine and stems), each with its page. */
	static final List<Map.Entry<Branch, Spot>> JOINTS = new ArrayList<>();
	static final List<Path> PATHS = new ArrayList<>();
	static final Spot HUB = new Spot(0, 0);
	/** How far the furthest skill sits from the middle. */
	static double reach;

	private SkillWeb() {
	}

	private static int page(Skills.Perk perk) {
		return perk.tier / Skills.Perk.PAGE_TIERS;
	}

	/** The page a (non-bridge) perk's tier puts it on. */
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

	/** Whether {@code perk} sits on a pillar's branch of the web: not a bridge, not the Scholar's, not moved into a class tree. */
	private static boolean onWeb(Skills.Perk perk) {
		return !perk.bridge() && perk.pillar.web() && com.jaymoskingdoms.player.skills.ClassTrees.moved(perk) == null;
	}

	static {
		List<Skills.Pillar> pillars = new ArrayList<>();
		for (Skills.Pillar p : Skills.Pillar.values()) {
			if (p.web()) {
				pillars.add(p);
			}
		}
		// each skill's page: where its tier puts it, unless everything it needs is on one other page (it joins that one)
		for (Skills.Perk perk : Skills.Perk.values()) {
			if (onWeb(perk)) {
				BRANCHES.put(perk, branch(perk));
			}
		}
		for (Skills.Perk perk : Skills.Perk.values()) {
			Branch own = BRANCHES.get(perk);
			if (own == null) {
				continue;
			}
			Branch other = null;
			boolean home = false;
			for (Skills.Perk need : perk.requires) {
				Branch b = BRANCHES.get(need);
				if (b == own) {
					home = true;
				} else if (b != null && other == null) {
					other = b;
				}
			}
			if (!home && other != null && other.pillar == perk.pillar) {
				BRANCHES.put(perk, other);
			}
		}
		List<SkillLayout.Page> pages = new ArrayList<>();
		List<Branch> order = new ArrayList<>();
		for (Branch b : Branch.values()) {
			List<SkillLayout.Node> nodes = new ArrayList<>();
			List<String[]> forks = new ArrayList<>();
			java.util.Set<Skills.Perk> forked = java.util.EnumSet.noneOf(Skills.Perk.class);
			for (Skills.Perk perk : Skills.Perk.values()) {
				if (BRANCHES.get(perk) != b) {
					continue;
				}
				List<String> parents = new ArrayList<>();
				for (Skills.Perk need : perk.requires) {
					if (BRANCHES.get(need) == b) {
						parents.add(need.name());
					}
				}
				nodes.add(new SkillLayout.Node(perk.name(), parents, perk.column));
				// the weapon skills' upgrades: each with the other of its pair, as a fork
				Skills.Perk fork = com.jaymoskingdoms.player.skills.WeaponUpgradePerks.fork(perk);
				if (fork != null && BRANCHES.get(fork) == b && !forked.contains(perk)) {
					forked.add(perk);
					forked.add(fork);
					forks.add(new String[] {perk.name(), fork.name()});
				}
			}
			if (nodes.isEmpty()) {
				// a page that moved wholly into the classes' own trees leaves no hub behind
				continue;
			}
			List<List<String>> groups = new ArrayList<>();
			for (List<Skills.Perk> g : GROUPS.getOrDefault(b, List.of())) {
				groups.add(g.stream().map(Skills.Perk::name).toList());
			}
			pages.add(new SkillLayout.Page(b.name(), pillars.indexOf(b.pillar), nodes, groups, forks));
			order.add(b);
		}
		double[] from = new double[pillars.size()], to = new double[pillars.size()];
		for (int i = 0; i < pillars.size(); i++) {
			from[i] = from(pillars.get(i));
			to[i] = to(pillars.get(i));
		}
		SkillLayout.Result laid = SkillLayout.lay(pages, from, to, CREST_R);
		for (int i = 0; i < pillars.size(); i++) {
			CRESTS.put(pillars.get(i), spot(laid.crests[i]));
		}
		for (Branch b : order) {
			GATES.put(b, spot(laid.hubs.get(b.name())));
		}
		for (Map.Entry<String, SkillLayout.Point> e : laid.spots.entrySet()) {
			SPOTS.put(Skills.Perk.valueOf(e.getKey()), spot(e.getValue()));
		}
		for (int i = 0; i < laid.joints.size(); i++) {
			JOINTS.add(Map.entry(Branch.valueOf(laid.jointPages.get(i)), spot(laid.joints.get(i))));
		}
		for (SkillLayout.Line line : laid.lines) {
			List<Skills.Perk> covers = line.covers().stream().map(Skills.Perk::valueOf).toList();
			PATHS.add(new Path(BRANCHES.get(covers.getFirst()), spot(line.a()), spot(line.b()), covers));
		}
		reach = laid.reach;
		// the bridges: halfway between the two skills that open them, stepped clear of any other skill
		List<SkillLayout.Point> taken = new ArrayList<>(laid.spots.values());
		taken.addAll(laid.hubs.values());
		for (Skills.Perk perk : Skills.Perk.values()) {
			if (!perk.bridge()) {
				continue;
			}
			List<SkillLayout.Point> ends = new ArrayList<>();
			for (Skills.Perk need : perk.requires) {
				SkillLayout.Point p = laid.spots.get(need.name());
				if (p != null) {
					ends.add(p);
				}
			}
			SkillLayout.Point at;
			if (ends.size() >= 2) {
				at = SkillLayout.clearBetween(ends.get(0), ends.get(1), taken);
			} else if (ends.size() == 1) {
				at = SkillLayout.clearBetween(ends.get(0), new SkillLayout.Point(0, 0), taken);
			} else {
				continue;
			}
			taken.add(at);
			SPOTS.put(perk, spot(at));
		}
	}

	private static Spot spot(SkillLayout.Point p) {
		return new Spot(p.x(), p.y());
	}

	/** The point to look at for a pillar: the middle of its pages' hubs. */
	static Spot focus(Skills.Pillar pillar) {
		double x = 0.0, y = 0.0;
		int n = 0;
		for (Map.Entry<Branch, Spot> e : GATES.entrySet()) {
			if (e.getKey().pillar == pillar) {
				x += e.getValue().x();
				y += e.getValue().y();
				n++;
			}
		}
		return n == 0 ? HUB : new Spot(x / n, y / n);
	}

	/** The web's bounds (web units): its skills and hubs, {min x, min y, max x, max y}. */
	static double[] bounds() {
		double[] b = {0.0, 0.0, 0.0, 0.0};
		List<Spot> all = new ArrayList<>(SPOTS.values());
		all.addAll(GATES.values());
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
