package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.UUID;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A wreath come for whoever dreamt of it ({@link WreathCalls}): down out of the sky, to hang in the air before them till they take it, or
 * walk away. It is only the sight of the wreath: the one itself is made as it's taken, so one never saved, or gone with a crash, loses nothing.
 */
public final class CallingWreath extends Entity implements ItemSupplier {
	// ---- tuning ----
	/** How far off and how high up it comes from, and how far before them, off the ground, it hangs (blocks). */
	private static final double FAR = 14.0, HIGH = 30.0, BEFORE = 2.2, OVER = 1.25;
	/** The share of the way left it covers in a tick, the least and most it moves (blocks a tick), and the bob as it hangs. */
	private static final double EASE = 0.06, SLOWEST = 0.05, FASTEST = 0.9, BOB = 0.08;
	/** This near its place, it has come. */
	private static final double THERE = 0.15;
	/** It gives up the chase after this long, and hangs there this long (ticks); this far from it (blocks), they've walked away. */
	static final int CHASE = 600, HANGS = 3600;
	static final double LEFT = 16.0;
	/** Going back up: how long, and how much faster each tick. */
	private static final int RISES = 50;
	private static final double RISE = 0.03;

	private static final EntityDataAccessor<Integer> WREATH = SynchedEntityData.defineId(CallingWreath.class, EntityDataSerializers.INT);
	public static EntityType<CallingWreath> TYPE;

	private @Nullable UUID called;
	private @Nullable Vec3 place;
	private int hung, rising = -1;

	public CallingWreath(EntityType<? extends CallingWreath> type, Level level) {
		super(type, level);
		this.noPhysics = true;
		this.setNoGravity(true);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("calling_wreath"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<CallingWreath>of(CallingWreath::new, MobCategory.MISC)
			.sized(0.7F, 0.7F).fireImmune().noSave().noSummon().noLootTable().clientTrackingRange(6).updateInterval(1).build(key));
	}

	/** {@code wreath} sets out for {@code player}, from high in front of them. */
	static CallingWreath send(ServerPlayer player, SigilWreath wreath) {
		ServerLevel level = player.level();
		CallingWreath it = new CallingWreath(TYPE, level);
		it.called = player.getUUID();
		it.entityData.set(WREATH, wreath.ordinal());
		Vec3 from = player.position().add(ahead(player).scale(FAR)).add(0.0, HIGH, 0.0);
		it.setPos(from.x, from.y, from.z);
		level.addFreshEntity(it);
		WreathWork.sound(level, player.position().add(0.0, 8.0, 0.0), SoundEvents.AMETHYST_BLOCK_RESONATE, 1.5F, 1.2F);
		return it;
	}

	private static Vec3 ahead(ServerPlayer player) {
		return Vec3.directionFromRotation(0.0F, player.getYRot());
	}

	SigilWreath wreath() {
		SigilWreath[] all = SigilWreath.values();
		return all[Mth.clamp(this.entityData.get(WREATH), 0, all.length - 1)];
	}

	/** Whether it hangs before them now, to be taken. */
	boolean waiting() {
		return this.place != null && this.rising < 0;
	}

	@Override
	public ItemStack getItem() {
		SigilWreathItem item = SigilWreaths.item(this.wreath());
		return item == null ? ItemStack.EMPTY : new ItemStack(item);
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.rising >= 0) {
			this.setPos(this.getX(), this.getY() + this.rising * RISE, this.getZ());
			if (++this.rising > RISES) {
				this.discard();
			}
			return;
		}
		ServerPlayer player = this.called != null && level.getPlayerByUUID(this.called) instanceof ServerPlayer here ? here : null;
		if (player == null || !player.isAlive() || Downed.isDowned(player) || !SigilWreaths.available(level.getServer(), this.wreath())) {
			// (the dream is theirs yet: it comes again)
			this.leave();
			return;
		}
		if (this.tickCount % 4 == 0) {
			level.sendParticles(MagicFx.mote(this.wreath().color, 0.6F), this.getX(), this.getY() + 0.35, this.getZ(), 1, 0.15, 0.15, 0.15, 0.0);
		}
		if (this.place == null) {
			this.come(level, player);
		} else {
			this.hang(level, player);
		}
	}

	private void come(ServerLevel level, ServerPlayer player) {
		if (this.tickCount > CHASE) {
			this.leave();
			return;
		}
		Vec3 to = player.position().add(ahead(player).scale(BEFORE)).add(0.0, OVER, 0.0), way = to.subtract(this.position());
		double left = way.length();
		if (left <= THERE) {
			this.place = this.position();
			MagicFx.ring(level, this.position().add(0.0, 0.35, 0.0), ahead(player), 1.1F, this.wreath().color, 14);
			WreathWork.sound(level, this.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 0.8F);
			return;
		}
		Vec3 step = way.scale(Math.min(1.0, Mth.clamp(left * EASE, SLOWEST, FASTEST) / left));
		this.setPos(this.getX() + step.x, this.getY() + step.y, this.getZ() + step.z);
	}

	private void hang(ServerLevel level, ServerPlayer player) {
		this.hung++;
		this.setPos(this.place.x, this.place.y + Math.sin(this.hung * 0.08) * BOB, this.place.z);
		if (this.hung % 80 == 0) {
			WreathWork.sound(level, this.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 0.5F, 0.9F);
		}
		boolean fighting = !WreathCalls.calm(player);
		if (player.distanceToSqr(this.place) > LEFT * LEFT || this.hung > HANGS) {
			// (driven off by a fight isn't walking away)
			if (!fighting) {
				WreathCalls.refused(player, this.wreath());
			}
			this.leave();
		}
	}

	/** Back up where it came from. */
	void leave() {
		if (this.rising < 0) {
			this.rising = 0;
			if (this.level() instanceof ServerLevel level) {
				WreathWork.sound(level, this.position(), SoundEvents.BEACON_DEACTIVATE, 0.5F, 1.6F);
			}
		}
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 at) {
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer taker) {
			// (nobody else's hand closes on it)
			if (!taker.getUUID().equals(this.called) || !this.waiting() || !WreathCalls.take(taker, this.wreath(), this.position())) {
				return InteractionResult.FAIL;
			}
			this.discard();
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public boolean isPickable() {
		return !this.isRemoved();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(WREATH, 0);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}
}
