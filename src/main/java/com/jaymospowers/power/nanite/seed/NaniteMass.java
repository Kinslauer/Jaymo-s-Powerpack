package com.jaymospowers.power.nanite.seed;

import com.jaymospowers.power.nanite.Txt;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.NaniteBody;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityDataRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Seeded blocks (or seeded water) lifted out of the world: a floating mass of cubes made of them. Carried, it floats
 * where its owner looks; thrown, it flies until it hits something and settles there as blocks again (water pours out
 * where it lands); sent back (or left behind), it flies home to where it came from and goes back in.
 */
public final class NaniteMass extends Entity {
	/** The blocks it's made of: each one's block (as the game numbers them) and where it sits (x, y, z from the first one). */
	public record Blocks(int[] states, byte[] offsets, boolean water) {
		public static final Blocks NONE = new Blocks(new int[0], new byte[0], false);
		public static final StreamCodec<ByteBuf, Blocks> CODEC = StreamCodec.of((buf, blocks) -> {
			buf.writeBoolean(blocks.water);
			final int count = blocks.states.length;
			net.minecraft.network.VarInt.write(buf, count);
			for (int i = 0; i < count; i++) {
				net.minecraft.network.VarInt.write(buf, blocks.states[i]);
				buf.writeByte(blocks.offsets[i * 3]);
				buf.writeByte(blocks.offsets[i * 3 + 1]);
				buf.writeByte(blocks.offsets[i * 3 + 2]);
			}
		}, buf -> {
			final boolean water = buf.readBoolean();
			final int count = Math.min(net.minecraft.network.VarInt.read(buf), 4096);
			final int[] states = new int[count];
			final byte[] offsets = new byte[count * 3];
			for (int i = 0; i < count; i++) {
				states[i] = net.minecraft.network.VarInt.read(buf);
				offsets[i * 3] = buf.readByte();
				offsets[i * 3 + 1] = buf.readByte();
				offsets[i * 3 + 2] = buf.readByte();
			}
			return new Blocks(states, offsets, water);
		});

		public int count() {
			return this.states.length;
		}

		public BlockState state(final int i) {
			final BlockState state = Block.stateById(this.states[i]);
			return state != null ? state : net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
		}

		/** The middle of it all, from the first block's corner (blocks). */
		public Vec3 middle() {
			double x = 0.0;
			double y = 0.0;
			double z = 0.0;
			for (int i = 0; i < this.states.length; i++) {
				x += this.offsets[i * 3] + 0.5;
				y += this.offsets[i * 3 + 1] + 0.5;
				z += this.offsets[i * 3 + 2] + 0.5;
			}
			final int n = Math.max(1, this.states.length);
			return new Vec3(x / n, y / n, z / n);
		}
	}

	private static final EntityDataSerializer<Blocks> BLOCKS_SERIALIZER = EntityDataSerializer.forValueType(Blocks.CODEC);

