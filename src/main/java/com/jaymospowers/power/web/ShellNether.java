package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.AbyssGuest;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The black gets into the Nether (Andy's pick, 2026-12-30): from the third night the sky's shut, once a day, it comes up round somebody
 * who's in the Nether and takes whatever stands near them ({@link Taken}). The Master of the Abyss walks out of the smoke with an offer: a
 * truce till it's burned out of his country. Taken, nothing that lives there goes for you while it lasts, and his fire comes down on
 * the taken with yours. When the last of them is out of it he pays you, and keeps a jar of it: his guards wear it in his own fight from
 * then on ({@link #jarred}). It all lets go if the sky breaks.
 */
public final class ShellNether {
	// ---- tuning ----
	/** From which night, how often it's looked for (ticks), how many it takes, and from how near (blocks). */
	private static final int FROM = 2, LOOKS = 100, LEAST = 5, MOST = 9;
	private static final double NEAR = 32.0;
	/** He comes this long after it does, his offer stands this long, and it's over this long after it began whatever happens (ticks). */
	private static final int COMES = 120, STANDS = 900, LASTS = 7200, LEAVES = 140;
	/** How often his fire comes down, how far he reaches, and how far off you may get before he's beside you again (blocks). */
	private static final int BURNS = 50;
	private static final double REACH = 28.0, STAYS = 20.0, SPARED = 40.0;
	private static final int BLACK = 0x16121C;
	private static final int SCRAPS = 3;
	private static final String BROUGHT = "jaymospowers.shell_nether";

	/** On the Overworld: the last day it came up in the Nether; and that he has his jar. On a mob: it wears what was in it. */
	private static final AttachmentType<Long> LAST = AttachmentRegistry.create(JaymosPowers.id("shell_nether_last"), b -> b.persistent(Codec.LONG));
	private static final AttachmentType<Boolean> JAR = AttachmentRegistry.create(JaymosPowers.id("shell_nether_jar"), b -> b.persistent(Codec.BOOL));
	static final AttachmentType<Boolean> JARRED = AttachmentRegistry.create(JaymosPowers.id("shell_nether_jarred"), b -> b.persistent(Codec.BOOL));

	private enum Word {
		NONE, ASKED, YES, NO
	}

	private static final class Out {
		final ServerLevel level;
		final ServerPlayer who;
		final List<Mob> held = new ArrayList<>();
		@Nullable Mob lord;
		Word word = Word.NONE;
		int ticks, asked, over;

		Out(ServerLevel level, ServerPlayer who) {
			this.level = level;
			this.who = who;
		}
	}

	private static @Nullable Out now;
	private static final Set<Mob> OURS = Collections.newSetFromMap(new WeakHashMap<>());

	private ShellNether() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && mob.entityTags().contains(BROUGHT) && !OURS.contains(mob)) {
				// (left when the server stopped)
				mob.discard();
			}
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer by && now != null && now.lord == entity && now.word == Word.ASKED) {
				asks(now, by);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(ShellNether::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			now = null;
			OURS.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (now != null) {
			run(server, now);
			return;
		}
		if (server.getTickCount() % LOOKS != 0 || !BlackShell.here(server) || ShellNights.nights(server) < FROM) {
			return;
		}
		ServerLevel home = server.overworld(), nether = Stacked.level(server, Level.NETHER);
		long day = Math.floorDiv(home.getOverworldClockTime(), 24_000L);
		if (nether == null || home.getAttachedOrElse(LAST, -1L) == day) {
			return;
		}
		for (ServerPlayer player : Stacked.players(server, Level.NETHER)) {
			if (player.isAlive() && !player.isCreative() && !player.isSpectator() && starts(nether, player)) {
				home.setAttached(LAST, day);
				return;
			}
		}
	}

	/** It comes up round {@code who}, in the Nether at {@code level}. False if there's nothing there for it to take. */
	static boolean starts(ServerLevel level, ServerPlayer who) {
		if (now != null) {
			return false;
		}
		Out out = new Out(level, who);
		int many = Math.min(MOST, LEAST + ShellNights.nights(level.getServer()) / 2);
		List<Mob> near = new ArrayList<>(level.getEntitiesOfClass(Mob.class, AABB.ofSize(who.position(), NEAR * 2.0, 24.0, NEAR * 2.0), ShellNether::catches));
		Collections.shuffle(near, new Random(level.getRandom().nextLong()));
		for (Mob mob : near) {
			if (out.held.size() < many) {
				out.held.add(mob);
			}
		}
		for (int i = 0; i < many * 3 && out.held.size() < LEAST; i++) {
			Vec3 at = floor(level, who.position(), 9.0, 20.0);
			Mob mob = at == null ? null : i % 2 == 0 ? EntityTypes.WITHER_SKELETON.create(level, EntitySpawnReason.EVENT) : EntityTypes.PIGLIN_BRUTE.create(level, EntitySpawnReason.EVENT);
			if (mob != null) {
				mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(i % 2 == 0 ? Items.STONE_SWORD : Items.GOLDEN_AXE));
				if (adds(level, mob, at)) {
					out.held.add(mob);
				}
			}
		}
		if (out.held.isEmpty()) {
			return false;
		}
		for (Mob mob : out.held) {
			Taken.take(level, mob, Taken.HOME);
			MagicFx.pool(level, mob.position().add(0.0, 0.05, 0.0), 2.6F, BLACK, 60);
		}
		level.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 2.0F, 0.7F);
		now = out;
		return true;
	}

	private static boolean adds(ServerLevel level, Mob mob, Vec3 at) {
		mob.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		mob.addTag(BROUGHT);
		mob.setPersistenceRequired();
		OURS.add(mob);
		return level.addFreshEntity(mob);
	}

	/** What it can take there: anything that walks upright in the Nether, and the people of its villages. */
	private static boolean catches(Mob mob) {
		return mob.isAlive() && !mob.isNoAi() && !WebInhabit.isHost(mob) && !Taken.is(mob) && !mob.isPassenger() && !AbyssGuest.is(mob)
			&& (mob instanceof AbstractPiglin || mob instanceof AbstractSkeleton || mob instanceof Zombie);
	}

	/** Somewhere to stand {@code from} to {@code to} blocks from {@code at}, under whatever roof there is; null if there's nowhere. */
	private static @Nullable Vec3 floor(ServerLevel level, Vec3 at, double from, double to) {
		for (int i = 0; i < 12; i++) {
			double turn = level.getRandom().nextDouble() * Math.PI * 2.0, away = from + level.getRandom().nextDouble() * (to - from);
			BlockPos.MutableBlockPos pos = BlockPos.containing(at.x + Math.cos(turn) * away, at.y + 6.0, at.z + Math.sin(turn) * away).mutable();
			if (!level.isPositionEntityTicking(pos)) {
				continue;
			}
			for (int down = 0; down < 14; down++, pos.move(Direction.DOWN)) {
				if (level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir() && level.getBlockState(pos.above(2)).isAir()
					&& level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
					return Vec3.atBottomCenterOf(pos);
				}
			}
		}
		return null;
	}

	private static void run(MinecraftServer server, Out out) {
		out.ticks++;
		boolean gone = out.who.isRemoved() || !Stacked.players(server, Level.NETHER).contains(out.who);
		if (gone || !BlackShell.here(server) || out.ticks > LASTS) {
			ends(out);
			return;
		}
		if (out.over > 0) {
			if (++out.over > LEAVES) {
				ends(out);
			}
			return;
		}
		out.held.removeIf(mob -> !mob.isAlive() || mob.isRemoved() || !Taken.is(mob));
		if (out.lord == null && out.ticks >= COMES && out.word == Word.NONE) {
			comes(out);
		}
		if (out.word == Word.ASKED && ++out.asked > STANDS) {
			refused(out);
		}
		if (out.word == Word.YES) {
			truce(out);
		}
		if (out.held.isEmpty()) {
			burnedOut(out);
		}
	}

	private static void comes(Out out) {
		Vec3 at = floor(out.level, out.who.position(), 3.0, 6.0);
		Mob lord = at == null || !out.who.isAlive() ? null : AbyssGuest.make(out.level);
		if (lord == null) {
			return;
		}
		if (!adds(out.level, lord, at)) {
			return;
		}
		out.lord = lord;
		out.word = Word.ASKED;
		AbyssGuest.smoke(out.level, at);
		AbyssGuest.faces(lord, out.who.position());
		AbyssGuest.says(lord, "comes." + out.level.getRandom().nextInt(2));
		asks(out, out.who);
	}

	private static void asks(Out out, ServerPlayer player) {
		Mob lord = out.lord;
		if (lord != null) {
			AbyssGuest.asks(player, lord, () -> {
				if (now == out && out.word == Word.ASKED) {
					out.word = Word.YES;
					AbyssGuest.says(lord, "agreed");
				}
			}, () -> {
				if (now == out && out.word == Word.ASKED) {
					refused(out);
				}
			});
		}
	}

	private static void refused(Out out) {
		out.word = Word.NO;
		if (out.lord != null) {
			AbyssGuest.says(out.lord, "refused");
			AbyssGuest.smoke(out.level, out.lord.position());
			out.lord.discard();
			out.lord = null;
		}
	}

	/** The truce: his own leave you be, he keeps near you, and his fire finds the taken. */
	private static void truce(Out out) {
		ServerLevel level = out.level;
		if (out.ticks % 10 == 0) {
			for (Mob mob : level.getEntitiesOfClass(Mob.class, out.who.getBoundingBox().inflate(SPARED), mob -> mob.getTarget() == out.who && !Taken.is(mob) && !WebInhabit.isHost(mob))) {
				mob.setTarget(null);
			}
		}
		Mob lord = out.lord;
		if (lord == null || lord.isRemoved()) {
			return;
		}
		if (out.ticks % 20 == 0 && out.who.isAlive() && lord.distanceTo(out.who) > STAYS) {
			Vec3 at = floor(level, out.who.position(), 3.0, 7.0);
			if (at != null) {
				AbyssGuest.smoke(level, lord.position());
				lord.teleportTo(at.x, at.y, at.z);
				AbyssGuest.smoke(level, at);
			}
		}
		if (out.ticks % BURNS == 0) {
			Mob best = null;
			for (Mob mob : out.held) {
				if (mob.distanceTo(lord) < REACH && (best == null || mob.distanceToSqr(lord) < best.distanceToSqr(lord))) {
					best = mob;
				}
			}
			if (best != null) {
				AbyssGuest.burns(level, lord, best);
			}
		}
	}

	/** The last of it is out of them. */
	private static void burnedOut(Out out) {
		out.over = 1;
		Mob lord = out.lord;
		if (lord == null || out.word != Word.YES) {
			refused(out);
			return;
		}
		lord.setItemSlot(EquipmentSlot.MAINHAND, WebSymbioteJar.jar(WebSymbioteStrain.BLACK.id(), 0, 0, ""));
		lord.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		AbyssGuest.faces(lord, out.who.position());
		AbyssGuest.says(lord, "keeps");
		out.level.getServer().overworld().setAttached(JAR, true);
		out.level.playSound(null, lord.getX(), lord.getY(), lord.getZ(), SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 1.4F, 0.6F);
		if (out.who.isAlive()) {
			out.who.spawnAtLocation(out.level, new ItemStack(Items.NETHERITE_SCRAP, SCRAPS));
		}
	}

	/** It's over, however it went: whoever's still in it is let go, and what it brought up goes. */
	private static void ends(Out out) {
		now = null;
		if (out.lord != null && !out.lord.isRemoved()) {
			AbyssGuest.smoke(out.level, out.lord.position());
			out.lord.discard();
		}
		for (Mob mob : out.held) {
			if (mob.isAlive() && !mob.isRemoved() && Taken.is(mob)) {
				Taken.free(out.level, mob, null);
			}
		}
		for (Mob mob : new ArrayList<>(OURS)) {
			if (!mob.isRemoved() && mob.entityTags().contains(BROUGHT)) {
				MagicFx.pool(out.level, mob.position().add(0.0, 0.05, 0.0), 2.0F, BLACK, 40);
				mob.discard();
			}
		}
		OURS.clear();
	}

	/** He opens his jar over one of his guards, in his own fight, once he has it. */
	public static void jarred(ServerLevel level, Mob guard) {
		if (level.getServer().overworld().getAttachedOrElse(JAR, false)) {
			pours(level, guard);
		}
	}

	/** Out of the jar and over {@code mob}: it doesn't waste them, and none of it gets away when they fall. */
	static void pours(ServerLevel level, Mob mob) {
		mob.setAttached(JARRED, true);
		WebInhabit.inhabit(level, mob, WebSymbioteStrain.BLACK);
	}
}
