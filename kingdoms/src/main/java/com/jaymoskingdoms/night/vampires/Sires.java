package com.jaymoskingdoms.night.vampires;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Temperaments;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Your sire. Andy (2026-12-02): "this vampire turned me, then seemed to forget about it?", and then: "they should interact
 * based on temperament, some find it interesting to see you grow, others want someone to fight when you get stronger, another
 * might be sorry, and they can all either grant you powers they learned or you can take more by killing them".
 * <p>A player bitten by a vampire villager (or folk) keeps who bit them ({@link #SIRE}); once they have turned, that vampire
 * knows them for its own get. How it takes them is its temperament's ({@link Temperaments}), one of three {@link Way}s:
 * <ul>
 * <li><b>Curious</b> (cheerful, dutiful, greedy, suspicious, or none): it wants to see what you become.</li>
 * <li><b>Rival</b> (brave, proud, hotheaded, spiteful): it made you to have someone worth fighting.</li>
 * <li><b>Sorry</b> (kindhearted, devout, gloomy, timid): it regrets what it did to you.</li>
 * </ul>
 * The first night it's within {@link #FEEL} of its get after the turning, it comes to them, has a word for them, and gives
 * them one of the gifts it knows ({@link #KNOWS}: the night's shapes every vampire villager has, {@link NpcVampires}), free of
 * the Blood page's points ({@link BloodPage#grant}). Each time the get's blood comes of a new age (fledgling, grown, old), the
 * next meeting brings another: the curious and the sorry give it; a rival calls them out first ({@link #DUEL_TICKS}), and
 * gives it only once brought down by them. Otherwise, met by night within {@link #GREET} blocks, it has a word once a night.
 * <p>Killed by its get, everything it knew is theirs ({@link #slain}), and its blood counts toward their age as a great
 * one's ({@link BloodPage#slewSire}). Killed by anyone else, the get feels it. A cure ends the tie. Only the get hears it
 * ({@link Speech#tell}). A vampire never hunts a vampire ({@link Vampires#mortal}), so a get is safe from its sire but for a
 * rival's call.
 */
public final class Sires {
	/** How far (blocks) a sire feels its get and comes to them, how near it stops, and how near a meeting later is greeted. */
	static final double FEEL = 150.0, CLOSE = 3.0, GREET = 8.0;
	/** The sire's walk to its get. */
	static final float WALK = 0.7F;
	/** How often (ticks) gets are looked after; how many lines each word has. */
	static final int EVERY = 20, LINES = 3;
	/** How long a rival's call lasts before it gives up for the night (ticks), and how far it follows (blocks). */
	static final int DUEL_TICKS = 20 * 120;
	static final double DUEL_RANGE = 48.0;
	/** What a vampire villager knows, and can give: the night's shapes they all have. */
	static final List<BloodPage.Gift> KNOWS = List.of(BloodPage.Gift.BAT, BloodPage.Gift.MIST, BloodPage.Gift.STARE, BloodPage.Gift.GAZE,
		BloodPage.Gift.COLONY);

	/** How a sire takes the one it turned. */
	enum Way {
		CURIOUS, RIVAL, SORRY;

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}

		static Way of(Entity sire) {
			Temperaments.Temperament t = Temperaments.of(sire);
			if (t == null) {
				return CURIOUS;
			}
			return switch (t) {
				case BRAVE, PROUD, HOTHEADED, SPITEFUL -> RIVAL;
				case KINDHEARTED, DEVOUT, GLOOMY, TIMID -> SORRY;
				default -> CURIOUS;
			};
		}
	}

	/**
	 * A get's tie: its sire's UUID and name, whether it has come to them since the turning, the last night it spoke to them,
	 * and the blood age (-1 none yet) its last gift was for.
	 */
	record Sire(String id, String name, boolean met, long spoke, int gaveAge) {
		static final Codec<Sire> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("id").forGetter(Sire::id),
			Codec.STRING.fieldOf("name").forGetter(Sire::name),
			Codec.BOOL.fieldOf("met").forGetter(Sire::met),
			Codec.LONG.fieldOf("spoke").forGetter(Sire::spoke),
			Codec.INT.optionalFieldOf("gave_age", -1).forGetter(Sire::gaveAge)).apply(i, Sire::new));

		Sire spokeOn(long night) {
			return new Sire(id, name, true, night, gaveAge);
		}

		Sire gave(long night, int age) {
			return new Sire(id, name, true, night, age);
		}
	}

	/** On a player a vampire villager bit (turned or not yet): their sire. Kept, through death too. */
	public static final AttachmentType<Sire> SIRE = AttachmentRegistry.create(JaymosKingdoms.id("vampire_sire"),
		b -> b.persistent(Sire.CODEC).copyOnDeath());

	/** A rival's call under way: get UUID → the sire's and until when. */
	private record Duel(PathfinderMob sire, long until) {
	}

	private static final Map<UUID, Duel> DUELS = new HashMap<>();

	private Sires() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Sires::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> DUELS.clear());
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!(entity instanceof PathfinderMob dead) || !Vampires.isVampire(dead) || entity.level().getServer() == null) {
				return;
			}
			for (ServerPlayer p : entity.level().getServer().getPlayerList().getPlayers()) {
				Sire s = p.getAttached(SIRE);
				if (s == null || !s.id().equals(dead.getUUID().toString())) {
					continue;
				}
				p.removeAttached(SIRE);
				DUELS.remove(p.getUUID());
				if (!Vampires.isVampire(p)) {
					continue;
				}
				if (source.getEntity() == p) {
					slain(p, dead);
				} else {
					// felt, as a fledgling's death is felt by its player sire
					p.level().playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0F, 0.4F);
					p.level().sendParticles(Fx.wisp(0x5A0A0A, 1.0F), p.getX(), p.getY(0.6), p.getZ(), 10, 0.3, 0.4, 0.3, 0.02);
				}
			}
		});
	}

	/** {@code vampire} has bitten {@code prey}, who will turn: it's their sire (the last bite before the turning counts). */
	static void bit(PathfinderMob vampire, ServerPlayer prey) {
		if (Vampires.isVampire(prey) || !prey.hasAttached(Vampires.BITTEN)) {
			return;
		}
		prey.setAttached(SIRE, new Sire(vampire.getUUID().toString(), vampire.getName().getString(), false, Long.MIN_VALUE, -1));
	}

	/** The get slew its sire: everything it knew is theirs, and its blood ages theirs. */
	private static void slain(ServerPlayer get, PathfinderMob sire) {
		int took = 0;
		for (BloodPage.Gift g : KNOWS) {
			if (BloodPage.grant(get, g)) {
				took++;
			}
		}
		BloodPage.slewSire(get, sire);
		ServerLevel level = get.level();
		level.playSound(null, get.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2F, 0.7F);
		level.sendParticles(PowersCompat.blood(0x8A0303, 1.2F), sire.getX(), sire.getY(0.6), sire.getZ(), 24, 0.4, 0.5, 0.4, 0.05);
		if (took > 0) {
			get.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.sire.taken", took).withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
		}
	}

	/** One gift from {@code sire} to its get, one they don't know yet; false if there's none left to give. */
	private static boolean give(ServerLevel level, ServerPlayer get) {
		List<BloodPage.Gift> left = new ArrayList<>();
		BloodPage.Blood b = BloodPage.of(get);
		if (b == null) {
			return false;
		}
		for (BloodPage.Gift g : KNOWS) {
			if (!b.knows(g)) {
				left.add(g);
			}
		}
		if (left.isEmpty() || !BloodPage.grant(get, left.get(level.getRandom().nextInt(left.size())))) {
			return false;
		}
		get.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.sire.given").withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
		level.sendParticles(PowersCompat.blood(0x8A0303, 0.8F), get.getX(), get.getY(0.6), get.getZ(), 10, 0.3, 0.4, 0.3, 0.0);
		return true;
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % EVERY != 7) {
			return;
		}
		long clock = server.overworld().getOverworldClockTime();
		boolean night = Vampires.night(clock);
		long nightNo = Vampires.nightIndex(clock);
		for (ServerPlayer get : server.getPlayerList().getPlayers()) {
			Sire s = get.getAttached(SIRE);
			if (s == null) {
				DUELS.remove(get.getUUID());
				continue;
			}
			if (!Vampires.isVampire(get)) {
				if (!get.hasAttached(Vampires.BITTEN)) {
					// cured, or the bite was lifted: no one's get
					get.removeAttached(SIRE);
				}
				continue;
			}
			Duel duel = DUELS.get(get.getUUID());
			if (duel != null) {
				duel(server, get, s, duel, now, nightNo);
				continue;
			}
			if (!night || !get.isAlive() || get.isSpectator()) {
				continue;
			}
			ServerLevel level = get.level();
			PathfinderMob sire = find(level, s);
			if (sire == null) {
				continue;
			}
			Way way = Way.of(sire);
			double d = sire.distanceTo(get);
			BloodPage.Blood blood = BloodPage.of(get);
			int age = blood == null ? 0 : blood.age();
			if (!s.met()) {
				if (d > FEEL) {
					continue;
				}
				if (d > CLOSE + 1.0) {
					// it comes to them, unless it's busy with a fight
					if (sire.getTarget() == null && sire instanceof Villager v) {
						BehaviorUtils.setWalkAndLookTargetMemories(v, get.blockPosition(), WALK, (int)CLOSE);
					}
					continue;
				}
				speak(level, sire, get, way, "met");
				give(level, get);
				get.setAttached(SIRE, s.gave(nightNo, age));
				continue;
			}
			if (d > GREET || !sire.hasLineOfSight(get) || sire.getTarget() != null) {
				continue;
			}
			if (age > s.gaveAge()) {
				// come of a new age since its last gift
				if (way == Way.RIVAL) {
					speak(level, sire, get, way, "call");
					DUELS.put(get.getUUID(), new Duel(sire, now + DUEL_TICKS));
					get.setAttached(SIRE, s.spokeOn(nightNo));
				} else {
					speak(level, sire, get, way, "grown");
					give(level, get);
					get.setAttached(SIRE, s.gave(nightNo, age));
				}
				continue;
			}
			if (s.spoke() != nightNo) {
				speak(level, sire, get, way, "known");
				get.setAttached(SIRE, s.spokeOn(nightNo));
			}
		}
	}

	/** A rival's call under way: it goes for its get till one of them is down, or it gives it up. */
	private static void duel(MinecraftServer server, ServerPlayer get, Sire s, Duel duel, long now, long nightNo) {
		PathfinderMob sire = duel.sire();
		ServerLevel level = get.level();
		boolean over = now >= duel.until() || !sire.isAlive() || sire.isRemoved() || sire.level() != level || !get.isAlive()
			|| sire.distanceTo(get) > DUEL_RANGE;
		if (!over && Downed.isDowned(sire)) {
			// brought down by its get: it gives what it owes, and gets up again in its own time
			DUELS.remove(get.getUUID());
			calm(sire);
			speak(level, sire, get, Way.RIVAL, "beaten");
			BloodPage.Blood blood = BloodPage.of(get);
			give(level, get);
			get.setAttached(SIRE, s.gave(nightNo, blood == null ? 0 : blood.age()));
			return;
		}
		if (!over && Downed.isDowned(get)) {
			// not yet: it lets them be, and calls again another night
			DUELS.remove(get.getUUID());
			calm(sire);
			speak(level, sire, get, Way.RIVAL, "won");
			return;
		}
		if (over) {
			DUELS.remove(get.getUUID());
			if (sire.isAlive()) {
				calm(sire);
			}
			return;
		}
		sire.setTarget(get);
		if (sire.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
			sire.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, get);
		}
	}

	private static void calm(PathfinderMob sire) {
		sire.setTarget(null);
		if (sire.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
			sire.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
		}
	}

	private static @Nullable PathfinderMob find(ServerLevel level, Sire s) {
		Entity found;
		try {
			found = level.getEntity(UUID.fromString(s.id()));
		} catch (IllegalArgumentException e) {
			return null;
		}
		return found instanceof PathfinderMob sire && sire.isAlive() && Vampires.isVampire(sire) ? sire : null;
	}

	private static void speak(ServerLevel level, PathfinderMob sire, ServerPlayer get, Way way, String what) {
		sire.getLookControl().setLookAt(get, 30.0F, 30.0F);
		Speech.tell(level, sire, get, Component.translatable("speech.jaymoskingdoms.sire." + way.key() + "." + what + "." + level.getRandom().nextInt(LINES)),
			Speech.RED);
		get.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.Holder.direct(SoundEvents.WARDEN_HEARTBEAT),
			SoundSource.HOSTILE, sire.getX(), sire.getY(), sire.getZ(), 0.8F, 0.5F, level.getRandom().nextLong()));
	}
}
