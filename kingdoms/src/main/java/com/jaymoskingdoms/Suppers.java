package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.jspecify.annotations.Nullable;

/**
 * Supper after (Andy's beat sheet, 2026-12-02): a tale that ends well can end at a table. That evening the one who asked
 * comes to find you ({@link PrivateWords}) and takes you home to eat; those of the tale who lived and are about come
 * too. Everyone sits, each has a word round the table, and it closes with goodnights (and a full belly). A tale that
 * ends badly gets the opposite: next time you come near them, a cold word and a door shut in your face. A tale's ending
 * can say {@code "supper": false} to have neither.
 */
final class Suppers {
	/** Supper is from this time of day to this (ticks), on the day the tale ended (or the next, if it ended late). */
	static final long FROM = 11000, TO = 16000;
	/** How many days a door stays shut to you after a bad end; how near you must come for it. */
	static final int SHUT_DAYS = 3;
	static final double SHUT_NEAR = 5.0;
	/** Guests: how far from the home they're called in from (blocks), and how near they sit down. */
	static final double GUESTS_FROM = 48.0, GUEST_SITS = 4.0;
	/** The table: ticks between words, and the hearts each at the table gains with you; how long the full belly lasts (ticks). */
	static final int WORD_TICKS = 70, HEARTS = 4, FED_TICKS = 20 * 120;

