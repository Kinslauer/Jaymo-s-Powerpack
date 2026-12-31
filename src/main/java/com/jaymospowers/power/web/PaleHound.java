package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The pale ghost of a dog (Andy's pick, 2026-12-30). Somebody who has cut or beaten a person free of him ({@link #SAVED}) may find it beside
 * them on a later night: it stays till morning and leads them to whoever's still held, never far ahead, and waits when they fall behind.
 * Nothing hurts it and it hurts nothing. With nobody left to find, it lies down by them.
 */
public final class PaleHound extends Wolf {
	// ---- tuning ----
	/** How far off it can smell somebody he's taken, and nearer than this there's no need of it (blocks). */
	private static final double SMELLS = 176.0, FOUND = 7.0;
	private static final double NEEDED = 20.0;
	/** It keeps this near ahead of you, and comes back when you're this far behind (blocks). */
	private static final double AHEAD = 11.0, BEHIND = 20.0;
	private static final double RUNS = 1.35;
	/** How often it looks again (ticks). */
	private static final int LOOKS = 10;
	private static final int PALE = 0xA8D8FF;

	public static EntityType<PaleHound> TYPE;
	/** On a player: how many people they've got back from him. */
	static final AttachmentType<Integer> SAVED = AttachmentRegistry.create(JaymosPowers.id("reef_saved"), b -> b.persistent(Codec.INT).copyOnDeath());

	private @Nullable UUID whose;
	private boolean told;

	public PaleHound(EntityType<? extends PaleHound> type, Level level) {
		super(type, level);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("pale_hound"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<PaleHound>of(PaleHound::new, MobCategory.MISC)
			.sized(0.6F, 0.85F).eyeHeight(0.68F).clientTrackingRange(10).noLootTable().noSave().build(key));
		FabricDefaultAttributeRegistry.register(TYPE, Wolf.createAttributes());
		Taken.FREED.add((mob, by) -> {
			if (by != null && WebInhabit.humanoid(mob)) {
				by.setAttached(SAVED, by.getAttachedOrElse(SAVED, 0) + 1);
			}
		});
	}

	/** Whether it should come to {@code player} now: they've saved somebody, and somebody's still held not too near. */
	static boolean wanted(ServerLevel home, ServerPlayer player) {
		if (player.getAttachedOrElse(SAVED, 0) < 1 || !player.isAlive() || player.isSpectator() || with(home, player)) {
			return false;
		}
		Mob near = Taken.nearest(home, player.position(), SMELLS);
		return near != null && near.distanceTo(player) > NEEDED;
	}

	private static boolean with(ServerLevel home, ServerPlayer player) {
		return !home.getEntities(TYPE, hound -> player.getUUID().equals(hound.whose)).isEmpty();
	}

	/** It's there beside {@code player}. */
	static @Nullable PaleHound comes(ServerLevel home, ServerPlayer player) {
		PaleHound hound = TYPE.create(home, EntitySpawnReason.EVENT);
		if (hound == null) {
			return null;
		}
		Vec3 aside = Vec3.directionFromRotation(0.0F, player.getYRot() + 70.0F).scale(2.5);
		BlockPos ground = ShellNights.ground(home, player.position().add(aside));
		Vec3 at = ground != null && Math.abs(ground.getY() - player.getY()) < 3.0 ? player.position().add(aside).with(net.minecraft.core.Direction.Axis.Y, ground.getY()) : player.position();
		hound.whose = player.getUUID();
		hound.snapTo(at.x, at.y, at.z, player.getYRot(), 0.0F);
		hound.setPermanentlyInvulnerable(true);
		hound.setPersistenceRequired();
		if (!home.addFreshEntity(hound)) {
			return null;
		}
		MagicFx.pool(home, at.add(0.0, 0.05, 0.0), 1.6F, PALE, 30);
		home.playSound(null, at.x, at.y, at.z, SoundEvents.WOLF_SHAKE, SoundSource.NEUTRAL, 1.0F, 0.7F);
		home.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1.4F, 0.6F);
		return hound;
	}

	@Override
	protected void registerGoals() {
		// (it only does what it came for)
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		return InteractionResult.PASS;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		ServerPlayer player = this.whose == null ? null : level.getServer().getPlayerList().getPlayer(this.whose);
		if (player == null || player.level() != level || !player.isAlive() || !BlackShell.here(level.getServer()) || !ShellNights.dark(level)) {
			this.goes(level);
			return;
		}
		if (this.tickCount % 6 == 0) {
			level.sendParticles(MagicFx.wisp(PALE, 0.5F), this.getX(), this.getY() + 0.5, this.getZ(), 1, 0.2, 0.2, 0.2, 0.0);
		}
		if (this.tickCount % LOOKS != 0) {
			return;
		}
		double back = this.distanceTo(player);
		if (back > BEHIND * 2.5) {
			this.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
			this.getNavigation().stop();
			return;
		}
		Mob held = Taken.nearest(level, player.position(), SMELLS);
		boolean rests = held == null && back < 4.0;
		this.setInSittingPose(rests);
		if (held == null) {
			if (!rests) {
				this.getNavigation().moveTo(player, RUNS);
			}
			return;
		}
		if (this.distanceTo(held) < FOUND) {
			this.getNavigation().stop();
			this.getLookControl().setLookAt(held);
			if (!this.told) {
				this.told = true;
				level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.WOLF_SHAKE, SoundSource.NEUTRAL, 1.6F, 1.2F);
				MagicFx.ring(level, this.position().add(0.0, 0.2, 0.0), 2.4F, PALE);
			}
			return;
		}
		this.told = false;
		if (back > BEHIND) {
			this.getNavigation().moveTo(player, RUNS);
		} else if (back > AHEAD) {
			// (it stands and looks round for you)
			this.getNavigation().stop();
			this.getLookControl().setLookAt(player);
		} else {
			// (a little way at a time: a path only reaches so far)
			Vec3 to = held.position().subtract(this.position());
			Vec3 next = to.length() < 16.0 ? held.position() : this.position().add(to.normalize().scale(16.0));
			BlockPos ground = ShellNights.ground(level, next);
			this.getNavigation().moveTo(next.x, ground == null ? next.y : ground.getY(), next.z, RUNS);
			// and its scent of them hangs in the air
			for (int i = 1; i <= 4; i++) {
				Vec3 at = this.position().add(to.normalize().scale(i * 1.5)).add(0.0, 0.6, 0.0);
				level.sendParticles(MagicFx.wisp(PALE, 0.4F), at.x, at.y, at.z, 1, 0.1, 0.1, 0.1, 0.0);
			}
		}
	}

	private void goes(ServerLevel level) {
		MagicFx.blast(level, this.position().add(0.0, 0.5, 0.0), 1.2F, PALE);
		this.discard();
	}
}
