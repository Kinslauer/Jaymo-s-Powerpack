package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A shadow of the {@link ReefKing} (Andy's pick, 2026-12-30): on a later night one can walk into the town his drakes are down on. It
 * fights as he does, but it knows only one of his moves and has a third of his strength ({@link #STRENGTH}), a little more the longer
 * he's up there, with no plate, no ride and no crown to lose. Beaten, it runs back to where he means to come down, and that place shows
 * from then on, a dark column with red in it ({@link #marks}): when he comes, he comes there ({@link ShellNights#descends}).
 */
public final class ShellShadow implements ShellThings.Thing {
	// ---- tuning ----
	/** What share of him it has, how much more each night after the third, and the most it ever has. */
	static final float STRENGTH = 1.0F / 3.0F;
	private static final float MORE = 0.03F, MOST = 0.55F;
	/** It rises this far from where his drakes came down (blocks). */
	private static final double FROM = 20.0, TO = 30.0;
	/** The place it shows: this far off (blocks). How often it's shown (ticks), and from how far. */
	private static final double AWAY = 44.0, FARTHEST = 64.0;
	private static final int SHOWS = 60;
	private static final double SEEN = 220.0;
	private static final int BLACK = 0x16121C, RED = 0xD91622;
	private static final int[] MOVES = {ReefKing.SLAM, ReefKing.SPEAR, ReefKing.SWORD, ReefKing.AXE, ReefKing.WHIP};

	/** On a shadow's body: the one move it knows, and its share of his strength. */
	static final AttachmentType<Integer> MOVE = AttachmentRegistry.create(JaymosPowers.id("reef_shadow_move"), b -> b.persistent(Codec.INT));
	static final AttachmentType<Float> SHARE = AttachmentRegistry.create(JaymosPowers.id("reef_shadow_share"), b -> b.persistent(Codec.FLOAT));
	/** On the Overworld: where he'll come down. */
	static final AttachmentType<BlockPos> LANDS = AttachmentRegistry.create(JaymosPowers.id("reef_king_lands"), b -> b.persistent(BlockPos.CODEC));

	private @Nullable Mob shadow;

	static boolean is(Mob mob) {
		return mob.hasAttached(MOVE);
	}

	/** How much of a blow of his {@code king} strikes: all of it, or a shadow's share. */
	static float share(Mob king) {
		return king.getAttachedOrElse(SHARE, 1.0F);
	}

	@Override
	public boolean begins(ServerLevel home, ShellThings.Night night) {
		for (int i = 0; i < 10; i++) {
			double turn = home.getRandom().nextDouble() * Math.PI * 2.0, away = FROM + home.getRandom().nextDouble() * (TO - FROM);
			BlockPos at = ShellNights.ground(home, night.at.add(Math.cos(turn) * away, 0.0, Math.sin(turn) * away));
			if (at != null && home.getFluidState(at).isEmpty() && home.getFluidState(at.below()).isEmpty()) {
				this.shadow = rise(home, at, MOVES[home.getRandom().nextInt(MOVES.length)], Math.min(MOST, STRENGTH + MORE * Math.max(0, night.number - 3)));
				return this.shadow != null;
			}
		}
		return false;
	}

	/** One rises at {@code at}, knowing only {@code move}. */
	static @Nullable Mob rise(ServerLevel level, BlockPos at, int move, float share) {
		Mob body = ReefKing.body(level, Vec3.atBottomCenterOf(at), 0.0F);
		if (body == null) {
			return null;
		}
		body.setAttached(MOVE, move);
		body.setAttached(SHARE, share);
		body.setAttached(ReefKing.KING, at.asLong());
		body.setPersistenceRequired();
		if (!level.addFreshEntity(body)) {
			return null;
		}
		ReefKing.dress(level, body);
		set(body, Attributes.MAX_HEALTH, ReefKing.HEALTH * share - WebInhabit.HEALTH_BONUS);
		set(body, Attributes.ATTACK_DAMAGE, ReefKing.DAMAGE * share);
		set(body, Attributes.MOVEMENT_SPEED, ReefKing.SPEED);
		set(body, Attributes.KNOCKBACK_RESISTANCE, 0.6);
		body.setHealth(body.getMaxHealth());
		Vec3 c = body.position();
		MagicFx.pool(level, c.add(0.0, 0.05, 0.0), 4.0F, BLACK, 60);
		MagicFx.ring(level, c.add(0.0, 0.1, 0.0), 5.0F, RED);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 2.0F, 0.9F);
		return body;
	}

	private static void set(Mob mob, Holder<Attribute> attribute, double value) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null) {
			instance.setBaseValue(value);
		}
	}

	@Override
	public boolean tick(ServerLevel home, ShellThings.Night night) {
		return this.shadow != null && this.shadow.isAlive() && !this.shadow.isRemoved() && is(this.shadow);
	}

	@Override
	public void ends(ServerLevel home, ShellThings.Night night) {
		if (this.shadow != null && !this.shadow.isRemoved() && is(this.shadow)) {
			gone(home, this.shadow);
		}
		this.shadow = null;
	}

	private static void gone(ServerLevel level, Mob shadow) {
		Vec3 at = shadow.position();
		MagicFx.pool(level, at.add(0.0, 0.05, 0.0), 3.4F, BLACK, 60);
		shadow.discard();
	}

	/** It's down: it runs back to where he'll come, and the place is known. */
	static void beaten(ServerLevel level, Mob shadow) {
		Vec3 at = shadow.position().add(0.0, 0.3, 0.0);
		MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 4.0F, BLACK);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 2.0F, 1.2F);
		gone(level, shadow);
		if (level != level.getServer().overworld() || !BlackShell.here(level.getServer())) {
			return;
		}
		BlockPos lands = place(level, at);
		if (lands != null) {
			level.setAttached(LANDS, lands);
			MagicFx.stroke(level, at, Vec3.atBottomCenterOf(lands).add(0.0, 0.4, 0.0), new Vec3(0.0, 9.0, 0.0), 0.9F, BLACK, 40);
			show(level, lands);
		}
	}

	/** Open ground some way off, for him to come down on. */
	static @Nullable BlockPos place(ServerLevel level, Vec3 from) {
		double turn = level.getRandom().nextDouble() * Math.PI * 2.0;
		BlockPos any = null;
		for (int i = 0; i < 16; i++) {
			double angle = turn + i * Math.PI / 8.0, away = AWAY + level.getRandom().nextDouble() * (FARTHEST - AWAY);
			BlockPos at = ShellNights.ground(level, from.add(Math.cos(angle) * away, 0.0, Math.sin(angle) * away));
			if (at == null || !level.getFluidState(at).isEmpty() || !level.getFluidState(at.below()).isEmpty()) {
				continue;
			}
			any = at;
			if (level.canSeeSky(at)) {
				return at;
			}
		}
		return any;
	}

	private static void show(ServerLevel level, BlockPos lands) {
		Vec3 at = Vec3.atBottomCenterOf(lands);
		MagicFx.beam(level, at.add(0.0, 90.0, 0.0), at, 1.4F, BLACK, SHOWS + 8);
		MagicFx.beam(level, at.add(0.0, 90.0, 0.0), at, 0.25F, RED, SHOWS + 8);
		MagicFx.pool(level, at.add(0.0, 0.05, 0.0), 5.0F, BLACK, SHOWS + 8);
	}

	/** (Every tick the black is here.) Shows where he'll come down, once it's known, to whoever's near enough to see. */
	static void marks(ServerLevel home) {
		if (home.getGameTime() % SHOWS != 0) {
			return;
		}
		BlockPos lands = home.getAttached(LANDS);
		if (lands == null || ReefKing.up(home)) {
			return;
		}
		for (ServerPlayer player : home.players()) {
			if (player.blockPosition().closerThan(lands, SEEN)) {
				show(home, lands);
				return;
			}
		}
	}

	/** Where he comes down for a fight about {@code at}: the known place if it's near enough, and then it's used up. */
	static @Nullable BlockPos lands(ServerLevel home, Vec3 at) {
		BlockPos lands = home.getAttached(LANDS);
		if (lands == null || !home.isLoaded(lands) || Vec3.atCenterOf(lands).distanceTo(at) > SEEN * 0.6) {
			return null;
		}
		home.removeAttached(LANDS);
		return lands;
	}
}
