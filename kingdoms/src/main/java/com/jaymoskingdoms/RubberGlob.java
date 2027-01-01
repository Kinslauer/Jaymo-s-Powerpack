package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.TreeLocks;
import com.mojang.math.Transformation;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Blood Awakening, Rubber-folk (Andy: "should also turn into a glob you shooot out and attaches to a player, sapping them
 * while attached. must be removed by someone else by attacking it"). An awakened Rubber-folk with nothing weak to swallow
 * in front of them flings a pink glob of themselves at whoever they're looking at ({@link #fling}). It homes in and sticks
 * to the chest, and while it clings it saps its host: a little harm now and then ({@link #SAP}), which mends its maker,
 * and a drag on their legs and their belly. The host can't pull it off. Anyone else can knock it off with a blow: the
 * glob has a body of its own for that ({@link Interaction}), which its host is never sent, so it never gets in the way of
 * their own swings or hands. It also lets go if its maker dies, leaves, or is more than {@link #LEASH} blocks away, or
 * when the host dies or goes down.
 */
public final class RubberGlob {
	/** How far the glob reaches (blocks), how fast it flies (blocks a tick), and how long it may fly (ticks). */
	static final double RANGE = 16.0, SPEED = 1.1;
	static final int FLIGHT_MAX = 30;
	/** The wait between globs (ticks). Only the awakened have it, so this is the wait as they wait it. */
	static final int WAIT = 20 * 10;
	/** Clinging: the harm every {@link #SAP_EVERY} ticks, the share of it that mends the maker, and the hunger it costs. */
	static final float SAP = 1.0F, SAP_MEND = 1.0F, SAP_HUNGER = 1.5F;
	static final int SAP_EVERY = 40;
	/** The maker may be this far from their glob before it lets go (blocks). */
	static final double LEASH = 40.0;
	/** The glob's look: a pink lump this many blocks across. */
	static final float SIZE = 0.45F;
	/** Tagged on the glob's look and body, so any left over after a restart are cleared away. */
	static final String TAG = "jaymoskingdoms_rubber_glob";
	static final int PINK = 0xF08CB8;

	/** One glob: its maker, its look, its body once it clings, where it is and who it clings to. */
	private static final class Glob {
		final UUID maker;
		final ServerLevel level;
		final Display.BlockDisplay look;
		final LivingEntity aim;
		@Nullable Interaction body;
		@Nullable LivingEntity host;
		Vec3 at;
		int ticks;

		Glob(UUID maker, ServerLevel level, Display.BlockDisplay look, LivingEntity aim, Vec3 at) {
			this.maker = maker;
			this.level = level;
			this.look = look;
			this.aim = aim;
			this.at = at;
		}
	}

	/** Maker → their glob (one at a time). */
	private static final Map<UUID, Glob> GLOBS = new HashMap<>();
	/** When each may fling another (game time). */
	private static final Map<UUID, Long> READY = new HashMap<>();

	private RubberGlob() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(RubberGlob::tick);
		// someone other than its host strikes the glob: it's knocked off
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() || !(entity instanceof Interaction) || !entity.entityTags().contains(TAG)) {
				return InteractionResult.PASS;
			}
			for (Iterator<Glob> it = GLOBS.values().iterator(); it.hasNext(); ) {
				Glob glob = it.next();
				if (glob.body == entity) {
					if (glob.host == player) {
						return InteractionResult.FAIL;
					}
					it.remove();
					knockedOff(glob, player);
					return InteractionResult.SUCCESS;
				}
			}
			return InteractionResult.PASS;
		});
		// (left over from before a restart: nothing holds them now)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && GLOBS.values().stream().noneMatch(g -> g.look == entity || g.body == entity)) {
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			GLOBS.values().forEach(RubberGlob::remove);
			GLOBS.clear();
			READY.clear();
		});
	}

	/**
	 * The heritage key, with nothing weak to swallow before them: an awakened Rubber-folk flings a glob at whoever they're
	 * looking at, within {@link #RANGE}. Returns whether the key did anything.
	 */
	static boolean fling(ServerPlayer player) {
		if (!TreeLocks.awakened(player) || !(player.level() instanceof ServerLevel level) || !player.isAlive() || player.isSpectator()) {
			return false;
		}
		LivingEntity aim = Arcana.sighted(player);
		if (aim == null || !fits(player, aim) || player.distanceTo(aim) > RANGE) {
			return false;
		}
		if (GLOBS.containsKey(player.getUUID())) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.rubber.glob_out").withStyle(ChatFormatting.GRAY));
			return true;
		}
		long now = level.getGameTime();
		Long ready = READY.get(player.getUUID());
		if (ready != null && ready > now && !player.isCreative()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.rubber.glob_wait", (ready - now + 19) / 20).withStyle(ChatFormatting.GRAY));
			return true;
		}
		READY.put(player.getUUID(), now + WAIT);
		Vec3 start = player.getEyePosition().add(player.getLookAngle().scale(0.8)).add(0.0, -0.3, 0.0);
		Display.BlockDisplay look = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		look.setBlockState(Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.PINK).defaultBlockState());
		look.setTransformation(new Transformation(new Vector3f(-SIZE / 2.0F, -SIZE / 2.0F, -SIZE / 2.0F), null, new Vector3f(SIZE), null));
		look.setPosRotInterpolationDuration(1);
		look.setPos(start.x, start.y, start.z);
		look.addTag(TAG);
		// (held before it's added, so the load check knows it)
		GLOBS.put(player.getUUID(), new Glob(player.getUUID(), level, look, aim, start));
		level.addFreshEntity(look);
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), RubberFolk.STRETCH, SoundSource.PLAYERS, 0.8F, 1.4F);
		return true;
	}

	/** What a glob may cling to: another player (not in creative), or a foe; never a villager or a kingdom's folk. */
	static boolean fits(ServerPlayer player, LivingEntity e) {
		return e != player && e.isAlive()
			&& (e instanceof ServerPlayer other && !other.isCreative() && !other.isSpectator() || HeritageHold.foe(player, e));
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Glob> it = GLOBS.values().iterator(); it.hasNext(); ) {
			Glob glob = it.next();
			ServerPlayer maker = server.getPlayerList().getPlayer(glob.maker);
			if (!step(glob, maker)) {
				remove(glob);
				it.remove();
			}
		}
	}

	/** One tick of a glob: flying at its mark, or clinging to its host. False once it's done. */
	private static boolean step(Glob glob, @Nullable ServerPlayer maker) {
		if (maker == null || !maker.isAlive() || PowersCompat.dead(maker) || maker.level() != glob.level || glob.look.isRemoved()) {
			return false;
		}
		ServerLevel level = glob.level;
		if (glob.host == null) {
			LivingEntity aim = glob.aim;
			if (++glob.ticks > FLIGHT_MAX || !aim.isAlive() || aim.isRemoved() || aim.level() != level) {
				Fx.burst(level, glob.at.x, glob.at.y, glob.at.z, PINK, 0.8F, 10, 0.2, 0.2, 0.2);
				level.playSound(null, glob.at.x, glob.at.y, glob.at.z, RubberFolk.POP, SoundSource.PLAYERS, 0.8F, 1.3F);
				return false;
			}
			Vec3 to = aim.position().add(0.0, aim.getBbHeight() * 0.6, 0.0);
			Vec3 gap = to.subtract(glob.at);
			if (gap.length() <= SPEED + aim.getBbWidth() * 0.5) {
				stick(glob, aim);
				return true;
			}
			glob.at = glob.at.add(gap.normalize().scale(SPEED));
			glob.look.setPos(glob.at.x, glob.at.y, glob.at.z);
			if (glob.ticks % 2 == 0) {
				Fx.burst(level, glob.at.x, glob.at.y, glob.at.z, PINK, 0.6F, 2, 0.05, 0.05, 0.05);
			}
			return true;
		}
		LivingEntity host = glob.host;
		if (!host.isAlive() || host.isRemoved() || host.level() != level || Downed.isDowned(host) || maker.distanceTo(host) > LEASH
			|| glob.body == null || glob.body.isRemoved()) {
			Fx.burst(level, glob.at.x, glob.at.y, glob.at.z, PINK, 0.8F, 12, 0.25, 0.25, 0.25);
			return false;
		}
		glob.ticks++;
		place(glob, host);
		if (glob.ticks % SAP_EVERY == 0) {
			host.damageCooldownTime = 0;
			if (host.hurtServer(level, level.damageSources().magic(), SAP)) {
				maker.heal(SAP * SAP_MEND);
				HeritageHold.pull(level, host, maker, Fx.mote(PINK, 0.7F), 0.5);
			}
			if (host instanceof Player p) {
				p.causeFoodExhaustion(SAP_HUNGER);
			}
			host.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SAP_EVERY + 10, 0, false, false, true));
			level.playSound(null, host.getX(), host.getY(), host.getZ(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.6F, 1.2F);
		}
		return true;
	}

	/** The glob reaches {@code host} and clings: its body (sent to everyone but the host) goes on with it. */
	private static void stick(Glob glob, LivingEntity host) {
		glob.host = host;
		glob.ticks = 0;
		Interaction body = new Interaction(EntityTypes.INTERACTION, glob.level) {
			@Override
			public boolean broadcastToPlayer(ServerPlayer player) {
				return player != host && super.broadcastToPlayer(player);
			}
		};
		body.setWidth(host.getBbWidth() + 0.4F);
		body.setHeight(host.getBbHeight() * 0.45F);
		body.setResponse(true);
		body.addTag(TAG);
		glob.body = body;
		place(glob, host);
		glob.level.addFreshEntity(body);
		glob.level.playSound(null, host.getX(), host.getY(), host.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 1.0F, 1.1F);
		Fx.burst(glob.level, glob.at.x, glob.at.y, glob.at.z, PINK, 0.8F, 10, 0.2, 0.2, 0.2);
		if (host instanceof ServerPlayer p) {
			p.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.rubber.glob_on").withStyle(ChatFormatting.LIGHT_PURPLE));
		}
	}

	/** The glob on the chest of its host, and its body round them. */
	private static void place(Glob glob, LivingEntity host) {
		Vec3 front = Vec3.directionFromRotation(0.0F, host.yBodyRot).scale(host.getBbWidth() * 0.5);
		glob.at = host.position().add(front.x, host.getBbHeight() * 0.62, front.z);
		glob.look.setPos(glob.at.x, glob.at.y, glob.at.z);
		if (glob.body != null) {
			glob.body.setPos(host.getX(), host.getY() + host.getBbHeight() * 0.4, host.getZ());
		}
	}

	/** {@code by} strikes the glob off its host. */
	private static void knockedOff(Glob glob, Player by) {
		Fx.burst(glob.level, glob.at.x, glob.at.y, glob.at.z, PINK, 0.9F, 16, 0.3, 0.3, 0.3);
		glob.level.playSound(null, glob.at.x, glob.at.y, glob.at.z, RubberFolk.POP, SoundSource.PLAYERS, 1.0F, 1.0F);
		remove(glob);
		if (glob.host instanceof ServerPlayer p) {
			p.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.rubber.glob_off", by.getDisplayName()).withStyle(ChatFormatting.GRAY));
		}
	}

	private static void remove(Glob glob) {
		glob.look.discard();
		if (glob.body != null) {
			glob.body.discard();
		}
	}
}
