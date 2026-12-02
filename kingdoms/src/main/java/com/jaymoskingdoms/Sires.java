package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * Your sire. Andy (2026-12-02): "this vampire turned me, then seemed to forget about it?" A player bitten by a vampire villager
 * (or folk) keeps who bit them ({@link #SIRE}); once they have turned, that vampire knows them for its own get, the way a
 * player's bitten villagers are theirs ({@link Fledglings}):
 * <ul>
 * <li>the first night it's within {@link #FEEL} of its get after the turning, it comes to them, and has a word for them when
 * it's there ({@code speech.jaymoskingdoms.sire.met.*}), with the cold beat of kin ({@link Kinship}'s);</li>
 * <li>after that, met again by night within {@link #GREET} blocks, it has a word for them once a night
 * ({@code speech.jaymoskingdoms.sire.known.*});</li>
 * <li>its death is felt, as a fledgling's is felt by its player sire, and the tie is gone; so is it if the get is cured.</li>
 * </ul>
 * Only the get hears it ({@link Speech#tell}). A vampire never hunts a vampire (only {@link Vampires#mortal} players), so its
 * get is safe from it already.
 */
public final class Sires {
	/** How far (blocks) a sire feels its get and comes to them, how near it stops, and how near a meeting later is greeted. */
	static final double FEEL = 150.0, CLOSE = 3.0, GREET = 8.0;
	/** The sire's walk to its get. */
	static final float WALK = 0.7F;
	/** How often (ticks) gets are looked after; how many lines each word has. */
	static final int EVERY = 20, MET_LINES = 4, KNOWN_LINES = 4;

	/** A get's tie: its sire's UUID and name, whether it has come to them since the turning, and the last night it spoke to them. */
	record Sire(String id, String name, boolean met, long spoke) {
		static final Codec<Sire> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("id").forGetter(Sire::id),
			Codec.STRING.fieldOf("name").forGetter(Sire::name),
			Codec.BOOL.fieldOf("met").forGetter(Sire::met),
			Codec.LONG.fieldOf("spoke").forGetter(Sire::spoke)).apply(i, Sire::new));
	}

	/** On a player a vampire villager bit (turned or not yet): their sire. Kept, through death too. */
	static final AttachmentType<Sire> SIRE = AttachmentRegistry.create(JaymosKingdoms.id("vampire_sire"),
		b -> b.persistent(Sire.CODEC).copyOnDeath());

	private Sires() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Sires::tick);
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof PathfinderMob && Vampires.isVampire(entity) && entity.level().getServer() != null) {
				for (ServerPlayer p : entity.level().getServer().getPlayerList().getPlayers()) {
					Sire s = p.getAttached(SIRE);
					if (s != null && s.id().equals(entity.getUUID().toString())) {
						p.removeAttached(SIRE);
						if (Vampires.isVampire(p)) {
							p.level().playSound(null, p.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0F, 0.4F);
							p.level().sendParticles(Fx.wisp(0x5A0A0A, 1.0F), p.getX(), p.getY(0.6), p.getZ(), 10, 0.3, 0.4, 0.3, 0.02);
						}
					}
				}
			}
		});
	}

	/** {@code vampire} has bitten {@code prey}, who will turn: it's their sire (the last bite before the turning counts). */
	static void bit(PathfinderMob vampire, ServerPlayer prey) {
		if (Vampires.isVampire(prey) || !prey.hasAttached(Vampires.BITTEN)) {
			return;
		}
		prey.setAttached(SIRE, new Sire(vampire.getUUID().toString(), vampire.getName().getString(), false, Long.MIN_VALUE));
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
				continue;
			}
			if (!Vampires.isVampire(get)) {
				if (!get.hasAttached(Vampires.BITTEN)) {
					// cured, or the bite was lifted: no one's get
					get.removeAttached(SIRE);
				}
				continue;
			}
			if (!night || !get.isAlive() || get.isSpectator()) {
				continue;
			}
			ServerLevel level = get.level();
			Entity found;
			try {
				found = level.getEntity(UUID.fromString(s.id()));
			} catch (IllegalArgumentException e) {
				get.removeAttached(SIRE);
				continue;
			}
			if (!(found instanceof PathfinderMob sire) || !sire.isAlive() || !Vampires.isVampire(sire)) {
				continue;
			}
			double d = sire.distanceTo(get);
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
				speak(level, sire, get, "met", MET_LINES);
				get.setAttached(SIRE, new Sire(s.id(), sire.getName().getString(), true, nightNo));
				continue;
			}
			if (s.spoke() != nightNo && d <= GREET && sire.hasLineOfSight(get) && sire.getTarget() == null) {
				speak(level, sire, get, "known", KNOWN_LINES);
				get.setAttached(SIRE, new Sire(s.id(), sire.getName().getString(), true, nightNo));
			}
		}
	}

	private static void speak(ServerLevel level, PathfinderMob sire, ServerPlayer get, String what, int lines) {
		sire.getLookControl().setLookAt(get, 30.0F, 30.0F);
		Speech.tell(level, sire, get, Component.translatable("speech.jaymoskingdoms.sire." + what + "." + level.getRandom().nextInt(lines)), Speech.RED);
		get.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.Holder.direct(SoundEvents.WARDEN_HEARTBEAT), SoundSource.HOSTILE,
			sire.getX(), sire.getY(), sire.getZ(), 0.8F, 0.5F, level.getRandom().nextLong()));
	}
}
