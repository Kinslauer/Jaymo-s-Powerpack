package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.world.animals.Strays;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Getting the downed out of danger before getting them up. Andy (2026-12-09), after Frigyes knelt to tend him while the
 * diggers that had chased him down finished him: "anyone willing to revive you should pick you up and take you to a safe
 * place ... if they cannot do so safely, they should fight or run." His picks (the downed-rescue page), for everyone who
 * comes to bring someone round, a settlement's helpers ({@link Downed}) and a side's medics ({@link FieldMedics}) alike,
 * and for a downed villager as much as a player:
 * <ul>
 * <li><b>Danger</b> ({@link #foes}): a foe on its feet within {@link #DANGER} that's after the body or the helper, or hurt
 * either in the last {@link #HURT_RECENT} ticks. With none, they tend where the body lies, as before.</li>
 * <li><b>Carried to safety</b>: a helper over {@link #HALE} of their health shoulders them, a hurt one drags them, to the
 * nearest of: inside a building in a settlement, beside a guard on his feet, or {@link #SAFE_FAR} from every foe and out of
 * their sight ({@link #spot}); set down there and tended. At most {@link #CARRY_MOST} blocks or {@link #CARRY_TICKS}.</li>
 * <li><b>Can't, safely</b> (a foe right on them, {@link #MOST_FOES} or more, the helper under {@link #SPENT} of their health,
 * no safe spot, or the foes kept up the whole way): by temperament ({@link #fights}) they stand over them and fight, then
 * tend once it's clear, or run and shout for help ({@link #run}, {@link #call}): a guard, or the body's companion, within
 * {@link #SHOUT} comes the same way, and the runner comes back once it's clear if nobody else has.</li>
 * <li>Unarmed, a fighter grabs the nearest stick, tool or rock (a loose rock off the ground) first, else fights bare-handed.</li>
 * <li>{@link #feed}: a rescuer who finds a player starving gives them food from their own pack before tending (the greedy
 * charge for it, the spiteful don't).</li>
 * </ul>
 */
final class Rescue {
	/** Danger: a foe this near the body (blocks), after them or having hurt them this lately (ticks). */
	static final double DANGER = 16.0;
	static final long HURT_RECENT = 200L;
	/** A foe this near the body is right on them: no carrying them off (blocks). So many foes is too many. */
	static final double ON_TOP = 3.0;
	static final int MOST_FOES = 4;
	/** At this share of their health a helper shoulders the body; under the second, they're too spent to carry or fight on. */
	static final float HALE = 0.6F, SPENT = 0.3F;
	/** Safe: this far from every foe in the open; a roof looked for this far round; a guard this near the body, with no foe this near him. */
	static final double SAFE_FAR = 24.0, ROOF_REACH = 32.0, GUARD_REACH = 48.0, GUARD_CLEAR = 8.0;
	/** The furthest a carry goes (blocks, from where it started), the longest (ticks); stopped this long without headway, it's over. */
	static final double CARRY_MOST = 64.0;
	static final int CARRY_TICKS = 1200, STUCK_TICKS = 60;
	/** A shout for help carries this far (blocks). */
	static final double SHOUT = 32.0;
	/** A weapon looked for this near (blocks), for this long at most (ticks). */
	static final double ARM_REACH = 6.0;
	static final int ARM_TICKS = 80;
	/** A blow every this many ticks; bare fists and a stick or rock hit for this much. */
	static final int SWING_TICKS = 20;
	static final float FIST = 1.0F, STICK = 1.5F, ROCK = 2.0F;
	/** A foe no taller than this is small: the kindhearted, the cheerful, the proud and the suspicious take it on. */
	static final double SMALL = 1.3;
	/** A player at or under this much food is starving: their rescuer feeds them first. */
	static final int STARVING = 6;
	/** How long the downed remember who ran from them (ticks): the runner comes back once it's clear. */
	static final long RUNNER_TICKS = 20L * 60 * 5;
	/** Lines per moment. */
	static final int LINES = 2;

	enum Act { CARRY, FIGHT, RUN }

	enum Step { BUSY, TEND, LEAVE }

	/** What a helper is doing about the danger. */
	static final class Job {
		Act act;
		@Nullable Vec3 to;
		Vec3 from;
		int ticks, swung = -SWING_TICKS, still;
		Vec3 last;
		@Nullable LivingEntity foe;
		boolean armed;
		@Nullable ItemEntity fetching;
		@Nullable BlockPos rock;
		int arming;

		Job(Act act, PathfinderMob helper) {
			this.act = act;
			this.from = helper.position();
			this.last = helper.position();
		}
	}

	/** Who ran from each downed one, and when (game time). */
	private record Ran(PathfinderMob who, long at) {
	}

	private static final Map<LivingEntity, Ran> RUNNERS = new WeakHashMap<>();
	/** Offsets round a body for a roof, nearest first. */
	private static final List<int[]> AROUND = new ArrayList<>();

	static {
		int r = (int) ROOF_REACH;
		for (int dx = -r; dx <= r; dx += 2) {
			for (int dz = -r; dz <= r; dz += 2) {
				if (dx * dx + dz * dz <= r * r) {
					AROUND.add(new int[] {dx, dz});
				}
			}
		}
		AROUND.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
	}

	private Rescue() {
	}

	// ---- danger ----------------------------------------------------------------------------------------------------------

	/** The foes round {@code body} ({@link #DANGER}): after it or {@code helper}, or that hurt either lately. Nearest first. */
	static List<LivingEntity> foes(ServerLevel level, LivingEntity body, LivingEntity helper) {
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, body.getBoundingBox().inflate(DANGER),
			e -> e != body && e != helper && e.isAlive() && !e.isRemoved() && !Downed.isDowned(e)
				&& !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
			if (e.distanceToSqr(body) <= DANGER * DANGER
				&& (after(e, body) || after(e, helper) || hurtLately(body, e) || hurtLately(helper, e))) {
				out.add(e);
			}
		}
		out.sort(Comparator.comparingDouble(body::distanceToSqr));
		return out;
	}

	private static boolean after(LivingEntity e, LivingEntity who) {
		return e instanceof Mob m && m.getTarget() == who;
	}

	private static boolean hurtLately(LivingEntity who, LivingEntity by) {
		return who.getLastHurtByMob() == by && who.tickCount - who.getLastHurtByMobTimestamp() <= HURT_RECENT;
	}

	/** Whether {@code body} lies in danger just now, for {@code helper}. */
	static boolean danger(ServerLevel level, LivingEntity body, LivingEntity helper) {
		return !foes(level, body, helper).isEmpty();
	}

	// ---- deciding ----------------------------------------------------------------------------------------------------------

	/** At {@code body}'s side: what {@code helper} does about the danger, or null if there is none (tend them there). */
	static @Nullable Job begin(ServerLevel level, PathfinderMob helper, LivingEntity body) {
		List<LivingEntity> foes = foes(level, body, helper);
		return foes.isEmpty() ? null : decide(level, helper, body, foes, true);
	}

	private static Job decide(ServerLevel level, PathfinderMob helper, LivingEntity body, List<LivingEntity> foes, boolean mayCarry) {
		if (mayCarry && carryable(helper, body, foes)) {
			Vec3 to = spot(level, helper, body, foes);
			if (to != null) {
				boolean hale = helper.getHealth() >= helper.getMaxHealth() * HALE;
				boolean lifted = hale && PowersCompat.npcLift(helper, body);
				if (lifted || PowersCompat.npcDrag(helper, body)) {
					Job job = new Job(Act.CARRY, helper);
					job.to = to;
					say(level, helper, lifted ? "carry" : "drag");
					walk(helper, to);
					return job;
				}
			}
		}
		if (fights(helper, foes)) {
			Job job = new Job(Act.FIGHT, helper);
			job.foe = foes.get(0);
			say(level, helper, "fight");
			return job;
		}
		run(level, helper, body, foes);
		return new Job(Act.RUN, helper);
	}

	/** Nothing right on them, not too many, and the helper fit to carry them off. */
	private static boolean carryable(PathfinderMob helper, LivingEntity body, List<LivingEntity> foes) {
		if (foes.size() >= MOST_FOES || helper.getHealth() < helper.getMaxHealth() * SPENT) {
			return false;
		}
		for (LivingEntity f : foes) {
			if (f.distanceToSqr(body) < ON_TOP * ON_TOP) {
				return false;
			}
		}
		return true;
	}

	/** A guard who fights for the people (not one whose temper puts himself first). */
	private static boolean guard(PathfinderMob m) {
		return m instanceof Folk f && (f.role() == Folk.GUARD || f.role() == Folk.ARCHER) && f.combatant() || McaCompat.isGuard(m);
	}

	/**
	 * Whether {@code helper} stands and fights {@code foes} rather than run (Andy's pick): guards (unless their temper puts
	 * themselves first), the brave, the hotheaded and the devout fight; the timid, gloomy, greedy and spiteful run; the
	 * kindhearted and cheerful fight small foes and run from big ones. Not on his list, my reading: the dutiful fight (it's
	 * their duty), the proud and the suspicious go as the kindhearted; one with no temperament (a companion, a camp's medic)
	 * is a fighter.
	 */
	static boolean fights(PathfinderMob helper, List<LivingEntity> foes) {
		if (guard(helper)) {
			return !Emergencies.selfFirst(helper);
		}
		Temperaments.Temperament t = Temperaments.of(helper);
		if (t == null) {
			return true;
		}
		return switch (t) {
			case BRAVE, HOTHEADED, DEVOUT, DUTIFUL -> true;
			case TIMID, GLOOMY, GREEDY, SPITEFUL -> false;
			default -> foes.stream().allMatch(f -> f.getBbHeight() <= SMALL);
		};
	}

	// ---- safety ----------------------------------------------------------------------------------------------------------

	/**
	 * Where {@code body} is safe from {@code foes}: the nearest of a spot inside a building in a settlement, a guard on his
	 * feet with no foe near him, or a spot {@link #SAFE_FAR} from every foe (out of their sight if one can be had). Null if
	 * none lies within {@link #CARRY_MOST}.
	 */
	static @Nullable Vec3 spot(ServerLevel level, PathfinderMob helper, LivingEntity body, List<LivingEntity> foes) {
		Vec3 at = body.position();
		Vec3 best = null;
		double bestD = CARRY_MOST * CARRY_MOST;
		for (Vec3 v : new Vec3[] {roof(level, body, foes), guardBy(level, helper, body, foes), open(level, body, foes)}) {
			if (v != null && v.distanceToSqr(at) < bestD) {
				bestD = v.distanceToSqr(at);
				best = v;
			}
		}
		return best;
	}

	private static boolean clearOf(List<LivingEntity> foes, Vec3 p, double far) {
		for (LivingEntity f : foes) {
			if (f.position().distanceToSqr(p) < far * far) {
				return false;
			}
		}
		return true;
	}

	/** The nearest spot under a roof, inside a building (a built floor) in a settlement, {@link #GUARD_CLEAR} from every foe. */
	private static @Nullable Vec3 roof(ServerLevel level, LivingEntity body, List<LivingEntity> foes) {
		BlockPos base = body.blockPosition();
		for (int[] o : AROUND) {
			for (int dy = -3; dy <= 3; dy++) {
				BlockPos p = base.offset(o[0], dy, o[1]);
				if (!standable(level, p)) {
					continue;
				}
				Vec3 v = Vec3.atBottomCenterOf(p);
				if (clearOf(foes, v, GUARD_CLEAR) && Strays.indoors(level, p) && Factions.at(level.getServer(), level, p) != null) {
					return v;
				}
			}
		}
		return null;
	}

	/** Room to stand: a solid floor, and the feet and head clear, dry. */
	private static boolean standable(ServerLevel level, BlockPos p) {
		BlockState floor = level.getBlockState(p.below());
		return !floor.getCollisionShape(level, p.below()).isEmpty() && level.getBlockState(p).getCollisionShape(level, p).isEmpty()
			&& level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty() && level.getFluidState(p).isEmpty();
	}

	/** Beside the nearest guard on his feet within {@link #GUARD_REACH}, with no foe within {@link #GUARD_CLEAR} of him. */
	private static @Nullable Vec3 guardBy(ServerLevel level, PathfinderMob helper, LivingEntity body, List<LivingEntity> foes) {
		PathfinderMob best = null;
		double bestD = GUARD_REACH * GUARD_REACH;
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, body.getBoundingBox().inflate(GUARD_REACH),
			m -> m != helper && m != body && m.isAlive() && !Downed.isDowned(m) && guard(m) && !foes.contains(m))) {
			double d = m.distanceToSqr(body);
			if (d < bestD && clearOf(foes, m.position(), GUARD_CLEAR)) {
				bestD = d;
				best = m;
			}
		}
		return best == null ? null : best.position();
	}

	/**
	 * Out in the open: away from the foes, {@link #SAFE_FAR} from every one of them, on ground no more than a few blocks up
	 * or down and dry; out of their sight if any such spot is.
	 */
	private static @Nullable Vec3 open(ServerLevel level, LivingEntity body, List<LivingEntity> foes) {
		Vec3 at = body.position();
		Vec3 centre = Vec3.ZERO;
		for (LivingEntity f : foes) {
			centre = centre.add(f.position());
		}
		centre = centre.scale(1.0 / foes.size());
		Vec3 away = at.subtract(centre).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() < 1.0E-4) {
			away = new Vec3(body.getRandom().nextDouble() - 0.5, 0.0, body.getRandom().nextDouble() - 0.5);
		}
		away = away.normalize();
		Vec3 seen = null;
		for (int turn : new int[] {0, 30, -30, 60, -60}) {
			Vec3 dir = away.yRot((float) Math.toRadians(turn));
			for (double d = SAFE_FAR; d <= SAFE_FAR + 16.0; d += 4.0) {
				Vec3 flat = at.add(dir.scale(d));
				BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(flat));
				if (Math.abs(ground.getY() - at.y) > 8.0 || !level.getFluidState(ground).isEmpty() || !level.getFluidState(ground.below()).isEmpty()) {
					continue;
				}
				Vec3 p = new Vec3(flat.x, ground.getY(), flat.z);
				if (!clearOf(foes, p, SAFE_FAR)) {
					continue;
				}
				if (unseen(level, foes, p)) {
					return p;
				}
				if (seen == null) {
					seen = p;
				}
				break;
			}
		}
		return seen;
	}

	private static boolean unseen(ServerLevel level, List<LivingEntity> foes, Vec3 p) {
		Vec3 head = p.add(0.0, 1.5, 0.0);
		for (LivingEntity f : foes) {
			if (level.clip(new ClipContext(f.getEyePosition(), head, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, f)).getType() == HitResult.Type.MISS) {
				return false;
			}
		}
		return true;
	}

	// ---- doing -----------------------------------------------------------------------------------------------------------

	/** One tick of {@code job}: {@link Step#BUSY} while at it, {@link Step#TEND} once they can be tended, {@link Step#LEAVE} if the helper's gone. */
	static Step step(ServerLevel level, PathfinderMob helper, LivingEntity body, Job job) {
		job.ticks++;
		return switch (job.act) {
			case RUN -> Step.LEAVE;
			case CARRY -> carry(level, helper, body, job);
			case FIGHT -> fight(level, helper, body, job);
		};
	}

	private static Step carry(ServerLevel level, PathfinderMob helper, LivingEntity body, Job job) {
		boolean holding = PowersCompat.npcDragging(helper) == body;
		Vec3 to = job.to == null ? helper.position() : job.to;
		boolean there = helper.position().multiply(1.0, 0.0, 1.0).distanceToSqr(to.multiply(1.0, 0.0, 1.0)) < 2.0 * 2.0;
		if (helper.position().distanceToSqr(job.last) > 0.25) {
			job.last = helper.position();
			job.still = 0;
		} else {
			job.still++;
		}
		boolean spent = job.ticks > CARRY_TICKS || helper.position().distanceTo(job.from) > CARRY_MOST || job.still > STUCK_TICKS;
		if (holding && !there && !spent) {
			if (job.ticks % 10 == 1) {
				walk(helper, to);
			}
			return Step.BUSY;
		}
		if (holding) {
			PowersCompat.npcLetGo(helper);
		}
		List<LivingEntity> foes = foes(level, body, helper);
		if (foes.isEmpty()) {
			return Step.TEND;
		}
		// they kept up the whole way (or the body was knocked loose): fight or run
		Job next = decide(level, helper, body, foes, false);
		job.act = next.act;
		job.foe = next.foe;
		return next.act == Act.RUN ? Step.LEAVE : Step.BUSY;
	}

	private static Step fight(ServerLevel level, PathfinderMob helper, LivingEntity body, Job job) {
		List<LivingEntity> foes = foes(level, body, helper);
		if (foes.isEmpty()) {
			if (helper instanceof Mob m && m.getTarget() == job.foe) {
				m.setTarget(null);
			}
			return Step.TEND;
		}
		if (helper.getHealth() < helper.getMaxHealth() * SPENT || !fights(helper, foes)) {
			// beaten back, or something bigger turned up: they run after all
			run(level, helper, body, foes);
			job.act = Act.RUN;
			return Step.LEAVE;
		}
		LivingEntity foe = job.foe != null && foes.contains(job.foe) ? job.foe : foes.get(0);
		job.foe = foe;
		if (helper instanceof Folk f && f.combatant()) {
			// a fighting man fights his own way
			f.setTarget(foe);
			return Step.BUSY;
		}
		if (arming(level, helper, job)) {
			return Step.BUSY;
		}
		double reach = 1.6 + (foe.getBbWidth() + helper.getBbWidth()) / 2.0;
		if (helper.distanceToSqr(foe) > reach * reach) {
			if (job.ticks % 5 == 1) {
				walk(helper, foe.position());
			}
			return Step.BUSY;
		}
		helper.getNavigation().stop();
		helper.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		if (job.ticks - job.swung >= SWING_TICKS) {
			job.swung = job.ticks;
			helper.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			foe.hurtServer(level, level.damageSources().mobAttack(helper), damage(helper.getMainHandItem()));
		}
		return Step.BUSY;
	}

	/** How hard a blow with {@code held} lands: a weapon's or tool's own damage, a stick's, a rock's, or bare fists. */
	static float damage(ItemStack held) {
		if (held.isEmpty()) {
			return FIST;
		}
		ItemAttributeModifiers mods = held.get(DataComponents.ATTRIBUTE_MODIFIERS);
		double hit = mods == null ? 0.0 : mods.compute(Attributes.ATTACK_DAMAGE, FIST, EquipmentSlot.MAINHAND);
		if (hit > FIST) {
			return (float) hit;
		}
		return rock(held) ? ROCK : STICK;
	}

	/** A stick, a tool or weapon, or a loose rock: something to hit with. */
	private static boolean weapon(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (stack.is(Items.STICK) || rock(stack)) {
			return true;
		}
		ItemAttributeModifiers mods = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
		return mods != null && mods.compute(Attributes.ATTACK_DAMAGE, FIST, EquipmentSlot.MAINHAND) > FIST;
	}

	/** Jaymo's Powers' loose rocks off the ground (its {@code *_rocks} blocks), as items. */
	private static boolean rock(ItemStack stack) {
		var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return "jaymospowers".equals(id.getNamespace()) && id.getPath().endsWith("rocks");
	}

	private static boolean rockBlock(BlockState state) {
		var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		return "jaymospowers".equals(id.getNamespace()) && id.getPath().endsWith("rocks");
	}

	/**
	 * Empty-handed, the helper first grabs something to hit with: the nearest stick, tool or weapon lying within
	 * {@link #ARM_REACH}, else a loose rock off the ground there. True while they're fetching it.
	 */
	private static boolean arming(ServerLevel level, PathfinderMob helper, Job job) {
		if (job.armed) {
			return false;
		}
		if (!helper.getMainHandItem().isEmpty() || ++job.arming > ARM_TICKS) {
			job.armed = true;
			return false;
		}
		if (job.fetching == null && job.rock == null) {
			ItemEntity near = null;
			double best = ARM_REACH * ARM_REACH;
			for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, helper.getBoundingBox().inflate(ARM_REACH), i -> i.isAlive() && weapon(i.getItem()))) {
				double d = item.distanceToSqr(helper);
				if (d < best) {
					best = d;
					near = item;
				}
			}
			job.fetching = near;
			if (near == null) {
				BlockPos base = helper.blockPosition();
				int r = (int) ARM_REACH;
				double bestRock = Double.MAX_VALUE;
				for (BlockPos p : BlockPos.betweenClosed(base.offset(-r, -2, -r), base.offset(r, 2, r))) {
					if (rockBlock(level.getBlockState(p)) && p.distSqr(base) < bestRock) {
						bestRock = p.distSqr(base);
						job.rock = p.immutable();
					}
				}
			}
			if (job.fetching == null && job.rock == null) {
				// nothing to hand: bare fists
				job.armed = true;
				return false;
			}
		}
		if (job.fetching != null) {
			if (!job.fetching.isAlive() || job.fetching.getItem().isEmpty()) {
				job.fetching = null;
				return true;
			}
			if (helper.distanceToSqr(job.fetching) > 1.8 * 1.8) {
				if (job.arming % 5 == 1) {
					walk(helper, job.fetching.position());
				}
				return true;
			}
			ItemStack one = job.fetching.getItem().split(1);
			if (job.fetching.getItem().isEmpty()) {
				job.fetching.discard();
			}
			helper.setItemSlot(EquipmentSlot.MAINHAND, one);
			job.armed = true;
			return false;
		}
		BlockState state = level.getBlockState(job.rock);
		if (!rockBlock(state)) {
			job.rock = null;
			return true;
		}
		if (helper.position().distanceToSqr(Vec3.atCenterOf(job.rock)) > 2.5 * 2.5) {
			if (job.arming % 5 == 1) {
				walk(helper, Vec3.atBottomCenterOf(job.rock));
			}
			return true;
		}
		helper.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.removeBlock(job.rock, false);
		helper.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(state.getBlock().asItem()));
		job.armed = true;
		return false;
	}

	/**
	 * {@code helper} runs from {@code foes}, shouting for help, and is remembered, to come back once it's clear if nobody
	 * else has ({@link #mayReturn}). Whoever had them sent for them lets go of the body, then {@link #call}s.
	 */
	static void run(ServerLevel level, PathfinderMob helper, LivingEntity body, List<LivingEntity> foes) {
		if (PowersCompat.npcDragging(helper) == body) {
			PowersCompat.npcLetGo(helper);
		}
		say(level, helper, "run");
		Vec3 centre = Vec3.ZERO;
		for (LivingEntity f : foes) {
			centre = centre.add(f.position());
		}
		centre = foes.isEmpty() ? body.position() : centre.scale(1.0 / foes.size());
		if (helper instanceof Villager v) {
			Emergencies.hurry(v);
			Frights.scare(level, v, centre);
		} else {
			Vec3 away = helper.position().subtract(centre).multiply(1.0, 0.0, 1.0);
			Vec3 to = helper.position().add((away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize()).scale(16.0));
			helper.getNavigation().moveTo(to.x, to.y, to.z, 1.3);
		}
		RUNNERS.put(body, new Ran(helper, level.getGameTime()));
	}

	/**
	 * The shout of {@code helper}, who ran from {@code body}: any guard within {@link #SHOUT} (and a downed player's own
	 * companions) hears it; the nearest free one comes for them as a rescuer would ({@link FieldMedics#send}: one to a body),
	 * and the guards go for whatever is at them as ever ({@link Emergencies}).
	 */
	static void call(ServerLevel level, PathfinderMob helper, LivingEntity body) {
		List<LivingEntity> foes = foes(level, body, helper);
		List<PathfinderMob> near = level.getEntitiesOfClass(PathfinderMob.class, helper.getBoundingBox().inflate(SHOUT),
			m -> m != helper && m != body && m.isAlive() && !Downed.isDowned(m) && !foes.contains(m)
				&& (guard(m) || body instanceof ServerPlayer p && Bonds.companions(p, SHOUT).contains(m)));
		near.sort(Comparator.comparingDouble(body::distanceToSqr));
		for (PathfinderMob m : near) {
			if (FieldMedics.claimed(body) || FieldMedics.send(m, body)) {
				break;
			}
		}
	}

	/**
	 * Whether {@code v} may come to {@code body}: not if they ran from it and it isn't clear yet. Once it's clear, one who
	 * ran comes back first ({@link #runner}).
	 */
	static boolean mayReturn(ServerLevel level, LivingEntity v, LivingEntity body) {
		Ran ran = RUNNERS.get(body);
		return ran == null || ran.who() != v || !danger(level, body, v);
	}

	/** The one who ran from {@code body}, still about and not long ago, now it's clear; else null. */
	static @Nullable PathfinderMob runner(ServerLevel level, LivingEntity body) {
		Ran ran = RUNNERS.get(body);
		if (ran == null) {
			return null;
		}
		PathfinderMob who = ran.who();
		if (!who.isAlive() || who.isRemoved() || who.level() != level || level.getGameTime() - ran.at() > RUNNER_TICKS) {
			RUNNERS.remove(body);
			return null;
		}
		return danger(level, body, who) ? null : who;
	}

	/** {@code body} is being seen to: whoever ran from it is off the hook. */
	static void seenTo(LivingEntity body) {
		RUNNERS.remove(body);
	}

	// ---- feeding ---------------------------------------------------------------------------------------------------------

	/**
	 * A rescuer who finds {@code player} starving ({@link #STARVING}) feeds them first, from their own pack (a villager
	 * with nothing in it has a crust of bread on them): the greedy charge their fee for it (no coin, no bread), the
	 * spiteful don't bother.
	 */
	static void feed(ServerLevel level, PathfinderMob helper, ServerPlayer player) {
		if (player.getFoodData().getFoodLevel() > STARVING || Temperaments.is(helper, Temperaments.Temperament.SPITEFUL)) {
			return;
		}
		ItemStack bite = bite(helper);
		if (bite.isEmpty()) {
			return;
		}
		if (Temperaments.is(helper, Temperaments.Temperament.GREEDY)) {
			long took = Money.chargeUpTo(player, Money.worth(Temperaments.GREEDY_FEE));
			if (took <= 0L) {
				Speech.sayTo(level, helper, player, Dialects.trShared(helper, "rescue.jaymoskingdoms.feed.greedy_none." + level.getRandom().nextInt(LINES)), Speech.GOLD);
				giveBack(helper, bite);
				return;
			}
			Speech.sayTo(level, helper, player, Dialects.trShared(helper, "rescue.jaymoskingdoms.feed.greedy." + level.getRandom().nextInt(LINES),
				Money.textPaid(player, took)), Speech.GOLD);
		} else {
			Speech.sayTo(level, helper, player, Dialects.trShared(helper, "rescue.jaymoskingdoms.feed." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		}
		helper.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		// as if they'd eaten it themselves: the food, its bowl back to them
		ItemStack left = bite.finishUsingItem(level, player);
		if (!left.isEmpty() && !player.getInventory().add(left) && !left.isEmpty()) {
			player.spawnAtLocation(level, left);
		}
	}

	/** One bite of plain food out of {@code helper}'s pack; a villager with none has a crust of bread. Empty if neither. */
	static ItemStack bite(PathfinderMob helper) {
		SimpleContainer pack = helper instanceof InventoryCarrier carrier ? carrier.getInventory() : null;
		for (int i = 0; pack != null && i < pack.getContainerSize(); i++) {
			ItemStack s = pack.getItem(i);
			if (!s.isEmpty() && s.has(DataComponents.FOOD) && !Approaches.NOT_FOOD.contains(s.getItem())) {
				return pack.removeItem(i, 1);
			}
		}
		return helper instanceof Villager ? new ItemStack(Items.BREAD) : ItemStack.EMPTY;
	}

	private static void giveBack(PathfinderMob helper, ItemStack bite) {
		if (helper instanceof InventoryCarrier carrier && !bite.is(Items.BREAD)) {
			carrier.getInventory().addItem(bite);
		}
	}

	// ---- small helpers ---------------------------------------------------------------------------------------------------

	/** Hurrying to {@code to}: a villager by its brain (sprinting while its stamina lasts), anyone else by its navigation. */
	static void walk(PathfinderMob helper, Vec3 to) {
		if (helper instanceof Villager v) {
			Emergencies.hurry(v);
			BehaviorUtils.setWalkAndLookTargetMemories(v, BlockPos.containing(to), 0.85F, 0);
		} else {
			helper.getNavigation().moveTo(to.x, to.y, to.z, 1.2);
		}
	}

	/** Stops a villager walking where a job sent it. */
	static void halt(PathfinderMob helper) {
		helper.getNavigation().stop();
		if (helper instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
	}

	private static void say(ServerLevel level, PathfinderMob helper, String moment) {
		Component line = Dialects.trShared(helper, "rescue.jaymoskingdoms." + moment + "." + level.getRandom().nextInt(LINES));
		Speech.say(level, helper, line, moment.equals("run") ? Speech.RED : Speech.WHITE, moment.equals("run") ? SHOUT : 16.0);
	}
}