	/** A supper (or a shut door) owed: whose, which day, which tale, who else of it, and whether it's the door. */
	record Owed(UUID giver, long day, String title, List<UUID> guests, boolean shut) {
		static final Codec<Owed> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.STRING_CODEC.fieldOf("giver").forGetter(Owed::giver),
				Codec.LONG.fieldOf("day").forGetter(Owed::day),
				Codec.STRING.optionalFieldOf("title", "").forGetter(Owed::title),
				UUIDUtil.STRING_CODEC.listOf().optionalFieldOf("guests", List.of()).forGetter(Owed::guests),
				Codec.BOOL.optionalFieldOf("shut", false).forGetter(Owed::shut))
			.apply(i, Owed::new));
	}

	/** On a player: the supper (or shut door) owed them. Saved. */
	static final AttachmentType<Owed> OWED = AttachmentRegistry.create(JaymosKingdoms.id("supper_owed"), builder -> builder.persistent(Owed.CODEC));

	/** A supper being eaten: the player, the host, who's at the table, how far through. */
	private static final class Table {
		final ServerPlayer player;
		final Mob host;
		final List<Mob> guests;
		final String title;
		int word;
		long next;

		Table(ServerPlayer player, Mob host, List<Mob> guests, String title, long now) {
			this.player = player;
			this.host = host;
			this.guests = guests;
			this.title = title;
			this.next = now + 40;
		}
	}

	private static final Map<UUID, Table> TABLES = new HashMap<>();

	private Suppers() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("supper attachment: {}", OWED);
		ServerTickEvents.END_SERVER_TICK.register(Suppers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TABLES.clear());
	}

	/** {@code player}'s tale for {@code giver} ended ({@code failed} or well): a supper, or a shut door, is owed. */
	static void ended(ServerLevel level, ServerPlayer player, @Nullable LivingEntity giver, String title, boolean failed, List<UUID> guests) {
		if (!(giver instanceof Villager v) || v.isBaby() || McaCompat.home(v).isEmpty()) {
			return;
		}
		long today = Tales.day(level);
		long time = Royals.timeOfDay(level);
		player.setAttached(OWED, new Owed(giver.getUUID(), failed ? today : time >= TO ? today + 1 : today, title,
			guests.stream().filter(g -> !g.equals(giver.getUUID())).toList(), failed));
	}

	/** {@code mob} has a supper for {@code player} tonight (they come to fetch them: {@link PrivateWords}). */
	static boolean hosts(ServerLevel level, ServerPlayer player, Mob mob) {
		Owed o = player.getAttached(OWED);
		long time = Royals.timeOfDay(level);
		return o != null && !o.shut() && o.giver().equals(mob.getUUID()) && Tales.day(level) == o.day() && time >= FROM && time < TO;
	}

	/** Whether {@code player} has a supper owed tonight at all. */
	static boolean tonight(ServerLevel level, ServerPlayer player) {
		Owed o = player.getAttached(OWED);
		return o != null && !o.shut() && Tales.day(level) == o.day();
	}

	/** {@code mob}'s home, for a supper (however many are in). */
	static @Nullable BlockPos home(ServerLevel level, Mob mob) {
		if (!(mob instanceof Villager v)) {
			return null;
		}
		GlobalPos home = McaCompat.home(v).orElse(null);
		return home == null || home.dimension() != level.dimension() || !level.isLoaded(home.pos()) ? null : home.pos();
	}

	/** Host and player are home: the guests are called in, everyone sits, and the words go round. */
	static void sit(ServerLevel level, ServerPlayer player, Mob host) {
		Owed o = player.getAttached(OWED);
		player.removeAttached(OWED);
		List<Mob> guests = new ArrayList<>();
		if (o != null) {
			for (UUID id : o.guests()) {
				Entity e = level.getEntity(id);
				if (e instanceof Mob m && m.isAlive() && m.distanceTo(host) <= GUESTS_FROM && !PrivateWords.taken(m)) {
					guests.add(m);
				}
			}
		}
		// (the household too: whoever lives there and is in)
		for (Villager v : level.getEntitiesOfClass(Villager.class, host.getBoundingBox().inflate(8.0), v -> v != host && !guests.contains(v))) {
			guests.add(v);
		}
		for (Mob g : guests) {
			come(g, host.blockPosition());
		}
		GroundSeats.sitDown(host, player.position());
		level.playSound(null, host.blockPosition(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.6F, 1.0F);
		TABLES.put(player.getUUID(), new Table(player, host, guests, o == null ? "" : o.title(), level.getGameTime()));
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (!TABLES.isEmpty()) {
			TABLES.values().removeIf(t -> !table(level, t, now));
		}
		if (now % 20 == 0) {
			for (ServerPlayer player : level.players()) {
				shutDoor(level, player);
			}
		}
	}

	/** One tick of a supper; false when it's over. */
	private static boolean table(ServerLevel level, Table t, long now) {
		ServerPlayer player = t.player;
		if (!player.isAlive() || player.isRemoved() || !t.host.isAlive() || player.distanceTo(t.host) > 10.0) {
			rise(t);
			return false;
		}
		for (Mob g : t.guests) {
			if (g.isAlive() && !GroundSeats.sitting(g)) {
				if (g.distanceTo(t.host) <= GUEST_SITS) {
					GroundSeats.sitDown(g, t.host.position());
				} else if (now % 20 == 0) {
					come(g, t.host.blockPosition());
				}
			}
		}
		if (now < t.next) {
			return true;
		}
		t.next = now + WORD_TICKS;
		// the host's toast, a word from each guest (three at most), the host's goodnight
		List<Mob> speakers = new ArrayList<>();
		speakers.add(t.host);
		for (Mob g : t.guests) {
			if (g.isAlive() && speakers.size() < 4) {
				speakers.add(g);
			}
		}
		Component title = Component.literal(t.title);
		if (t.word == 0) {
			Speech.tell(level, t.host, player, Component.translatable("supper.jaymoskingdoms.toast." + level.getRandom().nextInt(3), title), Speech.GOLD);
		} else if (t.word < speakers.size()) {
			Mob g = speakers.get(t.word);
			Speech.tell(level, g, player, Component.translatable("supper.jaymoskingdoms.guest." + level.getRandom().nextInt(6), title), Speech.WHITE);
		} else {
			Speech.tell(level, t.host, player, Component.translatable("supper.jaymoskingdoms.goodnight." + level.getRandom().nextInt(3)), Speech.GOLD);
			for (Mob m : speakers) {
				McaCompat.hearts(m, player, HEARTS);
			}
			player.addEffect(new MobEffectInstance(MobEffects.SATURATION, 20, 0, false, false));
			player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, FED_TICKS / 4, 0, false, false));
			level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.5F, 1.0F);
			rise(t);
			return false;
		}
		t.word++;
		return true;
	}

	private static void rise(Table t) {
		GroundSeats.standUp(t.host);
		for (Mob g : t.guests) {
			if (GroundSeats.sitting(g)) {
				GroundSeats.standUp(g);
			}
		}
	}

	/** After a bad end: the next time {@code player} comes near the one who asked, a cold word and a door shut. */
	private static void shutDoor(ServerLevel level, ServerPlayer player) {
		Owed o = player.getAttached(OWED);
		if (o == null) {
			return;
		}
		long today = Tales.day(level);
		if (!o.shut() && today > o.day() || o.shut() && today > o.day() + SHUT_DAYS) {
			player.removeAttached(OWED);
			return;
		}
		if (!o.shut() || !(level.getEntity(o.giver()) instanceof Mob giver) || giver.distanceTo(player) > SHUT_NEAR || !giver.hasLineOfSight(player)) {
			return;
		}
		player.removeAttached(OWED);
		Speech.tell(level, giver, player, Component.translatable("supper.jaymoskingdoms.shut." + level.getRandom().nextInt(3), Component.literal(o.title())), Speech.RED);
		// (turned away from you, and the nearest door shut)
		giver.getLookControl().setLookAt(giver.getX() - (player.getX() - giver.getX()), giver.getEyeY(), giver.getZ() - (player.getZ() - giver.getZ()));
		BlockPos c = giver.blockPosition();
		for (BlockPos p : BlockPos.betweenClosed(c.offset(-3, -1, -3), c.offset(3, 1, 3))) {
			BlockState s = level.getBlockState(p);
			if (s.getBlock() instanceof DoorBlock door && s.getValue(DoorBlock.OPEN) && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
				door.setOpen(giver, level, s, p.immutable(), false);
				level.playSound(null, p, SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.8F);
				break;
			}
		}
	}

	private static void come(Mob m, BlockPos to) {
		if (m instanceof Villager v) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, 0.6F, 2));
		} else {
			m.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.9);
		}
	}
}
