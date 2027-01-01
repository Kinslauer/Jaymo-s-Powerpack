package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.Careers;
import com.jaymoskingdoms.player.faith.CordonFolk;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.OldAge;
import com.jaymoskingdoms.player.skills.Stats;
import com.jaymoskingdoms.VillagerHeritage;
import com.jaymoskingdoms.WorkTalk;
import com.mojang.serialization.Codec;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.illager.Evoker;
import net.minecraft.world.entity.monster.illager.Illusioner;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * An NPC's or a humanoid monster's own Might (0 to 100), for the build it shows ({@link StrongBodies}), how hard it hits and
 * how firmly it stands against a shove or a grab ({@link Saves}). NPCs have no attribute points, so Andy's pick (2026-12-08)
 * sets it from their life, the way their stamina is set ({@link NpcStamina#endurance}):
 * <ul>
 * <li>By who they are: rulers and guards strongest, raiders and the hard-work trades (smiths, miners, woodcutters, builders,
 * butchers, haulers) next, ordinary villagers less, elders least. The humanoid monsters by kind (a brute, a vindicator and
 * a wither skeleton are strong, a skeleton's bones and a caster weak).</li>
 * <li>Their blood's share: {@link #BLOOD_STEP} for each Might its heritage gives (Emberborn twice).</li>
 * <li>Some spread person to person ({@link #SPREAD}, by their id, so always the same).</li>
 * <li>A guard gains {@link #PER_FOE} with each foe they fell (kill or knock down), up to {@link #FOES_MOST} (saved).</li>
 * </ul>
 * It hits harder by what a player's Might does a point ({@link Stats#MIGHT}).
 */
public final class NpcMight {
	// ===== the knobs =================================================================================================
	static final int RULER = 60, GUARD = 55, RAIDER = 50, LABOUR = 45, VILLAGER = 25, CHILD = 15, ELDER = 10;
	/** The humanoid monsters: the walking dead, plain bones, a wither skeleton, a piglin, a brute, a vindicator, other illagers, a caster, a witch. */
	static final int DEAD = 40, BONES = 15, WITHER = 50, PIGLIN = 45, BRUTE = 70, VINDICATOR = 55, ILLAGER = 40, CASTER = 25, WITCH = 20;
	/** Might for each of the blood's own Might gifts; each one this much either side of theirs. */
	static final int BLOOD_STEP = Stats.STEP, SPREAD = 10;
	/** A guard's gain per foe felled, and the most it gains that way. */
	static final int PER_FOE = 1, FOES_MOST = 20;
	// ================================================================================================================

	/** Might won by a guard felling foes. Saved. */
	public static final AttachmentType<Integer> WON = AttachmentRegistry.create(JaymosKingdoms.id("npc_might_won"),
		builder -> builder.persistent(Codec.INT));

	/** Each foe counts once for whoever felled it (knocked down, then killed, is one). */
	private static final Set<LivingEntity> FELLED = Collections.newSetFromMap(new WeakHashMap<>());
	/** The damage share last put on each mob, so it's only touched when its Might moves. */
	private static final Map<Mob, Integer> DAMAGE = new WeakHashMap<>();

	private NpcMight() {
	}

	public static void clear() {
		FELLED.clear();
		DAMAGE.clear();
	}

	/** {@code mob}'s Might (0 to 100). */
	public static int might(Mob mob) {
		int base = base(mob);
		Heritage.Kind blood = VillagerHeritage.of(mob);
		if (blood != null) {
			base += blood.bonus(Stats.Stat.MIGHT) * BLOOD_STEP;
		}
		int spread = Math.floorMod(mob.getUUID().hashCode() * 17 + 3, SPREAD * 2 + 1) - SPREAD;
		return Math.clamp(base + spread + mob.getAttachedOrElse(WON, 0), 0, Stats.MAX);
	}

	/** Might by who {@code mob} is, before the blood, the spread and the foes felled. */
	static int base(Mob mob) {
		if (mob instanceof Folk folk) {
			int role = folk.role();
			Folk.Role spec = Folk.role(role);
			if (role == Folk.KING || role == Folk.LORD || role == Folk.CHIEF) {
				return RULER;
			}
			if (role == Folk.BARBARIAN) {
				return RAIDER;
			}
			if (spec != null && spec.combatant()) {
				return GUARD;
			}
			return spec != null && labour(spec.name()) ? LABOUR : VILLAGER;
		}
		if (mob instanceof CordonFolk) {
			return RULER;
		}
		if (mob instanceof Vindicator) {
			return VINDICATOR;
		}
		if (mob instanceof Evoker || mob instanceof Illusioner) {
			return CASTER;
		}
		if (mob instanceof AbstractIllager) {
			return ILLAGER;
		}
		if (mob instanceof Witch) {
			return WITCH;
		}
		if (mob instanceof PiglinBrute) {
			return BRUTE;
		}
		if (mob instanceof AbstractPiglin) {
			return mob.isBaby() ? CHILD : PIGLIN;
		}
		if (mob instanceof WitherSkeleton) {
			return WITHER;
		}
		if (mob instanceof AbstractSkeleton) {
			return BONES;
		}
		if (mob instanceof Zombie) {
			return DEAD;
		}
		if (mob.isBaby()) {
			return CHILD;
		}
		if (OldAge.elder(mob)) {
			return ELDER;
		}
		if (mob instanceof Villager v && McaCompat.isGuard(v)) {
			return GUARD;
		}
		if (NpcDodge.bandit(mob)) {
			return RAIDER;
		}
		Careers.Job trade = WorkTalk.trade(mob);
		if (trade == Careers.Job.SMITH || trade == Careers.Job.MINER || trade == Careers.Job.WOODCUTTER || trade == Careers.Job.BUILDER
			|| trade == Careers.Job.BUTCHER) {
			return LABOUR;
		}
		return VILLAGER;
	}

	/** A Kingdoms folk's work that builds the body. */
	private static boolean labour(String role) {
		return switch (role) {
			case "miner", "woodcutter", "puller", "farrier", "worker", "foreman" -> true;
			default -> false;
		};
	}

	/** A guard: one who fights for a realm or a village (not a camp's raider). */
	static boolean guard(Mob mob) {
		if (mob instanceof Folk folk) {
			Folk.Role spec = Folk.role(folk.role());
			return folk.role() != Folk.BARBARIAN && folk.role() != Folk.CHIEF && spec != null && spec.combatant();
		}
		return mob instanceof CordonFolk || mob instanceof Villager v && McaCompat.isGuard(v);
	}

	/** {@code guard} has felled {@code foe}: a little stronger for it (once per foe). */
	public static void felled(Mob guard, @Nullable LivingEntity foe) {
		if (foe == null || foe == guard || !guard(guard) || !FELLED.add(foe)) {
			return;
		}
		int won = guard.getAttachedOrElse(WON, 0);
		if (won < FOES_MOST) {
			guard.setAttached(WON, Math.min(FOES_MOST, won + PER_FOE));
		}
	}

	/** {@code mob}'s blows as much harder as a player's with its Might. */
	public static void hitsHarder(Mob mob, Identifier id) {
		AttributeInstance damage = mob.getAttribute(Attributes.ATTACK_DAMAGE);
		if (damage == null) {
			return;
		}
		int might = might(mob);
		Integer had = DAMAGE.get(mob);
		if (had != null && had == might && damage.getModifier(id) != null) {
			return;
		}
		DAMAGE.put(mob, might);
		if (might <= 0) {
			damage.removeModifier(id);
		} else {
			damage.addOrUpdateTransientModifier(new AttributeModifier(id, Stats.MIGHT * might, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		}
	}
}
