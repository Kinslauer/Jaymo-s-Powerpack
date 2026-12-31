package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Deafened;
import com.jaymoskingdoms.fight.combat.Will;
import com.jaymoskingdoms.night.undead.Thralls;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Casters who fight with a spell tome. Andy (2026-12-10), asked whether some casters should carry one: "yes, and they
 * should fight with all the same abilities and mana requirements we do".
 * <ul>
 * <li><b>Who:</b> court wizards and hermit wizards, court and camp necromancers, blood witches and camp shamans
 * ({@link #eligible}; not an orc camp's shaman, not a cleric). Each is rolled once, the first time they're about
 * ({@link #ROLLED}): one in {@link #CARRY_CHANCE} carries a tome, kept with them ({@link #TOME}).</li>
 * <li><b>Which tome</b> by role, as the tomes a slain caster drops ({@link Tomes#elementFor}): a necromancer's is death's,
 * a blood witch's blood's, a shaman's fire's, a wizard's any of the others. Its <b>page</b> is any spell their kind could
 * plausibly know ({@link #pool}), not only the tome's own element (a page of its own element casts harder, as yours).</li>
 * <li><b>How:</b> the staff stays in the main hand and the tome is worked in the off hand, as a Mage or Sorcerer works
 * one; they still cast their own staff spells (free, as before) and the tome besides. Its <b>bolts</b> are a player's
 * ({@link Tomes#loose}): a random mix of quick taps and charges held up to the full, with the same mana, damage and wait,
 * and they hit the first creature in the way, their own side too (Andy's pick). Its <b>page</b> is cast for the same
 * mana and waits the same as yours by the spell's tier; blood's spells are paid in their own blood and stop short of
 * {@link Hemomancy#MIN_LEFT}. Hushed (Spellbreaker), gagged or silenced, they can't; a camp's or a tyrant's caster
 * winds their page up as they do their staff spells, so a counterspell can answer it.</li>
 * <li><b>Mana:</b> as a player of their power ({@link Mana#power}): {@link Mana#MANA_PER_POWER} a point, and a born
 * caster's {@link Mana#NATURAL_REGEN} back each second. Their glow (seen by the attuned) dims as they spend it. Out of it,
 * they back off to the edge of their reach ({@link #BACK_OFF}) and wait for half of it back, staff spells still flying.</li>
 * <li><b>The book</b> floats open before them off the off hand's shoulder while they cast, as yours does ({@link Tomes#AFLOAT_OFF}).</li>
 * <li><b>When they fall</b> they always drop the tome they fought with, page still in it (the others keep the
 * {@link Tomes#CASTER_DROP} roll).</li>
 * </ul>
 */
public final class TomeCasters {
	/** How many of the eligible carry a tome. */
	static final float CARRY_CHANCE = 0.25F;
	/** The share of bolts that are quick taps (the rest are charged, anywhere up to a full charge). */
	static final float QUICK_SHARE = 0.5F;
	/** A short, random breath between one bolt's wait and the next (ticks), so they don't fire like a clock. */
	static final int BOLT_PAUSE = 12;
	/** At each chance to shoot with the page ready and paid for, how likely they cast it instead. */
	static final float PAGE_CHANCE = 0.5F;
	/** Out of mana: how far they back off (blocks), and the share of it they wait for before closing in again. */
	static final double BACK_OFF = 15.0;
	static final float RECOVER_SHARE = 0.5F;
	/** How far they look for one of their own to heal (a restoration bolt, mending) and how hurt they must be (share of health). */
	static final double HEAL_REACH = 16.0;
	static final float HURT_BELOW = 0.8F;
	/** Bulwark goes up with a foe this near (blocks). */
	static final double BULWARK_NEAR = 8.0;

	/** The spells each kind of caster might have in their tome's page. */
	static final List<String> NECROMANCER_PAGES = List.of("draining", "blight", "raising", "arcane");
	static final List<String> BLOOD_WITCH_PAGES = List.of("blood_grip", "hemorrhage", "draining", "blight");
	static final List<String> SHAMAN_PAGES = List.of("fire", "warding", "mending", "harrying_gale");
	static final List<String> WIZARD_PAGES = List.of("arcane", "fire", "warding", "mending", "sanctuary", "bulwark", "tide_pearl", "harrying_gale");

	/** Whether this caster has been rolled for a tome yet. Saved. */
	public static final AttachmentType<Boolean> ROLLED = AttachmentRegistry.create(JaymosKingdoms.id("tome_caster_rolled"),
		builder -> builder.persistent(Codec.BOOL));
	/** The tome they carry (with its page). Saved. */
	public static final AttachmentType<ItemStack> TOME = AttachmentRegistry.create(JaymosKingdoms.id("tome_caster_tome"),
		builder -> builder.persistent(ItemStack.OPTIONAL_CODEC));
	/** Their mana now (filled to the most at first). Saved. */
	public static final AttachmentType<Float> MANA = AttachmentRegistry.create(JaymosKingdoms.id("tome_caster_mana"),
		builder -> builder.persistent(Codec.FLOAT));

	/** A charge being held: since when, for how long, at whom. */
	private record Charge(long since, int ticks, LivingEntity at) {
	}

	/** What a caster is doing with their tome just now. */
	private static final class State {
		@Nullable Charge charge;
		long boltReady, pageReady, lastShot = Long.MIN_VALUE / 2;
		int stamp;
		boolean recovering;
		/** Their side's foes and friends, as the office they hold sees them. */
		Predicate<LivingEntity> foe = e -> false, ally = e -> false;
		int faction = -1;
	}

	private static final Map<LivingEntity, State> STATES = new WeakHashMap<>();
	/** Whom a spell being cast for them is cast at ({@link Arcana#sighted}). */
	private static final Map<LivingEntity, LivingEntity> AIMS = new WeakHashMap<>();

	private TomeCasters() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			STATES.clear();
			AIMS.clear();
		});
		// the tome they fought with, always, page and all
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (carries(entity) && entity.level() instanceof ServerLevel level) {
				entity.spawnAtLocation(level, entity.getAttached(TOME).copy());
				entity.removeAttached(TOME);
			}
		});
	}

	// ---- who -----------------------------------------------------------------------------------------------------------

	/** Whether {@code role} is one of the casters who may carry a tome. */
	static boolean eligible(int role) {
		return role == Sorcery.WIZARD || role == Sorcery.NECROMANCER || role == Sorcery.BLOOD_WITCH || role == Sorcery.SHAMAN;
	}

	/** Whether {@code e} carries a tome to fight with. */
	public static boolean carries(LivingEntity e) {
		ItemStack tome = e.getAttached(TOME);
		return tome != null && Tomes.isTome(tome);
	}

	/** The spells {@code role}'s kind might have on their page. */
	static List<String> pool(int role) {
		return switch (role) {
			case Sorcery.NECROMANCER -> NECROMANCER_PAGES;
			case Sorcery.BLOOD_WITCH -> BLOOD_WITCH_PAGES;
			case Sorcery.SHAMAN -> SHAMAN_PAGES;
			default -> WIZARD_PAGES;
		};
	}

	/** Rolls {@code w} once for a tome: one in {@link #CARRY_CHANCE}, of their role's element, with a page they could know. */
	private static void roll(Worker w) {
		PathfinderMob mob = w.mob();
		mob.setAttached(ROLLED, true);
		RandomSource random = mob.getRandom();
		if (random.nextFloat() >= CARRY_CHANCE) {
			return;
		}
		String element = Tomes.elementFor(w.role(), random);
		ItemStack tome = new ItemStack(Tomes.TOMES.get(element));
		List<String> pages = pool(w.role());
		tome.set(Tomes.PAGE, pages.get(random.nextInt(pages.size())));
		mob.setAttached(TOME, tome);
		// their power is what their mana is reckoned from
		ManaFolk.attuneIfMagic(mob);
		mob.setAttached(MANA, most(mob));
	}

	// ---- mana ----------------------------------------------------------------------------------------------------------

	/** The most mana {@code mob} holds: as a player of the same power. */
	static float most(LivingEntity mob) {
		return Math.max(1, Mana.power(mob)) * Mana.MANA_PER_POWER;
	}

	static float mana(LivingEntity mob) {
		return Math.min(most(mob), mob.getAttachedOrElse(MANA, most(mob)));
	}

	private static void setMana(LivingEntity mob, float mana) {
		float most = most(mob);
		mana = Mth.clamp(mana, 0.0F, most);
		mob.setAttached(MANA, mana);
		int glow = Math.round(mana / most * Mana.GLOW_STEPS);
		if (mob.getAttachedOrElse(Mana.GLOW, -1) != glow) {
			mob.setAttached(Mana.GLOW, glow);
		}
	}

	private static boolean canPay(LivingEntity mob, float cost) {
		return mana(mob) >= cost;
	}

	private static void pay(LivingEntity mob, State state, float cost) {
		setMana(mob, mana(mob) - cost);
		if (mana(mob) < Tomes.QUICK_MANA) {
			state.recovering = true;
		}
	}

	/** How hard {@code w}'s magic hits through a tome: a wizard as a Mage, the rest as Sorcerers; then a share of their power. */
	static float strength(Worker w) {
		float base = w.role() == Sorcery.WIZARD ? Tomes.MAGE_STRENGTH : Tomes.SORCERER_STRENGTH;
		return base * (Tomes.POWER_BASE + Tomes.POWER_PER_POINT * Math.max(1, Mana.power(w.mob())));
	}

	// ---- for the spells ----------------------------------------------------------------------------------------------

	/** Whom a spell {@code caster} is casting is cast at (their "sight"), or null. */
	static @Nullable LivingEntity aim(LivingEntity caster) {
		LivingEntity at = AIMS.get(caster);
		return at != null && at.isAlive() && at.level() == caster.level() ? at : null;
	}

	/** Whether {@code e} is a foe of {@code caster}'s side. */
	static boolean isFoe(LivingEntity caster, LivingEntity e) {
		State state = STATES.get(caster);
		return state != null ? state.foe.test(e) : e instanceof net.minecraft.world.entity.monster.Enemy;
	}

	/** {@code caster}'s side (a faction id), or -1. */
	static int faction(LivingEntity caster) {
		return caster instanceof Worker w ? w.factionId() : -1;
	}

	/**
	 * {@code keep} (how far a caster keeps from their foe), or further when they're out of mana and waiting for it
	 * ({@link #BACK_OFF}).
	 */
	static double keepAway(LivingEntity mob, double keep) {
		State state = STATES.get(mob);
		return state != null && state.recovering ? Math.max(keep, BACK_OFF) : keep;
	}

	// ---- every tick ------------------------------------------------------------------------------------------------------

	/**
	 * A caster's tick (from their office's step, every tick): rolled once; then for one with a tome, mana back, their side
	 * remembered for the spells, a held charge carried on and loosed, and the book back in hand once they stop.
	 */
	static void tick(ServerLevel level, Worker w, Predicate<LivingEntity> foe, Predicate<LivingEntity> ally) {
		PathfinderMob mob = w.mob();
		if (!eligible(w.role())) {
			return;
		}
		if (!mob.hasAttached(ROLLED)) {
			roll(w);
		}
		if (!carries(mob)) {
			return;
		}
		State state = STATES.computeIfAbsent(mob, m -> new State());
		state.foe = foe;
		state.ally = ally;
		state.faction = w.factionId();
		if (mob.tickCount % 20 == 0) {
			setMana(mob, mana(mob) + Mana.NATURAL_REGEN);
			if (state.recovering && mana(mob) >= most(mob) * RECOVER_SHARE) {
				state.recovering = false;
			}
		}
		long now = level.getGameTime();
		if (state.charge != null) {
			charging(level, w, state, now);
		} else if (mob.hasAttached(Tomes.AFLOAT_OFF) && now - state.lastShot > Tomes.FLOAT_LINGER) {
			mob.removeAttached(Tomes.AFLOAT_OFF);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.BOOK_PUT, SoundSource.HOSTILE, 0.5F, 1.1F);
		}
	}

	// ---- the fight -------------------------------------------------------------------------------------------------------

	/**
	 * {@code w} in reach and sight of {@code foe} (from their office's fight): the tome to the off hand, then a page cast
	 * or a bolt begun when its wait is over and they can pay. {@code caster}: their office as a {@link Sorcery.Caster}, so
	 * a page winds up where a counterspell can answer it (null: cast at once, as a court wizard's staff spells are).
	 */
	static void fight(ServerLevel level, Worker w, LivingEntity foe, Sorcery.@Nullable Caster caster) {
		PathfinderMob mob = w.mob();
		if (!carries(mob)) {
			return;
		}
		State state = STATES.get(mob);
		if (state == null) {
			return;
		}
		ItemStack tome = mob.getAttached(TOME);
		if (!Tomes.isTome(mob.getOffhandItem())) {
			mob.setItemSlot(EquipmentSlot.OFFHAND, tome.copy());
			// (the tome that drops is theirs, once: TOME)
			mob.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
		}
		if (state.charge != null || Will.hushed(mob) || state.recovering) {
			return;
		}
		long now = level.getGameTime();
		RandomSource random = mob.getRandom();
		String spell = Tomes.page(tome);
		if (spell != null && now >= state.pageReady && random.nextFloat() < PAGE_CHANCE && SpellParts.canSpeak(mob)
			&& castPage(level, w, state, tome, spell, foe, caster, now)) {
			return;
		}
		if (now < state.boltReady) {
			return;
		}
		if (!canPay(mob, Tomes.QUICK_MANA)) {
			state.recovering = true;
			return;
		}
		String element = ((Tomes.Tome) tome.getItem()).element;
		LivingEntity at = element.equals("restoration") ? healTarget(level, mob, state, foe) : foe;
		if (at == null) {
			return;
		}
		int ticks = random.nextFloat() < QUICK_SHARE ? Tomes.QUICK_TICKS
			: Tomes.QUICK_TICKS + 1 + random.nextInt(Tomes.FULL_TICKS - Tomes.QUICK_TICKS);
		state.charge = new Charge(now, ticks, at);
		rise(level, mob, state, now);
	}

	/** A charge held, a tick on: glyphs off the pages, a chime at the full; let go once it's held as long as meant. */
	private static void charging(ServerLevel level, Worker w, State state, long now) {
		PathfinderMob mob = w.mob();
		Charge charge = state.charge;
		ItemStack tome = mob.getAttached(TOME);
		if (!mob.isAlive() || !charge.at().isAlive() || Will.hushed(mob) || !Tomes.isTome(mob.getOffhandItem())) {
			state.charge = null;
			return;
		}
		String element = ((Tomes.Tome) tome.getItem()).element;
		int held = (int) (now - charge.since());
		face(mob, charge.at().getBoundingBox().getCenter());
		state.lastShot = now;
		if (held >= Tomes.BAR_FROM && held % Tomes.CHARGE_EVERY == 0) {
			Tomes.shed(level, book(mob), element, Tomes.glyphs(element) * (Tomes.CHARGE_MIN + Tomes.charge(held) * Tomes.CHARGE_GROWTH));
		}
		if (held == Tomes.FULL_TICKS) {
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 0.8F, 1.6F);
		}
		if (held < charge.ticks()) {
			return;
		}
		state.charge = null;
		float f = Tomes.charge(held);
		float cost = Tomes.QUICK_MANA + f * (Tomes.FULL_MANA - Tomes.QUICK_MANA);
		if (f > 0.0F && !canPay(mob, cost)) {
			f = 0.0F;
			cost = Tomes.QUICK_MANA;
		}
		if (!canPay(mob, cost)) {
			state.recovering = true;
			return;
		}
		pay(mob, state, cost);
		state.boltReady = now + Math.round(Tomes.QUICK_GAP + f * (Tomes.FULL_GAP - Tomes.QUICK_GAP)) + mob.getRandom().nextInt(BOLT_PAUSE + 1);
		Vec3 start = book(mob);
		Vec3 dir = charge.at().getBoundingBox().getCenter().subtract(start);
		if (dir.lengthSqr() < 1.0E-4) {
			dir = mob.getLookAngle();
		}
		Tomes.loose(level, mob, element, start, dir, f, strength(w));
		Casting.gesture(mob, Casting.Gesture.PUSH, element.equals("blood") ? Casting.BLOOD : Absorption.colour(element), true);
		Tomes.shed(level, start, element, Tomes.glyphs(element) * (Tomes.SHOT_MIN + f * Tomes.SHOT_GROWTH));
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), Spellcraft.sound(element), SoundSource.HOSTILE, 0.8F, 1.5F - 0.4F * f);
		Mana.ripple(mob, element.equals("restoration") ? Mana.HEAL : Mana.HARM);
	}

	/** The page: cast at whom it's for (if anyone needs it), paid for in mana or blood, and the book waits its tier. */
	private static boolean castPage(ServerLevel level, Worker w, State state, ItemStack tome, String spell, LivingEntity foe,
		Sorcery.@Nullable Caster caster, long now) {
		PathfinderMob mob = w.mob();
		int tier = Mth.clamp(Tomes.TIER.getOrDefault(spell, 2), 1, Tomes.COOLDOWN.length);
		boolean blood = ForbiddenArts.blood(spell);
		float cost = blood ? Hemomancy.cost(spell) : Tomes.MANA[tier - 1];
		if (blood ? mob.getHealth() - cost < Hemomancy.MIN_LEFT : !canPay(mob, cost)) {
			return false;
		}
		LivingEntity at = target(level, mob, state, spell, foe);
		if (at == null) {
			return false;
		}
		String element = ((Tomes.Tome) tome.getItem()).element;
		boolean own = element.equals(Tomes.SPELL_ELEMENT.get(spell));
		float power = strength(w) * (own ? Tomes.OWN_PAGE : 1.0F);
		// the wait starts now either way, so a page snuffed by a counterspell isn't tried again at once
		state.pageReady = now + Tomes.COOLDOWN[tier - 1];
		Runnable cast = () -> {
			if (!mob.isAlive() || Will.hushed(mob) || !SpellParts.canSpeak(mob) || blood && mob.getHealth() - cost < Hemomancy.MIN_LEFT
				|| !blood && !canPay(mob, cost)) {
				return;
			}
			face(mob, at.getBoundingBox().getCenter());
			AIMS.put(mob, at);
			boolean took;
			try {
				// ears ringing from a blast: the words go wrong, and it's spent for nothing
				took = Deafened.spoils(mob) || cast(spell, level, mob, power);
			} finally {
				AIMS.remove(mob);
			}
			if (!took) {
				return;
			}
			if (blood) {
				mob.setHealth(mob.getHealth() - cost);
				Hemomancy.splash(level, mob, 6);
			} else {
				pay(mob, state, cost);
			}
			Mana.ripple(mob, Mana.intent(spell));
			Casting.gesture(mob, Casting.of(spell), Casting.colour(spell), true);
			rise(level, mob, state, level.getGameTime());
			Tomes.shed(level, book(mob), element, Tomes.glyphs(element) * (Tomes.CAST_MIN + tier * Tomes.CAST_PER_TIER));
		};
		if (caster != null) {
			// a camp's or a tyrant's caster winds it up as their staff spells, where a counterspell can answer it
			if (!Counterspell.wind(caster, cast)) {
				return false;
			}
		} else {
			cast.run();
		}
		return true;
	}

	/** Whom {@code spell} is for just now, or null if it would do no good: a foe, a hurt friend, their own side round them. */
	private static @Nullable LivingEntity target(ServerLevel level, PathfinderMob mob, State state, String spell, LivingEntity foe) {
		return switch (spell) {
			case "mending" -> healTarget(level, mob, state, null);
			case "sanctuary" -> healTarget(level, mob, state, null) != null ? mob : null;
			case "warding" -> anyFighting(level, mob, state) ? mob : null;
			case "bulwark" -> mob.distanceTo(foe) <= BULWARK_NEAR ? mob : null;
			case "raising" -> Thralls.count(mob.getUUID()) < Sorcery.MAX_THRALLS ? foe : null;
			default -> foe;
		};
	}

	/** {@code spell} cast by {@code mob} at {@code power}, at whom {@link #aim} says: true if it took. */
	private static boolean cast(String spell, ServerLevel level, PathfinderMob mob, float power) {
		return switch (spell) {
			case "raising" -> Arcana.raising(level, mob, power);
			case "draining" -> Arcana.draining(level, mob, power);
			case "fire" -> Arcana.fire(level, mob, power);
			case "arcane" -> Arcana.arcane(level, mob, power);
			case "warding" -> ward(level, mob, power);
			case "mending" -> Restoration.mending(level, mob, power);
			case "sanctuary" -> Restoration.sanctuary(level, mob, power);
			case "blight" -> Necromancy.blightSpell(level, mob, power);
			case "hemorrhage" -> Hemomancy.hemorrhage(level, mob, power, false);
			case "blood_grip" -> Hemomancy.gripSpell(level, mob, power);
			default -> SorceryPicks.ours(spell) && SorceryPicks.cast(spell, level, mob, power);
		};
	}

	/**
	 * Warding off a tome, as {@link Arcana} wards the players round a player who reads it: their own side round them
	 * (themselves too) take its absorption for as long, broken as any held spell is.
	 */
	private static boolean ward(ServerLevel level, PathfinderMob mob, float power) {
		State state = STATES.get(mob);
		List<LivingEntity> warded = new ArrayList<>();
		warded.add(mob);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(Arcana.SCROLL_WARD_RANGE),
			e -> e != mob && e.isAlive() && state != null && state.ally.test(e))) {
			warded.add(e);
		}
		int ticks = (int) (Arcana.SCROLL_WARD_TICKS * power);
		Concentration.hold(mob, "warding", ticks, () -> warded.forEach(e -> e.removeEffect(MobEffects.ABSORPTION)));
		for (LivingEntity e : warded) {
			e.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, ticks, Arcana.SCROLL_WARD_LEVEL), mob);
			level.sendParticles(Fx.LIGHT, e.getX(), e.getY() + 1.0, e.getZ(), 14, 0.4, 0.6, 0.4, 0.02);
		}
		Fx.spectacle("D5", level, mob.position(), "nextsoft01/magicshield", 0.95F, 22); // D5
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.0F, 1.4F);
		return true;
	}

	/** The worst hurt of their own side in reach and sight (themselves too), else {@code orElse} if it's one of the undead. */
	private static @Nullable LivingEntity healTarget(ServerLevel level, PathfinderMob mob, State state, @Nullable LivingEntity orElse) {
		LivingEntity worst = mob.getHealth() < mob.getMaxHealth() * HURT_BELOW ? mob : null;
		float worstShare = worst == null ? HURT_BELOW : mob.getHealth() / mob.getMaxHealth();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(HEAL_REACH),
			e -> e != mob && e.isAlive() && !Downed.isDowned(e) && state.ally.test(e) && Restoration.friend(mob, e))) {
			float share = e.getHealth() / e.getMaxHealth();
			if (share < worstShare && mob.getSensing().hasLineOfSight(e)) {
				worst = e;
				worstShare = share;
			}
		}
		if (worst != null) {
			return worst;
		}
		return orElse != null && Restoration.undead(orElse) ? orElse : null;
	}

	/** Whether anyone of their side round them is fighting (worth a ward). */
	private static boolean anyFighting(ServerLevel level, PathfinderMob mob, State state) {
		return !level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(Arcana.SCROLL_WARD_RANGE),
			e -> e != mob && e.isAlive() && state.ally.test(e) && Casters.foeOf(e) != null).isEmpty();
	}

	// ---- the book afloat -----------------------------------------------------------------------------------------------

	/** The book rises (a leaf turns, glyphs stream) or stays afloat. */
	private static void rise(ServerLevel level, PathfinderMob mob, State state, long now) {
		state.lastShot = now;
		if (mob.hasAttached(Tomes.AFLOAT_OFF)) {
			return;
		}
		state.stamp = state.stamp % 1000 + 1;
		mob.setAttached(Tomes.AFLOAT_OFF, state.stamp);
		ItemStack tome = mob.getAttached(TOME);
		if (tome != null && tome.getItem() instanceof Tomes.Tome book) {
			Tomes.shed(level, book(mob), book.element, Tomes.glyphs(book.element) * Tomes.RISE_BURST);
		}
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 0.7F, 1.2F);
	}

	/** Where the pages are: the book afloat off the off hand's shoulder, or in the hand. */
	private static Vec3 book(LivingEntity mob) {
		if (mob.hasAttached(Tomes.AFLOAT_OFF)) {
			return Tomes.floatAt(mob.getEyePosition(), mob.getYHeadRot(), mob.getXRot(), Tomes.floatsRight(mob, true));
		}
		return mob.getEyePosition().add(mob.getLookAngle().scale(0.7)).add(0.0, -0.3, 0.0);
	}

	/** Turns {@code mob} (body, head and eyes) to {@code at}, so what it casts goes where it means it to. */
	private static void face(LivingEntity mob, Vec3 at) {
		Vec3 d = at.subtract(mob.getEyePosition());
		double flat = Math.sqrt(d.x * d.x + d.z * d.z);
		float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float) -(Mth.atan2(d.y, flat) * Mth.RAD_TO_DEG);
		mob.setYRot(yaw);
		mob.setYHeadRot(yaw);
		mob.yBodyRot = yaw;
		mob.setXRot(pitch);
	}
}
