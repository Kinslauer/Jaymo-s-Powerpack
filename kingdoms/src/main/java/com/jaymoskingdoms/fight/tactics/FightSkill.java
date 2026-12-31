package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Learners;
import com.jaymoskingdoms.Orcs;
import com.jaymoskingdoms.OutlawLords;
import com.jaymoskingdoms.Ranks;
import com.jaymoskingdoms.Veterans;
import com.jaymoskingdoms.player.gear.WeaponForms;
import com.jaymoskingdoms.Worker;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import org.jspecify.annotations.Nullable;

/**
 * How well a person fights with their weapon. Andy (2026-12-12): NPCs should use all our tactics, but "the stances
 * should show prowess with the weapon and should require skill to perform effectively". From his pick page, four steps,
 * each from what the game already knows about the fighter ({@link #judge}):
 * <ul>
 * <li>{@link #GREEN}: militia, new hires, townsfolk and unskilled bandits. They keep the old loose carry (no stance), swing
 * two blows of a combo, rarely parry and never feint.</li>
 * <li>{@link #TRAINED}: soldiers, realm guards, illagers, camp raiders and bandits who fight with a pair. The stances and
 * the breather, the windup and recovery, and half the time a technique out of a bind ({@code Bind}).</li>
 * <li>{@link #VETERAN}: knights and veteran-grade fighters.</li>
 * <li>{@link #MASTER}: leaders, captains, assassins, elite guards and veterans of 12 or more days
 * ({@link WeaponForms#experienced}). Some masters of a realm's army carry a pair, and masters may switch grip.</li>
 * </ul>
 * Swings, parries and feints grow step by step ({@link #handful}, {@link #parryChance}, {@link #feintChance}).
 * Synced to everyone (the client's stances read it), not saved: it is judged again as the person fights.
 */
public final class FightSkill {
	public static final AttachmentType<Integer> SKILL = AttachmentRegistry.create(JaymosKingdoms.id("fight_skill"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	public static final int GREEN = 0, TRAINED = 1, VETERAN = 2, MASTER = 3;

	/** Judged again every this many ticks while it fights (its rank, its days, what it holds can change). */
	static final int LOOK_EVERY = 100;
	/** The chance at each step to read a blow caught with the guard down and snap the parry ({@link MobParry}). */
	private static final float[] PARRY = {0.05F, 0.12F, 0.25F, 0.35F};
	/** The chance at each step to feint a swing at a player ({@link MobCombat}). */
	private static final float[] FEINT = {0.0F, 0.10F, 0.30F, 0.40F};
	/** Steps a hired companion has learned ({@code Learners}) for trained, veteran and master. */
	static final int LEARNED_TRAINED = 4, LEARNED_VETERAN = 10, LEARNED_MASTER = 16;

	private static final boolean MCA = FabricLoader.getInstance().isModLoaded("mca");

	private FightSkill() {
	}

	/** Common init (with {@link FightStances}): the attachment is registered as the class loads, on both sides. */
	static void register() {
		// calling this loads the class, and with it SKILL
	}

	/** {@code e}'s step: {@link #GREEN} until judged. */
	public static int of(@Nullable Entity e) {
		Integer skill = e == null ? null : e.getAttached(SKILL);
		return skill == null ? GREEN : skill;
	}

	/** (Powers, reflected: a downed fighter's options) {@code e}'s step, or -1 for one never judged (not a person). */
	public static int step(@Nullable Entity e) {
		Integer skill = e == null ? null : e.getAttached(SKILL);
		return skill == null ? -1 : skill;
	}

	/** Whether {@code e} is at {@code step} or above. */
	public static boolean atLeast(@Nullable Entity e, int step) {
		return of(e) >= step;
	}

	/** (FightStances, every AI step of a person) judges it when first seen, then every {@link #LOOK_EVERY} ticks. */
	static void aiStep(Mob mob) {
		if (mob.hasAttached(SKILL) && (mob.tickCount + mob.getId()) % LOOK_EVERY >= FightStances.STEP) {
			return;
		}
		int skill = judge(mob);
		Integer now = mob.getAttached(SKILL);
		if (now == null || now != skill) {
			mob.setAttached(SKILL, skill);
		}
	}

	/** What {@code mob}'s step is, from its rank, its grade, its days and its kind. */
	public static int judge(Mob mob) {
		if (WeaponForms.experienced(mob) || OutlawLords.is(mob)) {
			return MASTER;
		}
		int code = Ranks.of(mob);
		if (code >= 0) {
			int step = Ranks.step(code);
			return step >= Ranks.LEADER ? MASTER : step >= Ranks.KNIGHT ? VETERAN : step >= Ranks.SOLDIER ? TRAINED : GREEN;
		}
		if (Veterans.grade(mob) >= Veterans.VETERAN) {
			return VETERAN;
		}
		if (MCA) {
			int learned = learned(mob);
			if (learned >= LEARNED_TRAINED) {
				return learned >= LEARNED_MASTER ? MASTER : learned >= LEARNED_VETERAN ? VETERAN : TRAINED;
			}
		}
		if (mob instanceof AbstractIllager || OutlawLords.man(mob)) {
			return TRAINED;
		}
		if (mob instanceof Worker w) {
			int role = w.role();
			if (role == Orcs.GRUNT || role == Orcs.WARCHIEF) {
				return TRAINED;
			}
			if (role == Folk.BARBARIAN || role == Folk.CHIEF) {
				return !NpcDodge.bandit(mob) || DualBlades.dual(mob) ? TRAINED : GREEN;
			}
		}
		return GREEN;
	}

	/** (MCA) the steps a companion has learned in fights ({@code Learners}): 0 for one who has none. */
	private static int learned(LivingEntity e) {
		return Learners.steps(e.getAttachedOrElse(Learners.WINS, 0));
	}

	/** (Andy's pick m1, 2026-12-16) The share of its weapon's whole pool of swings a veteran keeps in its handful. */
	static final float VETERAN_SHARE = 0.75F;
	/** The fewest swings a veteran keeps. */
	static final int VETERAN_LEAST = 4;

	/**
	 * (Andy's pick m1, 2026-12-16) How many of the {@code pool} swings of its weapon (its own attacks and the swings offered
	 * after them) {@code mob} throws: two green, three or four trained (the same always, by who it is), most of them a
	 * veteran, every one a master.
	 */
	static int handful(Mob mob, int pool) {
		int step = of(mob);
		int length = switch (step) {
			case GREEN -> 2;
			case TRAINED -> 3 + Math.floorMod(mob.getUUID().hashCode(), 2);
			case VETERAN -> Math.max(VETERAN_LEAST, (int) Math.ceil(pool * VETERAN_SHARE));
			default -> pool;
		};
		return Math.min(pool, length);
	}

	/** (MobParry) its chance to snap a parry with its guard down. */
	static float parryChance(Mob mob) {
		return PARRY[of(mob)];
	}

	/** (MobCombat) its chance to feint a swing at a player. */
	static float feintChance(Mob mob) {
		return FEINT[of(mob)];
	}
}
