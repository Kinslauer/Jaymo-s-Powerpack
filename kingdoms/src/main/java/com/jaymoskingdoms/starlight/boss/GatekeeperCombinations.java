package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.Fx;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The Gatekeeper's combinations (step 7 of docs/Gatekeeper-Plan.md; Andy's picks): from the black wreath's suit on, two or three of his moves run
 * straight into one another. He has {@link #DRAWN} of the 27 in any one fight, and only ones made of what he can cast in it ({@link #his}).
 *
 * <p>Each part is the move it always was, with all that shows it's coming, and his foe is told the whole of it as it begins. He never stands idle
 * between two parts, so he turns no blow aside from the first to the last. It breaks off if they get out of reach of what comes next, or clear of
 * his tendrils. Only one part of any holds somebody, and what comes after it lands once they're free.
 */
final class GatekeeperCombinations {
	/** How many he has in a fight, and how long between two of them, and before the first of a stage (ticks; as the Kingslayer, half that). */
	static final int DRAWN = 4, REST = 320, FIRST_REST = 160;
	/** How long after one till he may cast one of his last seven by itself (ticks). */
	private static final int AFTER = 70;
	private static final int BOUND = 0xF0C04A, BINDS = 0x9C6BFF;

	/** A move as part of one: when the next may follow it (ticks into it, once it has done what it does), and how near his foe must be for it to follow another. */
	enum Part {
		BLAST(TheGatekeeper.BLAST, "blast", TheGatekeeper.BLAST_OUT + 4, 24.0),
		STORM(TheGatekeeper.STORM, "eldritch_storm", TheGatekeeper.STORM_OUT + 4, 32.0),
		VOLLEY(TheGatekeeper.VOLLEY, "mystic_volley", 38, 24.0),
		FIELD(TheGatekeeper.FIELD, "force_field", TheGatekeeper.FIELD_UP, 10.0),
		PASSAGE(TheGatekeeper.TELEPORT, "passage", 36, 40.0),
		BANDS(TheGatekeeper.SEIZE, "gripping_bands", TheGatekeeper.SEIZE_THROW + 4, 10.0),
		MACHINES(TheGatekeeper.CALL, "false_gatekeepers", TheGatekeeper.COME + 8, 32.0),
		EARTHBREAKER(TheGatekeeper.JUMP_START, "earthbreaker", 40, 18.0),
		KNEEL(TheGatekeeper.KNEEL, "kneel", 42, 9.0),
		SHACKLES(TheGatekeeper.SHACKLES, "shackles", 32, 14.0),
		LEVITATION(TheGatekeeper.LEVITATE, "levitation", 32, 12.0),
		VORTEX(TheGatekeeper.VORTEX, "vortex", 22, 18.0),
		SIPHON(TheGatekeeper.SIPHON, "life_siphon", 60, 10.0),
		HELLFIRE(TheGatekeeper.HELLFIRE, "hellfire", 32, 26.0),
		TEMPEST(TheGatekeeper.TEMPEST, "gatekeeper_storm", 24, 14.0),
		DOMINATION(TheGatekeeper.DOMINATE, "domination", 28, 17.0),
		RAY(TheGatekeeper.RAY, "disintegration_ray", GatekeeperLastSpells.RAY_OUT + 4, 28.0),
		STASIS(TheGatekeeper.STASIS, "temporal_stasis", 40, 12.0),
		WAVE(FalseGatekeeper.REPULSE, "repulsor_wave", FalseGatekeeper.REPULSE_OUT + 6, 8.0),
		CRY(FalseGatekeeper.SONIC, "sonic_disruptor", FalseGatekeeper.SONIC_OUT + 6, 12.0),
		MISSILES(FalseGatekeeper.MISSILES, "gauntlet_missiles", 32, 24.0);

		final int move, hands;
		final String key;
		final double far;

		Part(int move, String key, int hands, double far) {
			this.move = move;
			this.key = key;
			this.hands = hands;
			this.far = far;
		}

		boolean holds() {
			return this == BANDS || this == KNEEL || this == SHACKLES || this == LEVITATION || this == STASIS;
		}

		/** Whether it's there to be had only some of the time: with nothing guarding him lately, no machines about, monsters near. */
		boolean seldom() {
			return this == FIELD || this == MACHINES || this == DOMINATION;
		}

		Component title() {
			return Component.translatable("spell.jaymoskingdoms.gatekeeper." + this.key);
		}
	}

	/** The 27 of Andy's 51 he has every part of. The first begins it, with his foe no further off than {@code within}. */
	enum Combination {
		STORM_LANCE(24.0, Part.BLAST, Part.STORM),
		JUDGEMENT(7.0, Part.KNEEL, Part.BLAST),
		THUNDER_PASSAGE(32.0, Part.PASSAGE, Part.STORM),
		DREAD_ARRIVAL(32.0, Part.PASSAGE, Part.KNEEL),
		STORM_FIELD(8.0, Part.STORM, Part.FIELD),
		LIGHTNING_BANDS(10.0, Part.BANDS, Part.STORM),
		LEGION_VOLLEY(20.0, Part.MACHINES, Part.BLAST),
		WRATH_OF_THE_REALM(7.0, Part.KNEEL, Part.STORM),
		SOVEREIGN_FIELD(7.0, Part.KNEEL, Part.FIELD),
		RECKONING(7.0, Part.KNEEL, Part.BLAST, Part.STORM),
		CONQUEST(32.0, Part.PASSAGE, Part.KNEEL, Part.STORM),
		HELLSTORM(13.0, Part.HELLFIRE, Part.TEMPEST),
		SIEGEBREAKER(16.0, Part.MISSILES, Part.EARTHBREAKER),
		SHATTERPOINT(10.0, Part.CRY, Part.EARTHBREAKER),
		IRON_TEMPEST(4.5, Part.WAVE, Part.VORTEX),
		GRAVEWELL(12.0, Part.LEVITATION, Part.EARTHBREAKER),
		MISSILE_STORM(22.0, Part.MISSILES, Part.VOLLEY),
		RUIN_BEAM(24.0, Part.BLAST, Part.RAY),
		TYRANTS_GRASP(10.0, Part.BANDS, Part.SHACKLES),
		TOTAL_DOMINION(7.0, Part.DOMINATION, Part.KNEEL),
		EVENT_HORIZON(12.0, Part.STASIS, Part.VORTEX),
		THUNDERHEAD(13.0, Part.STORM, Part.TEMPEST),
		LIFE_THIEF(9.5, Part.VOLLEY, Part.SIPHON),
		SONIC_BOOM(4.5, Part.WAVE, Part.CRY),
		SHACKLED_STORM(12.0, Part.SHACKLES, Part.TEMPEST),
		BLINK_STRIKE(32.0, Part.PASSAGE, Part.EARTHBREAKER),
		GATEKEEPER_WRATH(22.0, Part.MISSILES, Part.HELLFIRE, Part.STORM);

		final double within;
		final List<Part> parts;

		Combination(double within, Part... parts) {
			this.within = within;
			this.parts = List.of(parts);
		}

		int bit() {
			return 1 << this.ordinal();
		}

		boolean holds() {
			return this.parts.stream().anyMatch(Part::holds);
		}

		boolean seldom() {
			return this.parts.stream().anyMatch(Part::seldom);
		}

		/** Its name, and what's in it in its order: what his foe reads as it begins. */
		Component title() {
			MutableComponent of = Component.empty();
			for (int i = 0; i < this.parts.size(); i++) {
				of.append(i == 0 ? "" : ", ").append(this.parts.get(i).title());
			}
			return Component.translatable("spell.jaymoskingdoms.gatekeeper.combined",
				Component.translatable("combination.jaymoskingdoms.gatekeeper." + this.name().toLowerCase(Locale.ROOT)), of);
		}
	}

	private final TheGatekeeper g;
	/** Which he has in this fight (a bit for each; 0: not drawn yet). */
	int drawn;
	/** Which he's in the middle of (null: none; the last part of one is a move like any other), and which part of it. */
	@Nullable Combination running;
	int at;
	private @Nullable Combination last;
	/** How long till he may begin another. */
	int rest = FIRST_REST;
	private boolean binding;

	GatekeeperCombinations(TheGatekeeper g) {
		this.g = g;
	}

	/** Whether a part of one is being weighed or begun just now: then he has his machines' three moves too. */
	boolean binding() {
		return this.binding;
	}

	// ---- which he has ----

	/** Whether he can cast every part of {@code c} in this fight. */
	boolean his(Combination c) {
		return c.parts.stream().allMatch(p -> p.move < TheGatekeeper.IMAGES || this.g.spells.has(p.move));
	}

	void draws(RandomSource random) {
		List<Combination> left = new ArrayList<>(Stream.of(Combination.values()).filter(this::his).toList());
		this.drawn = 0;
		boolean seldom = false;
		for (int i = 0; i < DRAWN && !left.isEmpty(); ) {
			Combination c = left.remove(random.nextInt(left.size()));
			// (no more than one he can only sometimes begin)
			if (!c.seldom() || !seldom) {
				seldom |= c.seldom();
				this.drawn |= c.bit();
				i++;
			}
		}
	}

	/** Those he has in this fight: none till the black wreath's suit is on him. */
	List<Combination> has() {
		if (!this.g.earnest() || !this.g.unmasked || this.g.stage() < TheGatekeeper.THIRD) {
			return List.of();
		}
		if (this.drawn == 0) {
			this.draws(this.g.getRandom());
		}
		return Stream.of(Combination.values()).filter(c -> (this.drawn & c.bit()) != 0).toList();
	}

	// ---- one after another ----

	/** (Server) each tick before his moves are looked to. */
	void tick() {
		int move = this.g.behaviorState();
		if (move == TheGatekeeper.UNMASK || move == TheGatekeeper.WREATHE || move == TheGatekeeper.CROWN) {
			this.running = null;
			this.rest = FIRST_REST;
			return;
		}
		if (this.running != null) {
			Part part = this.running.parts.get(this.at);
			if (move != part.move) {
				// (stopped in it, or they got clear)
				this.running = null;
			} else if (this.g.behaviorTicks() >= part.hands) {
				this.follows();
			}
			return;
		}
		if (this.rest > 0) {
			this.rest -= this.g.stage() == TheGatekeeper.KING ? 2 : 1;
			return;
		}
		if (move != 0 || !(this.g.level() instanceof ServerLevel level)) {
			return;
		}
		List<Combination> may = this.has().stream().filter(this::may).toList();
		if (may.size() > 1) {
			may = may.stream().filter(c -> c != this.last).toList();
		}
		if (!may.isEmpty()) {
			this.begins(level, may.get(this.g.getRandom().nextInt(may.size())));
		}
	}

	/** Whether he could begin {@code c} now, and have it mean something. */
	boolean may(Combination c) {
		LivingEntity target = this.g.getTarget();
		if (target == null || !this.g.reaches(c.within) || !this.g.hasLineOfSight(target) || this.g.spells.lastRest > 0 || c.holds() && !this.g.spells.mayHold()
			|| c.parts.contains(Part.FIELD) && !this.g.mayGuard()) {
			return false;
		}
		Part first = c.parts.getFirst();
		if (!this.g.behaviors().ready(first.move)) {
			return false;
		}
		if (first == Part.PASSAGE) {
			// (alone it's only for one far off, or when he's stuck)
			return !this.g.reaches(4.0);
		}
		this.binding = true;
		boolean can = this.g.behaviors().get(first.move).canStart(this.g, true);
		this.binding = false;
		return can;
	}

	void begins(ServerLevel level, Combination c) {
		this.running = c;
		this.last = c;
		this.at = 0;
		this.rest = REST;
		this.g.spells.lastRest = Math.max(this.g.spells.lastRest, AFTER);
		this.g.behaviors().start(c.parts.getFirst().move);
		this.g.tells(c.title());
		Fx.sigil(level, this.g.position().add(0.0, 0.06, 0.0), 2.6F, BOUND, 30);
		Fx.sigil(level, this.g.position().add(0.0, 0.07, 0.0), 1.7F, BINDS, 30);
		this.g.playSound(SoundEvents.ENCHANTMENT_TABLE_USE, 1.6F, 0.6F);
	}

	/** Straight into the next part, if it can still reach anybody. */
	private void follows() {
		Combination c = this.running;
		Part next = c.parts.get(this.at + 1);
		LivingEntity target = this.g.getTarget();
		if (target == null || !this.g.reaches(next.far) || !this.g.hasLineOfSight(target) || next == Part.FIELD && !(this.g.mayGuard() && this.g.onGround())) {
			this.running = null;
			return;
		}
		this.at++;
		if (this.at == c.parts.size() - 1) {
			this.running = null;
		}
		this.rest = REST;
		this.g.spells.lastRest = Math.max(this.g.spells.lastRest, AFTER);
		this.g.behaviors().follow(next.move);
		this.g.tells(next.title());
		if (c == Combination.LEGION_VOLLEY) {
			// (and those he called loose theirs with him)
			for (FalseGatekeeper m : this.g.machines()) {
				if (m.getTarget() != null) {
					m.moves().start(FalseGatekeeper.MISSILES);
				}
			}
		}
	}

	/** The fight's done: next time he has others. */
	void ends() {
		this.drawn = 0;
		this.running = null;
		this.last = null;
		this.rest = FIRST_REST;
	}
}