	static {
		FabricEntityDataRegistry.register(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "mass_blocks"), BLOCKS_SERIALIZER);
	}

	private static final EntityDataAccessor<Blocks> BLOCKS = SynchedEntityData.defineId(NaniteMass.class, BLOCKS_SERIALIZER);
	private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(NaniteMass.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Byte> MODE = SynchedEntityData.defineId(NaniteMass.class, EntityDataSerializers.BYTE);
	/** Where its first block came from (the rest are at their offsets from it): players' games pour it out of there. */
	private static final EntityDataAccessor<BlockPos> HOME = SynchedEntityData.defineId(NaniteMass.class, EntityDataSerializers.BLOCK_POS);

	public static final byte CARRIED = 0;
	public static final byte THROWN = 1;
	public static final byte RETURNING = 2;
	/** Set down: on its way into the spot it goes in (it moves there, turns square, and becomes the blocks there). */
	public static final byte PLACING = 3;
	/**
	 * Just became blocks (or water) again: it stays a few moments, hidden inside them, so there's no blink while
	 * players' games draw the new blocks in.
	 */
	public static final byte LANDED = 4;
	private static final int LANDED_FOR = 6;

	public static final ResourceKey<EntityType<?>> KEY = ResourceKey.create(Registries.ENTITY_TYPE,
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_mass"));
	public static final EntityType<NaniteMass> TYPE = net.minecraft.core.Registry.register(BuiltInRegistries.ENTITY_TYPE, KEY,
		EntityType.Builder.<NaniteMass>of(NaniteMass::new, MobCategory.MISC).sized(0.9F, 0.9F).clientTrackingRange(10).updateInterval(1)
			.noSummon().build(KEY));

	public static void init() {
		// (loading the class registers it)
	}

	/** Whose it is (the player's id), where each block came from, and how far in front of them it floats. */
	private @Nullable UUID owner;
	private final List<BlockPos> homes = new ArrayList<>();
	private float distance = SeedRules.CARRY;
	/** Which way the owner faced as they lifted it (it turns with them, a quarter at a time when it's set down). */
	private float liftYaw;
	private int age;
	private final Set<Integer> struck = new HashSet<>();
	/** The bow's enchantments its thrower's suit had on when it was thrown. */
	private com.jaymospowers.power.nanite.server.ShotEnchants shot = com.jaymospowers.power.nanite.server.ShotEnchants.NONE;
	/** Being set down: where each block goes (water: where it pours from), the turn they go in, and where it all ends up. */
	private @Nullable List<BlockPos> placeSpots;
	private @Nullable BlockPos pourFrom;
	private Rotation placeRotation = Rotation.NONE;
	private @Nullable Vec3 placeMiddle;
	private float placeYaw;

	public NaniteMass(final EntityType<? extends NaniteMass> type, final Level level) {
		super(type, level);
		this.noPhysics = true;
		this.setNoGravity(true);
	}

	@Override
	protected void defineSynchedData(final SynchedEntityData.Builder entityData) {
		entityData.define(BLOCKS, Blocks.NONE);
		entityData.define(OWNER, -1);
		entityData.define(MODE, CARRIED);
		entityData.define(HOME, BlockPos.ZERO);
	}

	/** Lifts these blocks (already taken out of the world) for this player, floating where they were. */
	static NaniteMass lift(final ServerLevel level, final ServerPlayer player, final List<BlockPos> from, final List<BlockState> states, final boolean water) {
		final NaniteMass mass = new NaniteMass(TYPE, level);
		final BlockPos first = from.getFirst();
		final int[] ids = new int[states.size()];
		final byte[] offsets = new byte[states.size() * 3];
		for (int i = 0; i < states.size(); i++) {
			ids[i] = Block.getId(states.get(i));
			final BlockPos at = from.get(i);
			offsets[i * 3] = (byte) Mth.clamp(at.getX() - first.getX(), -127, 127);
			offsets[i * 3 + 1] = (byte) Mth.clamp(at.getY() - first.getY(), -127, 127);
			offsets[i * 3 + 2] = (byte) Mth.clamp(at.getZ() - first.getZ(), -127, 127);
			mass.homes.add(at.immutable());
		}
		final Blocks blocks = new Blocks(ids, offsets, water);
		mass.entityData.set(BLOCKS, blocks);
		mass.entityData.set(OWNER, player.getId());
		mass.entityData.set(HOME, first.immutable());
		mass.owner = player.getUUID();
		mass.liftYaw = player.getYRot();
		final Vec3 middle = blocks.middle();
		mass.setPos(first.getX() + middle.x, first.getY() + middle.y, first.getZ() + middle.z);
		// as far off as it was when you picked it up (within reason)
		mass.distance = Mth.clamp((float) mass.position().distanceTo(player.getEyePosition()), SeedRules.NEAREST, SeedRules.FARTHEST);
		level.addFreshEntity(mass);
		return mass;
	}

	public Blocks blocks() {
		return this.entityData.get(BLOCKS);
	}

	/** The id (in this world) of whoever's carrying it or threw it. */
	public int ownerId() {
		return this.entityData.get(OWNER);
	}

	public byte mode() {
		return this.entityData.get(MODE);
	}

	/** Where its first block came from (each block came from there plus its offset). */
	public BlockPos home() {
		return this.entityData.get(HOME);
	}

	public boolean isOwnedBy(final @Nullable UUID player) {
		return player != null && player.equals(this.owner);
	}

	/** How far it reaches from its middle (blocks): half its widest size, at least half a block. */
	public float radius() {
		final Blocks blocks = this.blocks();
		final Vec3 middle = blocks.middle();
		double most = 0.5;
		for (int i = 0; i < blocks.count(); i++) {
			final double dx = blocks.offsets()[i * 3] + 0.5 - middle.x;
			final double dy = blocks.offsets()[i * 3 + 1] + 0.5 - middle.y;
			final double dz = blocks.offsets()[i * 3 + 2] + 0.5 - middle.z;
			most = Math.max(most, Math.sqrt(dx * dx + dy * dy + dz * dz) + 0.5);
		}
		return (float) most;
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		this.age++;
		final ServerPlayer player = this.owner != null && level.getPlayerByUUID(this.owner) instanceof ServerPlayer p ? p : null;
		if (this.blocks().count() == 0) {
			this.discard();
			return;
		}
		switch (this.mode()) {
			case CARRIED -> this.carry(level, player);
			case THROWN -> this.fly(level, player);
			case PLACING -> this.moveIntoPlace(level);
			case LANDED -> {
				if (this.age > LANDED_FOR) {
					this.discard();
				}
			}
			default -> this.goHome(level);
		}
	}

	private void carry(final ServerLevel level, final @Nullable ServerPlayer player) {
		if (player == null || !player.isAlive() || player.level() != level || player.distanceTo(this) > 48.0F || !SeedRules.canControl(player)) {
			this.entityData.set(MODE, RETURNING);
			return;
		}
		final Vec3 eye = player.getEyePosition();
		final Vec3 look = player.getLookAngle();
		final float radius = this.radius();
		double reach = this.distance;
		final BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(this.distance + radius)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player));
		if (hit.getType() != HitResult.Type.MISS) {
			reach = Math.max(1.5, hit.getLocation().distanceTo(eye) - radius - 0.2);
		}
		final Vec3 target = eye.add(look.scale(reach));
		final Vec3 step = target.subtract(this.position()).scale(0.45);
		this.setDeltaMovement(step);
		this.setPos(this.position().add(step));
		this.setYRot(Mth.wrapDegrees(player.getYRot() - this.liftYaw));
	}

	/**
	 * Thrown: it flies (falling a little), knocks into what it meets, and lands right where it meets something: on the
	 * ground, or against a wall where it hit it. Water splashes there and pours down to the ground.
	 */
	private void fly(final ServerLevel level, final @Nullable ServerPlayer player) {
		Vec3 motion = this.getDeltaMovement().add(0.0, -0.04, 0.0).scale(0.99);
		this.setDeltaMovement(motion);
		final AABB box = this.shapeBox(this.position());
		final Blocks blocks = this.blocks();
		for (LivingEntity hit : level.getEntitiesOfClass(LivingEntity.class, box.expandTowards(motion).inflate(0.2),
			e -> e.isAlive() && e != player && !e.isSpectator() && !this.struck.contains(e.getId()))) {
			this.struck.add(hit.getId());
			final DamageSource source = level.damageSources().thrown(this, player);
			if (blocks.water()) {
				// a wall of water: knocks back, puts out fire, and hurts what water hurts
				hit.clearFire();
				if (hit.isSensitiveToWater()) {
					hit.hurtServer(level, source, 3.0F);
				}
				hit.knockback(0.5 + 0.02 * blocks.count() + this.shot.thrownPush(), -motion.x, -motion.z, source, 0.0F);
				this.settle(level, this.position());
				return;
			}
			this.shot.pierce(level, hit);
			hit.hurtServer(level, source, Math.min(12.0F, 2.0F + 0.6F * blocks.count()) * this.shot.thrownPower());
			this.shot.burn(hit);
			hit.knockback(0.6 + 0.04 * blocks.count() + this.shot.thrownPush(), -motion.x, -motion.z, source, 0.0F);
		}
		if (this.age > 400 || this.getY() < level.getMinY()) {
			this.settle(level, this.position());
			return;
		}
		// as far as it can go this tick, along each way (up to what it meets: before, it stopped a whole step short of
		// the ground, and a fast fall left it hanging a block or two up in the air)
		final Vec3 moved = Entity.collideBoundingBox(this, motion, box.deflate(0.05), level, List.of());
		final boolean blockedX = Math.abs(moved.x - motion.x) > 1.0E-7;
		final boolean blockedY = Math.abs(moved.y - motion.y) > 1.0E-7;
		final boolean blockedZ = Math.abs(moved.z - motion.z) > 1.0E-7;
		final Vec3 at = this.position().add(moved);
		if (blockedX || blockedY && motion.y < 0.0 || blockedZ) {
			this.setPos(at);
			this.settle(level, at);
			return;
		}
		if (blockedY) {
			// (up into a ceiling: it stops going up, and falls)
			motion = new Vec3(motion.x, 0.0, motion.z);
			this.setDeltaMovement(motion);
		}
		this.setPos(at);
	}

	/** The space its blocks take up (turned the way they'll go down) when its middle is at {@code at}. */
	private AABB shapeBox(final Vec3 at) {
		final List<BlockPos> offsets = this.turnedOffsets(this.quarterTurns());
		final Vec3 middle = this.middleOf(offsets);
		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		int minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int maxY = Integer.MIN_VALUE;
		int maxZ = Integer.MIN_VALUE;
		for (BlockPos offset : offsets) {
			minX = Math.min(minX, offset.getX());
			minY = Math.min(minY, offset.getY());
			minZ = Math.min(minZ, offset.getZ());
			maxX = Math.max(maxX, offset.getX());
			maxY = Math.max(maxY, offset.getY());
			maxZ = Math.max(maxZ, offset.getZ());
		}
		if (offsets.isEmpty()) {
			return new AABB(at.x - 0.5, at.y - 0.5, at.z - 0.5, at.x + 0.5, at.y + 0.5, at.z + 0.5);
		}
		return new AABB(at.x + minX - middle.x, at.y + minY - middle.y, at.z + minZ - middle.z,
			at.x + maxX + 1 - middle.x, at.y + maxY + 1 - middle.y, at.z + maxZ + 1 - middle.z);
	}

	/** It's blocks (or water) again: a few moments more, then gone. */
	private void land() {
		this.entityData.set(MODE, LANDED);
		this.age = 0;
		this.setDeltaMovement(Vec3.ZERO);
	}

	/** Set down: it glides into the spot (turning square as it goes), then it's the blocks there (or the water poured there). */
	private void moveIntoPlace(final ServerLevel level) {
		final Vec3 target = this.placeMiddle;
		if (target == null) {
			this.entityData.set(MODE, RETURNING);
			return;
		}
		this.setYRot(Mth.approachDegrees(this.getYRot(), this.placeYaw, 15.0F));
		final Vec3 to = target.subtract(this.position());
		final double gap = to.length();
		if (gap < 0.05 && Math.abs(Mth.wrapDegrees(this.getYRot() - this.placeYaw)) < 0.5F || this.age > 40) {
			this.setPos(target);
			this.setYRot(this.placeYaw);
			this.finishPlacing(level);
			return;
		}
		// quick across, gentle at the end
		final double speed = Math.min(1.3, 0.12 + gap * 0.5);
		final Vec3 step = gap > speed ? to.scale(speed / gap) : to;
		this.setDeltaMovement(step);
		this.setPos(this.position().add(step));
	}

	private void finishPlacing(final ServerLevel level) {
		if (this.blocks().water()) {
			if (this.pourFrom == null || this.pour(level, this.pourFrom, true) == 0) {
				// (somebody filled the spot meanwhile: it goes home)
				this.entityData.set(MODE, RETURNING);
			}
			return;
		}
		final List<BlockPos> spots = this.placeSpots;
		boolean fits = spots != null;
		if (spots != null) {
			for (BlockPos spot : spots) {
				if (!SeedRules.roomAt(level, spot) || !level.getEntitiesOfClass(LivingEntity.class, new AABB(spot), e -> e.isAlive() && !e.isSpectator()).isEmpty()) {
					fits = false;
					break;
				}
			}
		}
		if (fits) {
			this.putDown(level, spots, this.placeRotation);
		} else {
			// (something moved in meanwhile: it comes to rest as near as it can)
			this.settle(level, this.position());
		}
	}

	/** Back where it came from: it flies home and goes back in (where something's taken its place, as near as it can). */
	private void goHome(final ServerLevel level) {
		if (this.homes.isEmpty()) {
			this.settle(level, this.position());
			return;
		}
		double x = 0.0;
		double y = 0.0;
		double z = 0.0;
		for (BlockPos home : this.homes) {
			x += home.getX() + 0.5;
			y += home.getY() + 0.5;
			z += home.getZ() + 0.5;
		}
		final Vec3 home = new Vec3(x / this.homes.size(), y / this.homes.size(), z / this.homes.size());
		final Vec3 to = home.subtract(this.position());
		final double gap = to.length();
		if (gap < 0.35 || this.age > 1200) {
			this.putBack(level);
			return;
		}
		final Vec3 step = to.scale(Math.min(1.0, 0.9 / gap) * Math.min(1.0, 0.25 + gap * 0.15));
		this.setDeltaMovement(step);
		this.setPos(this.position().add(step));
		// turning back the way it was
		this.setYRot(this.getYRot() * 0.7F);
	}

	/** The mass's box in the world with its middle here (no turning: close enough for knocking into things). */
	/** Each block's offset from the middle, turned the quarter turns it's been turned. */
	private List<BlockPos> turnedOffsets(final Rotation rotation) {
		final Blocks blocks = this.blocks();
		final List<BlockPos> out = new ArrayList<>(blocks.count());
		for (int i = 0; i < blocks.count(); i++) {
			out.add(new BlockPos(blocks.offsets()[i * 3], blocks.offsets()[i * 3 + 1], blocks.offsets()[i * 3 + 2]).rotate(rotation));
		}
		return out;
	}

	/** The quarter turns the owner has turned since lifting it. */
	private Rotation quarterTurns() {
		return switch (Math.floorMod(Math.round(this.getYRot() / 90.0F), 4)) {
			case 1 -> Rotation.CLOCKWISE_90;
			case 2 -> Rotation.CLOCKWISE_180;
			case 3 -> Rotation.COUNTERCLOCKWISE_90;
			default -> Rotation.NONE;
		};
	}

	/**
	 * Sets it down (or pours it, for water) against the block its owner is looking at: on top, beside or under it,
	 * whichever face they're looking at, keeping its shape (turned the way they've turned). Null if it's on its way
	 * down; otherwise why not (no room, or a part of it that couldn't stay there, like a flower on stone).
	 */
	@Nullable Component placeAt(final ServerLevel level, final BlockHitResult hit, final java.util.function.Predicate<BlockPos> allowed) {
		final BlockPos anchor = hit.getBlockPos().relative(hit.getDirection());
		final Component noRoom = Txt.t("nanite_mass.no_room_for_it_there", "No room for it there");
		if (this.blocks().water()) {
			if (!SeedRules.roomAt(level, anchor)) {
				return noRoom;
			}
			// it glides over the spot, then pours in
			this.pourFrom = anchor.immutable();
			this.placeMiddle = Vec3.atCenterOf(anchor).add(0.0, 0.35, 0.0);
			this.placeYaw = this.getYRot();
			this.entityData.set(MODE, PLACING);
			this.age = 0;
			return null;
		}
		final Blocks blocks = this.blocks();
		Component refused = noRoom;
		final Rotation rotation = this.quarterTurns();
		final List<BlockPos> offsets = this.turnedOffsets(rotation);
		// along the face: the part of it nearest the face goes in the spot against it (its lowest part on top of
		// something, its highest under it, its near side against a wall); across the face, it's centered where you look
		final Direction face = hit.getDirection();
		final Direction.Axis normal = face.getAxis();
		final int step = face.getAxisDirection().getStep();
		int nearest = Integer.MAX_VALUE;
		for (BlockPos offset : offsets) {
			nearest = Math.min(nearest, offset.get(normal) * step);
		}
		final Vec3 middle = this.middleOf(offsets);
		final int[] shiftBy = new int[3];
		for (Direction.Axis axis : Direction.Axis.values()) {
			shiftBy[axis.ordinal()] = axis == normal ? anchor.get(axis) - nearest * step
				: (int) Math.round(anchor.get(axis) + 0.5 - middle.get(axis));
		}
		final BlockPos shift = new BlockPos(shiftBy[0], shiftBy[1], shiftBy[2]);
		for (int up = 0; up <= 2; up++) {
			final List<BlockPos> spots = new ArrayList<>(offsets.size());
			boolean fits = true;
			for (BlockPos offset : offsets) {
				final BlockPos spot = offset.offset(shift).above(up);
				if (!SeedRules.roomAt(level, spot) || !allowed.test(spot)
					|| !level.getEntitiesOfClass(LivingEntity.class, new AABB(spot), e -> e.isAlive() && !e.isSpectator()).isEmpty()) {
					fits = false;
					break;
				}
				spots.add(spot);
			}
			if (fits) {
				// would a part of it fall straight off there (a flower on stone, a torch with nothing behind it)? Then not
				// there: you keep it. (A part resting on another part of it is checked once it's down: see setDown.)
				final Set<BlockPos> taken = new HashSet<>(spots);
				for (int i = 0; i < spots.size() && fits; i++) {
					final BlockPos spot = spots.get(i);
					final BlockState state = blocks.state(i).rotate(rotation);
					if (!state.canSurvive(level, spot) && !this.besideOwnPart(spot, taken)) {
						fits = false;
						refused = Txt.t("seed.cant_stay", "%s can't stay there", state.getBlock().getName());
					}
				}
			}
			if (fits) {
				// it glides into the spot (turning square) before it's the blocks there
				double mx = 0.0;
				double my = 0.0;
				double mz = 0.0;
				for (BlockPos spot : spots) {
					mx += spot.getX() + 0.5;
					my += spot.getY() + 0.5;
					mz += spot.getZ() + 0.5;
				}
				this.placeSpots = spots;
				this.placeRotation = rotation;
				this.placeMiddle = new Vec3(mx / spots.size(), my / spots.size(), mz / spots.size());
				this.placeYaw = Math.round(this.getYRot() / 90.0F) * 90.0F;
				this.entityData.set(MODE, PLACING);
				this.age = 0;
				return null;
			}
		}
		return refused;
	}

	/** Is a spot right next to another spot this mass is going into? */
	private boolean besideOwnPart(final BlockPos spot, final Set<BlockPos> taken) {
		for (Direction dir : Direction.values()) {
			if (taken.contains(spot.relative(dir))) {
				return true;
			}
		}
		return false;
	}

	private Vec3 middleOf(final List<BlockPos> offsets) {
		double x = 0.0;
		double y = 0.0;
		double z = 0.0;
		for (BlockPos offset : offsets) {
			x += offset.getX() + 0.5;
			y += offset.getY() + 0.5;
			z += offset.getZ() + 0.5;
		}
		return new Vec3(x / offsets.size(), y / offsets.size(), z / offsets.size());
	}

	/** The blocks go in at these spots (one each, in order), seeded and still the owner's. */
	private void putDown(final ServerLevel level, final List<BlockPos> spots, final Rotation rotation) {
		final Blocks blocks = this.blocks();
		this.setDown(level, spots, rotation);
		if (!spots.isEmpty()) {
			final BlockState first = blocks.state(0);
			level.playSound(null, spots.getFirst(), first.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.9F, 0.9F);
			level.playSound(null, spots.getFirst(), NanoSounds.SHIFT, SoundSource.PLAYERS, 0.5F, 1.2F);
		}
		NaniteBody.event("[nanotech] a nanite mass of {} blocks set down at {}", spots.size(), spots.isEmpty() ? "-" : spots.getFirst().toShortString());
		this.land();
	}

	/**
	 * Pours the water out from here: down first, then out to the sides, never up past where it started, as much as
	 * it has. Returns how many blocks of it went in (the rest, if there's no room, goes back home).
	 */
	int pour(final ServerLevel level, final BlockPos from, final boolean finish) {
		final int amount = this.blocks().count();
		if (!SeedRules.roomAt(level, from)) {
			return 0;
		}
		final PriorityQueue<BlockPos> next = new PriorityQueue<>((a, b) -> a.getY() != b.getY() ? Integer.compare(a.getY(), b.getY())
			: Double.compare(a.distSqr(from), b.distSqr(from)));
		final Set<BlockPos> seen = new HashSet<>();
		next.add(from);
		seen.add(from);
		final List<BlockPos> spots = new ArrayList<>();
		while (!next.isEmpty() && spots.size() < amount && seen.size() < 4096) {
			final BlockPos at = next.poll();
			final BlockState there = level.getBlockState(at);
			if (!(there.isAir() || there.canBeReplaced() && !SeedRules.seedableWater(there))) {
				continue;
			}
			spots.add(at);
			for (Direction dir : new Direction[] {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
				final BlockPos to = at.relative(dir);
				if (to.getY() <= from.getY() && Math.abs(to.getX() - from.getX()) <= 12 && Math.abs(to.getZ() - from.getZ()) <= 12 && seen.add(to)
					&& SeedRules.roomAt(level, to)) {
					next.add(to);
				}
			}
		}
		if (spots.isEmpty()) {
			return 0;
		}
		final SeedData seeds = SeedData.of(level);
		for (int i = 0; i < spots.size(); i++) {
			final BlockPos spot = spots.get(i);
			level.setBlock(spot, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
			if (this.owner != null) {
				seeds.put(level, spot.asLong(), new SeedData.Seed(this.owner, true, Optional.empty()));
			}
			if (i < 16) {
				SeedServer.effect(level, spot, SeedPayloads.Effect.POURED, 0);
			}
		}
		level.playSound(null, spots.getFirst(), net.minecraft.sounds.SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, 0.9F);
		NaniteBody.event("[nanotech] {} blocks of nanite water poured at {}", spots.size(), from.toShortString());
		if (finish) {
			if (spots.size() < amount) {
				// what didn't fit goes home
				this.keepOnly(spots.size());
				this.entityData.set(MODE, RETURNING);
			} else {
				this.land();
			}
		}
		return spots.size();
	}

	/** (Drops the first {@code poured} blocks: they're in the world now.) */
	private void keepOnly(final int poured) {
		final Blocks blocks = this.blocks();
		final int left = blocks.count() - poured;
		final int[] states = new int[left];
		final byte[] offsets = new byte[left * 3];
		System.arraycopy(blocks.states(), poured, states, 0, left);
		System.arraycopy(blocks.offsets(), poured * 3, offsets, 0, left * 3);
		this.entityData.set(BLOCKS, new Blocks(states, offsets, blocks.water()));
		if (this.homes.size() > poured) {
			this.homes.subList(0, poured).clear();
		}
	}

	/** Comes to rest here (thrown and landed): as blocks around this spot, or poured out (water, putting out fires). */
	private void settle(final ServerLevel level, final Vec3 at) {
		final BlockPos center = BlockPos.containing(at);
		if (this.blocks().water()) {
			// a splash: fires out, burning things out, then the water pours out where it hit
			for (BlockPos pos : BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 2, 2))) {
				if (level.getBlockState(pos).getBlock() instanceof BaseFireBlock) {
					level.removeBlock(pos, false);
				}
			}
			for (Entity near : level.getEntities(this, new AABB(center).inflate(3.0))) {
				near.clearFire();
			}
			SeedServer.effect(level, center, SeedPayloads.Effect.SPLASH, 0);
			level.playSound(null, center, net.minecraft.sounds.SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 1.0F, 1.0F);
			BlockPos from = center;
			for (int up = 0; up < 3 && !SeedRules.roomAt(level, from); up++) {
				from = from.above();
			}
			// down to the ground under it (water poured where it hit a wall would hang there in the air)
			for (int down = 0; down < 32 && from.getY() > level.getMinY() && open(level, from.below()); down++) {
				from = from.below();
			}
			final int poured = this.pour(level, from, false);
			if (poured < this.blocks().count()) {
				// (no room for all of it: the rest goes home)
				this.keepOnly(poured);
				this.entityData.set(MODE, RETURNING);
				return;
			}
			this.land();
			return;
		}
		// blocks: each one as near its place around here as there's room for
		final Rotation rotation = this.quarterTurns();
		final List<BlockPos> offsets = this.turnedOffsets(rotation);
		final Vec3 middle = this.middleOf(offsets);
		final BlockPos shift = BlockPos.containing(at.x - middle.x + 0.5, at.y - middle.y + 0.5, at.z - middle.z + 0.5);
		final List<BlockPos> spots = new ArrayList<>(offsets.size());
		final Set<BlockPos> taken = new HashSet<>();
		final Blocks blocks = this.blocks();
		for (int i = 0; i < offsets.size(); i++) {
			BlockPos spot = offsets.get(i).offset(shift);
			for (int up = 0; up < 4 && (!landsAt(level, spot) || taken.contains(spot)); up++) {
				spot = spot.above();
			}
			if (!landsAt(level, spot) || taken.contains(spot)) {
				// nowhere for this one: it drops as an item (and its seed with it)
				Block.dropResources(blocks.state(i), level, offsets.get(i).offset(shift));
				Block.popResource(level, offsets.get(i).offset(shift), new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES));
				spot = null;
			}
			spots.add(spot);
			if (spot != null) {
				taken.add(spot);
			}
		}
		for (BlockPos spot : spots) {
			if (spot != null && !SeedRules.roomAt(level, spot)) {
				level.destroyBlock(spot, true); // a flower or a torch where it landed pops off
			}
		}
		this.setDown(level, spots, rotation);
		level.playSound(null, center, blocks.state(0).getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 0.8F);
		this.land();
	}

	/** Open air (or grass, or a flower) that water falls through: not water itself, or a lake would take it in. */
	private static boolean open(final ServerLevel level, final BlockPos pos) {
		return SeedRules.roomAt(level, pos) && level.getFluidState(pos).isEmpty();
	}

	/**
	 * Can a thrown block come down here: room for it, or a little plant (a flower, a torch, nothing you'd bump into and
	 * gone with a tap) that it knocks off, the way a falling block would. Not one with someone's nanites in it.
	 */
	private static boolean landsAt(final ServerLevel level, final BlockPos pos) {
		if (SeedRules.roomAt(level, pos)) {
			return true;
		}
		final BlockState there = level.getBlockState(pos);
		return there.getCollisionShape(level, pos).isEmpty() && there.getDestroySpeed(level, pos) == 0.0F && there.getFluidState().isEmpty()
			&& !there.hasBlockEntity() && SeedData.of(level).get(pos.asLong()) == null;
	}

	/** Home again: each block back in its own place (or as near as there's room for). */
	private void putBack(final ServerLevel level) {
		final Blocks blocks = this.blocks();
		if (blocks.water()) {
			// water fills its old spots that are still free (and pours out from there if they're not)
			final List<BlockPos> free = new ArrayList<>();
			for (BlockPos home : this.homes) {
				if (SeedRules.roomAt(level, home)) {
					free.add(home);
				}
			}
			final SeedData seeds = SeedData.of(level);
			for (BlockPos home : free) {
				level.setBlock(home, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
				if (this.owner != null) {
					seeds.put(level, home.asLong(), new SeedData.Seed(this.owner, true, Optional.empty()));
				}
			}
			if (free.size() < blocks.count() && !this.homes.isEmpty()) {
				this.keepOnly(free.size());
				this.pour(level, this.homes.getFirst().above(), false);
			}
			level.playSound(null, BlockPos.containing(this.position()), NanoSounds.GATHER, SoundSource.PLAYERS, 0.6F, 1.2F);
			this.land();
			return;
		}
		final List<BlockPos> spots = new ArrayList<>();
		final Set<BlockPos> taken = new HashSet<>();
		for (int i = 0; i < blocks.count(); i++) {
			BlockPos spot = i < this.homes.size() ? this.homes.get(i) : BlockPos.containing(this.position());
			for (int up = 0; up < 4 && (!SeedRules.roomAt(level, spot) || taken.contains(spot)); up++) {
				spot = spot.above();
			}
			if (!SeedRules.roomAt(level, spot) || taken.contains(spot)) {
				Block.dropResources(blocks.state(i), level, spot);
				Block.popResource(level, spot, new net.minecraft.world.item.ItemStack(com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES));
				spots.add(null);
				continue;
			}
			spots.add(spot);
			taken.add(spot);
		}
		this.setDown(level, spots, Rotation.NONE);
		level.playSound(null, BlockPos.containing(this.position()), NanoSounds.GATHER, SoundSource.PLAYERS, 0.6F, 1.2F);
		this.land();
	}

	/**
	 * Its blocks into these spots (null: nowhere for that one), all at once (see SeedServer.setAll), each with its Seed
	 * Nanites; any that can't stay where it went breaks off the usual way, its Seed Nanites with it.
	 */
	private void setDown(final ServerLevel level, final List<BlockPos> spots, final Rotation rotation) {
		final Blocks blocks = this.blocks();
		final List<BlockState> states = new ArrayList<>(spots.size());
		for (int i = 0; i < spots.size(); i++) {
			final BlockPos spot = spots.get(i);
			final boolean wet = spot != null && level.getFluidState(spot).isSourceOfType(net.minecraft.world.level.material.Fluids.WATER);
			states.add(SeedRules.settled(blocks.state(i).rotate(rotation), wet));
		}
		final SeedData seeds = SeedData.of(level);
		if (this.owner != null) {
			for (BlockPos spot : spots) {
				if (spot != null) {
					seeds.put(level, spot.asLong(), new SeedData.Seed(this.owner, false, Optional.empty()));
				}
			}
		}
		SeedServer.setAll(level, spots, states);
		// anything that can't stay where it ended up (a flower thrown onto stone, or whatever held it up is gone by the
		// time it got there) breaks off the usual way, rather than floating there until something nudges it
		for (int i = 0; i < spots.size(); i++) {
			final BlockPos at = spots.get(i);
			if (at != null && level.getBlockState(at).is(states.get(i).getBlock()) && !level.getBlockState(at).canSurvive(level, at)) {
				level.destroyBlock(at, true);
			}
		}
		SeedServer.dropFallen(level, spots, states);
	}

	/** Thrown the way its owner looks. */
	void launch(final ServerPlayer player) {
		this.setDeltaMovement(player.getLookAngle().scale(1.3).add(player.getDeltaMovement().multiply(1.0, 0.0, 1.0)));
		this.entityData.set(MODE, THROWN);
		this.age = 0;
		this.struck.clear();
		this.shot = com.jaymospowers.power.nanite.server.ShotEnchants.of(player);
	}

	/** Sent back home. */
	void sendBack() {
		this.entityData.set(MODE, RETURNING);
		this.age = 0;
	}

	/** Nearer or farther from its owner. */
	void reach(final float change) {
		this.distance = Mth.clamp(this.distance + change, SeedRules.NEAREST, SeedRules.FARTHEST);
	}

	// ---------------------------------------------------------------- what it isn't: something to hit, push or pick

	@Override
	public boolean hurtServer(final ServerLevel level, final DamageSource source, final float damage) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean fireImmune() {
		return true;
	}

	@Override
	public boolean shouldBeSaved() {
		// (once it's blocks again, it's only a look: saving it would bring the blocks back a second time)
		return !this.isRemoved() && this.mode() != LANDED;
	}

	// ---------------------------------------------------------------- kept with the world (it heads home when the world loads again)

	@Override
	protected void addAdditionalSaveData(final ValueOutput output) {
		final Blocks blocks = this.blocks();
		final List<BlockState> states = new ArrayList<>(blocks.count());
		for (int i = 0; i < blocks.count(); i++) {
			states.add(blocks.state(i));
		}
		output.store("blocks", BlockState.CODEC.listOf(), states);
		final int[] offsets = new int[blocks.offsets().length];
		for (int i = 0; i < offsets.length; i++) {
			offsets[i] = blocks.offsets()[i];
		}
		output.putIntArray("offsets", offsets);
		output.putBoolean("water", blocks.water());
		output.store("homes", BlockPos.CODEC.listOf(), new ArrayList<>(this.homes));
		if (this.owner != null) {
			output.store("owner", UUIDUtil.CODEC, this.owner);
		}
		output.putFloat("lift_yaw", this.liftYaw);
	}

	@Override
	protected void readAdditionalSaveData(final ValueInput input) {
		final List<BlockState> states = input.read("blocks", BlockState.CODEC.listOf()).orElse(List.of());
		final int[] raw = input.getIntArray("offsets").orElse(new int[0]);
		final int count = Math.min(states.size(), raw.length / 3);
		final int[] ids = new int[count];
		final byte[] offsets = new byte[count * 3];
		for (int i = 0; i < count; i++) {
			ids[i] = Block.getId(states.get(i));
			offsets[i * 3] = (byte) raw[i * 3];
			offsets[i * 3 + 1] = (byte) raw[i * 3 + 1];
			offsets[i * 3 + 2] = (byte) raw[i * 3 + 2];
		}
		this.entityData.set(BLOCKS, new Blocks(ids, offsets, input.getBooleanOr("water", false)));
		this.homes.clear();
		this.homes.addAll(input.read("homes", BlockPos.CODEC.listOf()).orElse(List.of()));
		if (!this.homes.isEmpty()) {
			this.entityData.set(HOME, this.homes.getFirst());
		}
		this.owner = input.read("owner", UUIDUtil.CODEC).orElse(null);
		this.liftYaw = input.getFloatOr("lift_yaw", 0.0F);
		// (whoever was carrying it isn't any more: it heads home)
		this.entityData.set(MODE, RETURNING);
	}
}
