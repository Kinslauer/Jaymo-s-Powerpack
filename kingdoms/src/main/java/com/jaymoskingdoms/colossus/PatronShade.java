package com.jaymoskingdoms.colossus;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.faith.Patron;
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
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-15): "this should be a smaller patron instead, like how the large one comes if you get low enough rep". A
 * patron's shade: its colossus ({@link PatronColossus}) at a man's height, faceless and pale, with its patron's marks (the
 * Truth's bare). It comes to one player only, whose karma and favour have gone bad ({@link Shades}), and nobody else's
 * client ever hears of it. It is never solid, never hit, never saved; {@link Shades} and the pocket rooms move it.
 * <ul>
 * <li>{@link #WATCH}: it stands at the edge of sight and watches. Looked at, it is gone. Walked up to unseen, it is real:
 * it strikes or it runs.</li>
 * <li>{@link #AWAY}: in a pocket room, its back to you. Come close and it turns.</li>
 * <li>{@link #LUNGE}: it comes at you, fast.</li>
 * </ul>
 */
public final class PatronShade extends Entity {
	/** How tall it stands (blocks): a man's height. */
	public static final float HEIGHT = 2.0F;
	/** What it is doing. */
	public static final int WATCH = 0, AWAY = 1, LUNGE = 2;
	/** Ticks it takes to come, and to go. */
	public static final int FADE_IN = 20, FADE_OUT = 8;

	public static EntityType<PatronShade> TYPE;

	private static final EntityDataAccessor<Integer> PATRON = SynchedEntityData.defineId(PatronShade.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> MODE = SynchedEntityData.defineId(PatronShade.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> LEAVING = SynchedEntityData.defineId(PatronShade.class, EntityDataSerializers.BOOLEAN);

	/** Server: the one it came for. */
	@Nullable UUID who;
	/** Server: ticks since it came, since it began to go (-1 not). */
	int age, gone = -1;
	/** Client: the level time it was first seen, began to go. */
	public long seenAt = -1L, goneAt = -1L;

	public PatronShade(EntityType<? extends PatronShade> type, Level level) {
		super(type, level);
		this.noPhysics = true;
		this.setNoGravity(true);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("patron_shade"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<PatronShade>of(PatronShade::new, MobCategory.MISC)
			.noLootTable()
			.noSave()
			.noSummon()
			.fireImmune()
			.sized(0.6F, HEIGHT)
			.clientTrackingRange(8)
			.updateInterval(1)
			.build(key));
	}

	static PatronShade make(ServerLevel level, Patron patron, int mode, UUID who, Vec3 at, float yaw) {
		PatronShade s = new PatronShade(TYPE, level);
		s.entityData.set(PATRON, patron.ordinal());
		s.entityData.set(MODE, mode);
		s.who = who;
		s.setPos(at.x, at.y, at.z);
		s.setYRot(yaw);
		s.setOldPosAndRot();
		level.addFreshEntity(s);
		return s;
	}

	public Patron patron() {
		Patron[] all = Patron.values();
		return all[Mth.clamp(this.entityData.get(PATRON), 0, all.length - 1)];
	}

	public int mode() {
		return this.entityData.get(MODE);
	}

	void mode(int mode) {
		this.entityData.set(MODE, mode);
	}

	/** Begins to go; it fades and is gone {@link #FADE_OUT} ticks later. */
	void leave() {
		if (this.gone < 0) {
			this.gone = 0;
			this.entityData.set(LEAVING, true);
		}
	}

	boolean leaving() {
		return this.gone >= 0;
	}

	/** Turns to face {@code at}. */
	void face(Vec3 at) {
		double dx = at.x - this.getX(), dz = at.z - this.getZ();
		if (dx * dx + dz * dz > 1.0E-4) {
			this.setYRot((float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F);
		}
	}

	/** {@code sp} looks at it now: near enough the middle of their view, and nothing between. */
	boolean watchedBy(ServerPlayer sp, double cosine) {
		Vec3 to = this.position().add(0.0, HEIGHT * 0.6, 0.0).subtract(sp.getEyePosition());
		double distance = to.length();
		return distance < 1.0E-3 || sp.getViewVector(1.0F).dot(to.scale(1.0 / distance)) > cosine && sp.hasLineOfSight(this);
	}

	// ---- the client's clock ----

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (this.level().isClientSide() && LEAVING.equals(accessor) && this.entityData.get(LEAVING) && this.goneAt < 0) {
			this.goneAt = this.level().getGameTime();
		}
	}

	// ---- who sees it: the one it came for, and nobody else ----

	@Override
	public boolean broadcastToPlayer(ServerPlayer player) {
		return this.who != null && this.who.equals(player.getUUID());
	}

	// ---- nothing touches it ----

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(PATRON, 0);
		builder.define(MODE, WATCH);
		builder.define(LEAVING, false);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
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
	public boolean canBeCollidedWith(@Nullable Entity entity) {
		return false;
	}

	@Override
	public boolean isAttackable() {
		return false;
	}
}
