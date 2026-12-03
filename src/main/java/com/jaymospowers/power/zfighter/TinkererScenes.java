package com.jaymospowers.power.zfighter;

import com.jaymospowers.power.chrono.future.FutureAndroids;
import com.jaymospowers.power.chrono.future.FutureMachines;
import com.jaymospowers.power.chrono.future.FutureMech;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodPart;
import com.jaymospowers.power.zfighter.pod.PodParts;
import com.jaymospowers.rig.Rig;
import com.jaymospowers.rig.RigOcto;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Mad Tinkerer's last four road scenes (Andy's yes, 2026-12-03), for {@link TinkererVisits}:
 * <ul>
 * <li><b>Mech field test</b>: his android test-unit mech walks a loop and fires at straw dummies he set up, while he takes
 * notes. It leaves you be unless you hit it or him; then it fights as the test unit does. It goes when he goes.</li>
 * <li><b>Grounded pod</b>: a salvaged pod come down hard by the road, smoking, a few of its parts laid out on the grass
 * (his: not to be picked up), which he fits back one by one. When his time's up he climbs in and it lifts off.</li>
 * <li><b>Rig flight</b>: he flies in overhead in a full gunmetal Rig, cyan jets under him, lands, and flies off again.</li>
 * <li><b>Octo Core salvage dig</b>: the Core's four arms dig a 3x3 pit, three deep, beside him, and turn up old scrap; the
 * pit is filled in again when he goes.</li>
 * </ul>
 * Everything set down for a scene is tagged {@link #PROP_TAG} and taken up again by {@link #clear}.
 */
final class TinkererScenes {
	/** On everything a scene set down (dummies, the mech, the pod, the parts and scrap on the ground). */
	static final String PROP_TAG = "jaymospowers_tinkerer_prop";
	/** How far round the spot props are looked for. */
	static final double PROPS = 24.0;

	/** The field test: dummies this far off (blocks), the mech's loop this wide, a new point on it this often, a new dummy this often (ticks). */
	static final double DUMMY_FROM = 12.0, LOOP = 6.0;
	static final int LOOP_EVERY = 120, DUMMY_EVERY = 100, DUMMIES = 3;
	/** The mech fights someone who hit it or him within this long (ticks). */
	static final int PROVOKED = 200;

	/** The pod: parts left off it and laid on the grass, one fitted back this often (ticks). */
	static final PodPart[] LEFT_OFF = {PodPart.PLATE, PodPart.FIN, PodPart.CANOPY};
	static final int FIT_EVERY = 900;

	/** The Rig flight: jets under him; he climbs off at this pace (blocks a tick) for this long (ticks). */
	static final double CLIMB = 0.35, AWAY = 0.5;
	static final int DEPART_TICKS = 100;

	/** The dig: a pit this wide each way from its middle, this deep; a block dug this often (ticks); scrap turns up at this chance a block. */
	static final int PIT_HALF = 1, PIT_DEEP = 3, DIG_EVERY = 40;
	static final float SCRAP_CHANCE = 0.35F;

	private TinkererScenes() {
	}

	static void init() {
		// (his dummies' hay heads aren't to be taken off them)
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> entity instanceof ArmorStand && entity.entityTags().contains(PROP_TAG)
			? InteractionResult.FAIL : InteractionResult.PASS);
	}

	// ---- setting up ----------------------------------------------------------------------------------------------------

	/** The scene's things set down about {@code anchor}, him dressed for it; what was placed (blocks), to be taken up. */
	static List<BlockPos> setUp(ServerLevel level, TinkererVisits.Activity kind, BlockPos anchor, Player guest, Mob npc) {
		Direction away = awayFrom(anchor, guest);
		switch (kind) {
			case MECH -> mech(level, anchor, away);
			case POD -> pod(level, anchor, away);
			case RIG -> FutureAndroids.rigUp(npc, true);
			case OCTO -> {
				ItemStack core = RigOcto.stack();
				npc.setItemSlot(Rig.Piece.CORE.slot, core);
				npc.setDropChance(Rig.Piece.CORE.slot, 0.0F);
			}
			default -> {
			}
		}
		return List.of();
	}

	/** Which way from {@code anchor} is away from {@code guest} (a scene's things go on his far side). */
	private static Direction awayFrom(BlockPos anchor, Player guest) {
		Vec3 d = Vec3.atBottomCenterOf(anchor).subtract(guest.position());
		return d.lengthSqr() < 1.0E-4 ? Direction.NORTH : Direction.getApproximateNearest(d.x, 0.0, d.z);
	}

	private static void mech(ServerLevel level, BlockPos anchor, Direction away) {
		FutureMech mech = FutureMachines.ANDROID_MECH.create(level, EntitySpawnReason.EVENT);
		if (mech != null) {
			BlockPos at = ground(level, anchor.relative(away.getClockWise(), 4));
			mech.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, away.toYRot(), 0.0F);
			mech.setPersistenceRequired();
			mech.addTag(PROP_TAG);
			level.addFreshEntity(mech);
		}
		for (int i = 0; i < DUMMIES; i++) {
			BlockPos spot = ground(level, anchor.relative(away, (int) DUMMY_FROM).relative(away.getClockWise(), (i - 1) * 3));
			ArmorStand dummy = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.EVENT);
			if (dummy == null) {
				continue;
			}
			dummy.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, away.getOpposite().toYRot(), 0.0F);
			dummy.setNoBasePlate(true);
			dummy.setPermanentlyInvulnerable(true);
			dummy.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.HAY_BLOCK));
			dummy.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
			dummy.addTag(PROP_TAG);
			level.addFreshEntity(dummy);
		}
	}

	private static void pod(ServerLevel level, BlockPos anchor, Direction away) {
		BlockPos at = ground(level, anchor.relative(away, 3));
		PodEntity pod = ZFighterPatrol.pod(level, Vec3.atBottomCenterOf(at));
		pod.addTag(PROP_TAG);
		int filled = PodPart.ALL_SLOTS;
		for (PodPart part : LEFT_OFF) {
			filled &= ~part.bit(0);
		}
		// (came down hard: the keel and bell dented)
		pod.setParts(filled, PodPart.KEEL.bit(0) | PodPart.BELL.bit(0));
		for (int i = 0; i < LEFT_OFF.length; i++) {
			BlockPos spot = ground(level, at.relative(away.getClockWise(), 2).relative(away.getOpposite(), i));
			drop(level, Vec3.atBottomCenterOf(spot), PodParts.stackOf(LEFT_OFF[i], true, 0));
		}
	}

	/** {@code stack} on the ground at {@code at}, his: nobody picks it up, and it never despawns (it's taken up with the scene). */
	private static void drop(ServerLevel level, Vec3 at, ItemStack stack) {
		if (stack.isEmpty()) {
			return;
		}
		ItemEntity item = new ItemEntity(level, at.x, at.y + 0.1, at.z, stack, 0.0, 0.0, 0.0);
		item.setNeverPickUp();
		item.setUnlimitedLifetime();
		item.addTag(PROP_TAG);
		level.addFreshEntity(item);
	}

	/** Open ground at or just above/below {@code pos}'s column top. */
	private static BlockPos ground(ServerLevel level, BlockPos pos) {
		return level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos);
	}

	// ---- while he's there ----------------------------------------------------------------------------------------------

	/** Every tick, whatever he's doing: the mech fights only those who hit it or him. */
	static void guard(ServerLevel level, Mob npc, TinkererVisits.Visit v) {
		FutureMech mech = mech(level, v.anchor());
		if (mech == null) {
			return;
		}
		LivingEntity foe = mech.getTarget();
		LivingEntity hitMe = recent(mech), hitHim = recent(npc);
		if (hitHim instanceof Player && foe != hitHim && foe != hitMe) {
			mech.setTarget(hitHim);
		} else if (foe instanceof Player p && p != hitMe && p != hitHim) {
			mech.setTarget(null);
		}
	}

	/** The one who hurt {@code e} lately, if any. */
	private static @Nullable LivingEntity recent(LivingEntity e) {
		LivingEntity by = e.getLastHurtByMob();
		return by != null && by.isAlive() && e.tickCount - e.getLastHurtByMobTimestamp() <= PROVOKED ? by : null;
	}

	private static @Nullable FutureMech mech(ServerLevel level, BlockPos anchor) {
		List<FutureMech> all = level.getEntitiesOfClass(FutureMech.class, new AABB(anchor).inflate(PROPS * 2.0),
			e -> e.isAlive() && e.entityTags().contains(PROP_TAG));
		return all.isEmpty() ? null : all.getFirst();
	}

	/** The field test: the mech on its loop, firing at a dummy; him watching it, writing. */
	static void field(ServerLevel level, Mob npc, TinkererVisits.Visit v, long now) {
		if (!npc.getMainHandItem().is(Items.WRITABLE_BOOK)) {
			npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WRITABLE_BOOK));
		}
		FutureMech mech = mech(level, v.anchor());
		if (mech == null) {
			return;
		}
		npc.getLookControl().setLookAt(mech, 30.0F, 30.0F);
		if (now % 60 == 0) {
			npc.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.7F, 1.0F);
		}
		if (mech.getTarget() != null) {
			// (a real fight: the test's off)
			return;
		}
		List<ArmorStand> dummies = level.getEntitiesOfClass(ArmorStand.class, new AABB(v.anchor()).inflate(PROPS),
			e -> e.entityTags().contains(PROP_TAG));
		if (!dummies.isEmpty()) {
			dummies.sort(java.util.Comparator.comparingInt(Entity::getId));
			mech.practice(level, dummies.get((int)((now / DUMMY_EVERY) % dummies.size())));
		}
		if (now % LOOP_EVERY == 0) {
			double a = (now / LOOP_EVERY) * (Math.PI / 2.0);
			Vec3 to = Vec3.atBottomCenterOf(v.anchor()).add(Math.cos(a) * LOOP, 0.0, Math.sin(a) * LOOP);
			BlockPos g = ground(level, BlockPos.containing(to));
			mech.getNavigation().moveTo(to.x, g.getY(), to.z, 0.6);
		}
	}

	/** The pod: him at work on it, smoke off it, a part fitted back now and then. */
	static void patch(ServerLevel level, Mob npc, TinkererVisits.Visit v, long now) {
		PodEntity pod = pod(level, v.anchor());
		if (pod == null) {
			return;
		}
		if (now % 20 == 0) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, pod.getX(), pod.getY() + 1.6, pod.getZ(), 2, 0.4, 0.2, 0.4, 0.01);
		}
		if (npc.distanceTo(pod) > 2.5) {
			if (npc.getNavigation().isDone() || now % 40 == 0) {
				npc.getNavigation().moveTo(pod, 0.5);
			}
			return;
		}
		npc.getNavigation().stop();
		npc.getLookControl().setLookAt(pod, 30.0F, 30.0F);
		if (now % 40 == 0) {
			npc.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.playSound(null, pod.blockPosition(), now % 120 == 0 ? SoundEvents.ANVIL_USE : SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, 0.5F, 1.3F);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pod.getX(), pod.getY() + 1.0, pod.getZ(), 6, 0.5, 0.5, 0.5, 0.1);
		}
		if ((now - v.phaseAt()) % FIT_EVERY == FIT_EVERY - 1) {
			// one of the parts on the grass goes back on
			for (PodPart part : LEFT_OFF) {
				if (!pod.has(part, 0)) {
					pod.attach(part, true);
					List<ItemEntity> parts = level.getEntitiesOfClass(ItemEntity.class, new AABB(pod.blockPosition()).inflate(6.0),
						e -> e.entityTags().contains(PROP_TAG) && ItemStack.isSameItem(e.getItem(), PodParts.stackOf(part, true, 0)));
					if (!parts.isEmpty()) {
						parts.getFirst().discard();
					}
					level.playSound(null, pod.blockPosition(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.NEUTRAL, 0.8F, 1.2F);
					break;
				}
			}
		}
	}

	private static @Nullable PodEntity pod(ServerLevel level, BlockPos anchor) {
		List<PodEntity> all = level.getEntitiesOfClass(PodEntity.class, new AABB(anchor).inflate(PROPS), e -> e.isAlive() && e.entityTags().contains(PROP_TAG));
		return all.isEmpty() ? null : all.getFirst();
	}

	/** The dig: the Core's arms at the pit, a block out of it now and then, scrap turning up. A new {@code placed} once a block is dug (else null). */
	static @Nullable List<BlockPos> dig(ServerLevel level, Mob npc, TinkererVisits.Visit v, long now) {
		BlockPos middle = pit(v.anchor());
		Vec3 edge = Vec3.atBottomCenterOf(middle.relative(Direction.WEST, PIT_HALF + 1));
		if (npc.distanceToSqr(edge) > 2.0) {
			if (npc.getNavigation().isDone() || now % 40 == 0) {
				npc.getNavigation().moveTo(edge.x, edge.y, edge.z, 0.5);
			}
			return null;
		}
		npc.getNavigation().stop();
		npc.getLookControl().setLookAt(Vec3.atCenterOf(middle.below()));
		if (now % 15 == 0) {
			// (the arms strike at the ground with each swing: RigOctoClient's worker pose)
			npc.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		}
		if (now % DIG_EVERY != 0) {
			return null;
		}
		for (int y = 0; y < PIT_DEEP; y++) {
			for (int dx = -PIT_HALF; dx <= PIT_HALF; dx++) {
				for (int dz = -PIT_HALF; dz <= PIT_HALF; dz++) {
					BlockPos pos = middle.offset(dx, -1 - y, dz);
					BlockState state = level.getBlockState(pos);
					if (state.isAir() || !diggable(state) || !level.getFluidState(pos).isEmpty()) {
						continue;
					}
					level.destroyBlock(pos, false, npc);
					if (level.getRandom().nextFloat() < SCRAP_CHANCE && Rig.SCRAP != null) {
						BlockPos heap = ground(level, middle.relative(Direction.EAST, PIT_HALF + 2));
						drop(level, Vec3.atBottomCenterOf(heap), new ItemStack(Rig.SCRAP));
					}
					List<BlockPos> placed = new ArrayList<>(v.placed());
					placed.add(pos);
					return List.copyOf(placed);
				}
			}
		}
		return null;
	}

	/** The pit's middle (on the ground): a little off his spot. */
	static BlockPos pit(BlockPos anchor) {
		return anchor.relative(Direction.EAST, PIT_HALF + 2);
	}

	/** Only the land's own ground is dug: soil, sand, gravel, stone; never anything built. */
	private static boolean diggable(BlockState state) {
		return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.GRAVEL)
			|| state.is(Blocks.CLAY);
	}

	// ---- going ---------------------------------------------------------------------------------------------------------------

	/** Rig flight, coming in: jets under him. */
	static void jets(ServerLevel level, Mob npc) {
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, npc.getX(), npc.getY() - 0.1, npc.getZ(), 4, 0.15, 0.05, 0.15, 0.02);
		if (npc.tickCount % 10 == 0) {
			level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), SoundEvents.BLAZE_BURN, SoundSource.NEUTRAL, 0.6F, 1.6F);
		}
	}

	/** Off he goes: by Rig, up and away (true once he's out of sight); by pod, in and lifting off (true at once). */
	static boolean depart(ServerLevel level, Mob npc, TinkererVisits.Visit v, long now) {
		if (v.kind() == TinkererVisits.Activity.POD) {
			PodEntity pod = pod(level, v.anchor());
			if (pod != null) {
				pod.makeComplete();
				pod.removeTag(PROP_TAG);
				ZFighterPatrol.takeOff(level, pod);
			}
			level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.NEUTRAL, 1.0F, 0.8F);
			return true;
		}
		npc.setNoGravity(true);
		npc.getNavigation().stop();
		Vec3 out = Vec3.atBottomCenterOf(v.anchor()).subtract(npc.position()).multiply(-1.0, 0.0, -1.0);
		Vec3 dir = out.lengthSqr() < 0.01 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
		npc.setDeltaMovement(Vec3.ZERO);
		npc.snapTo(npc.getX() + dir.x * AWAY, npc.getY() + CLIMB, npc.getZ() + dir.z * AWAY, (float) Math.toDegrees(Math.atan2(-dir.x, dir.z)), 0.0F);
		jets(level, npc);
		return now - v.phaseAt() > DEPART_TICKS;
	}

	/** Everything the scene set down taken up: dummies, the mech, the pod, parts and scrap; the pit filled in. */
	static void clear(ServerLevel level, TinkererVisits.Visit v) {
		for (Entity e : level.getEntitiesOfClass(Entity.class, new AABB(v.anchor()).inflate(PROPS * 2.0), e -> e.entityTags().contains(PROP_TAG))) {
			if (e instanceof FutureMech || e instanceof PodEntity) {
				level.sendParticles(ParticleTypes.POOF, e.getX(), e.getY() + 1.0, e.getZ(), 20, 0.8, 1.0, 0.8, 0.02);
			}
			e.discard();
		}
		if (v.kind() != TinkererVisits.Activity.OCTO) {
			return;
		}
		// the pit filled back in, deepest first, with the ground beside it at each depth
		List<BlockPos> dug = new ArrayList<>(v.placed());
		dug.sort(java.util.Comparator.comparingInt(BlockPos::getY));
		BlockPos middle = pit(v.anchor());
		for (BlockPos pos : dug) {
			if (!level.getBlockState(pos).isAir()) {
				continue;
			}
			BlockState beside = level.getBlockState(new BlockPos(middle.getX() + PIT_HALF + 1, pos.getY(), middle.getZ() + PIT_HALF + 1));
			level.setBlockAndUpdate(pos, diggable(beside) ? beside : Blocks.DIRT.defaultBlockState());
		}
	}
}
