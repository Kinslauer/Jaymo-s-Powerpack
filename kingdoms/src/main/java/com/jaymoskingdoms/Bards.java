package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.nightfall.Nightfall;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A tavern's bard, multi-instrument village band, and paired tavern dancing. One villager in a standing tavern holds
 * the lute ({@code Nightfall.LUTE}) and plays one of the Medieval Music pack's tracks as a positional, streamed sound
 * that fades out with distance (heard up to {@link #HEAR} blocks), resting {@link #REST_TICKS} between songs. Up to
 * three more villagers join as a tavern band (drum, flute, shaker) playing rhythmic accompaniment like
 * {@link GoblinBands}, while idle townsfolk in the tavern pair up and dance together ({@link #DANCING}). Sneak and
 * use on the lead bard with a coin in your purse ({@link #TIP}) to switch songs.
 */
public final class Bards {
	/** How far the music carries (blocks; also the sound events' attenuation distance), and how often taverns are looked at (ticks). */
	static final double HEAR = 16.0;
	static final int SCAN_EVERY = 40;
	static final int BAND_STEP = 4, BAND_STEPS = 16;
	static final int MAX_BAND_ACCOMPANISTS = 3;
	static final int MAX_DANCE_PAIRS = 3;
	static final int DANCE_MIN = 360, DANCE_MORE = 360;
	/** The rest between songs (ticks), and a tip: a coin's worth. */
	static final int REST_TICKS = 400;
	static final long TIP = Money.worth(1);
	/** The bard's songs (sound events {@code bard.<name>}) and how long each plays (ticks). */
	static final String[] SONGS = {"bonfire", "now_we_feast", "celebration", "tam_lin"};
	static final int[] LENGTH = {1974, 4067, 2861, 5230};
	private static final int[] SCALE = {-5, -3, 0, 2, 4, 7, 9, 12};

	/** Synced dancing role on a villager (0 = not dancing, 1 = partner A, 2 = partner B). */
	public static final AttachmentType<Integer> DANCING = AttachmentRegistry.create(JaymosKingdoms.id("tavern_dancing"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private static final class DancePair {
		final UUID a;
		final UUID b;
		final long until;
		boolean logged;

		DancePair(UUID a, UUID b, long until) {
			this.a = a;
			this.b = b;
			this.until = until;
		}
	}

	/** One tavern's bard and ensemble: who leads, accompanists, dancing pairs, timing, and accompaniment pattern. */
	private static final class Bard {
		UUID villager;
		long songEnd;
		long free;
		int song = -1;
		int step;
		final List<UUID> accompanists = new ArrayList<>();
		final List<DancePair> pairs = new ArrayList<>();
		final int[] melody = new int[BAND_STEPS];
		final boolean[] drum = new boolean[BAND_STEPS];

		Bard(UUID villager, long seed) {
			this.villager = villager;
			compose(seed);
		}

		void compose(long seed) {
			java.util.Random r = new java.util.Random(seed);
			int note = 2 + r.nextInt(3);
			for (int i = 0; i < BAND_STEPS; i++) {
				note = Math.max(0, Math.min(SCALE.length - 1, note + r.nextInt(5) - 2));
				this.melody[i] = r.nextInt(3) == 0 ? Integer.MIN_VALUE : SCALE[note];
				this.drum[i] = i % 8 == 0 || i % 8 == 4 || (i % 4 == 2 && r.nextInt(3) == 0);
			}
		}
	}

	/** Each tavern's bard, by the tavern's faction and its low corner. */
	private static final Map<String, Bard> BARDS = new HashMap<>();

	private Bards() {
	}

	static void register() {
		java.util.Objects.requireNonNull(DANCING);
		ServerTickEvents.END_SERVER_TICK.register(Bards::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> BARDS.clear());
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || !(player instanceof ServerPlayer sp)
				|| !(entity instanceof Villager villager) || !(world instanceof ServerLevel level) || !holdsLute(villager)) {
				return InteractionResult.PASS;
			}
			Bard bard = bardOf(villager);
			if (bard == null || !Money.canPay(sp, TIP)) {
				return InteractionResult.PASS;
			}
			Money.charge(sp, TIP);
			stop(level, villager, bard);
			play(level, villager, bard, level.getGameTime());
			return InteractionResult.SUCCESS;
		});
	}

	public static boolean holdsLute(Villager villager) {
		return villager.isAlive() && villager.getItemBySlot(EquipmentSlot.MAINHAND).is(Nightfall.LUTE);
	}

	public static boolean dancing(LivingEntity entity) {
		return entity.getAttachedOrElse(DANCING, 0) > 0;
	}

	private static Bard bardOf(Villager villager) {
		for (Bard bard : BARDS.values()) {
			if (bard.villager.equals(villager.getUUID())) {
				return bard;
			}
		}
		return null;
	}

	private static boolean inBand(UUID id) {
		for (Bard bard : BARDS.values()) {
			if (bard.villager.equals(id) || bard.accompanists.contains(id)) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.players().isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		if (!BARDS.isEmpty() && server.getTickCount() % BAND_STEP == 0) {
			tickEnsembleAndDance(level, now);
		}
		if (server.getTickCount() % SCAN_EVERY != 0) {
			return;
		}
		for (Faction faction : Factions.all(server)) {
			if (faction.fallen() || !faction.type().isRealm() && faction.type() != FactionType.VILLAGE) {
				continue;
			}
			for (Works.Built built : Works.of(server, faction.id()).built()) {
				if (!built.entry().equals(Planner.TAVERN) || built.ruined() != 0) {
					continue;
				}
				AABB box = new AABB(Vec3.atLowerCornerOf(built.min()), Vec3.atLowerCornerOf(built.max()).add(1, 1, 1)).inflate(Remedies.TAVERN_REACH);
				String key = faction.id() + ":" + built.min().asLong();
				Bard bard = BARDS.get(key);
				if (!listening(level, box)) {
					if (bard != null) {
						clearPairs(level, bard);
					}
					continue;
				}
				Villager villager = bard == null ? null : find(level, bard.villager, box);
				if (villager == null) {
					if (bard != null) {
						clearPairs(level, bard);
					}
					villager = pick(level, box);
					if (villager == null) {
						continue;
					}
					bard = new Bard(villager.getUUID(), faction.id() * 31L ^ built.min().asLong() ^ Production.day(server));
					BARDS.put(key, bard);
				}
				stage(level, faction, built, villager, now);
				if (now >= bard.free) {
					play(level, villager, bard, now);
				}
				boolean playingNow = now < bard.songEnd;
				updateEnsemble(level, villager, bard, box, playingNow, now);
			}
		}
	}

	/** The bard to the tavern's floor, where the building marks one ({@link Spots}); else they play where they stand. */
	private static void stage(ServerLevel level, Faction faction, Works.Built built, Villager bard, long now) {
		List<Spots.Placed> marked = Spots.marked(level, faction, built);
		if (marked == null || bard.isPassenger() || dancing(bard)) {
			return;
		}
		for (Spots.Placed s : marked) {
			if (s.role().equals("bard") && Spots.free(s.pos(), bard.getUUID(), now)) {
				Spots.hold(s.pos(), bard.getUUID(), now);
				if (bard.position().distanceToSqr(Vec3.atBottomCenterOf(s.pos())) > 1.5 && bard.getNavigation().isDone()) {
					BehaviorUtils.setWalkAndLookTargetMemories(bard, s.pos(), 0.5F, 0);
				}
				return;
			}
		}
	}

	private static void updateEnsemble(ServerLevel level, Villager lead, Bard bard, AABB box, boolean playingNow, long now) {
		// Prune accompanists who left, died, or are busy
		bard.accompanists.removeIf(id -> !(level.getEntity(id) instanceof Villager v) || !v.isAlive()
			|| !box.contains(v.position()) || v.isSleeping() || McaCompat.panicking(v));
		if (playingNow && bard.accompanists.size() < MAX_BAND_ACCOMPANISTS) {
			List<Villager> folk = level.getEntitiesOfClass(Villager.class, box,
				v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && !McaCompat.panicking(v)
					&& !inBand(v.getUUID()) && !dancing(v) && !Meals.eating(v) && v.getTradingPlayer() == null);
			for (Villager v : folk) {
				if (bard.accompanists.size() >= MAX_BAND_ACCOMPANISTS) {
					break;
				}
				bard.accompanists.add(v.getUUID());
			}
		}
		if (playingNow) {
			for (UUID id : bard.accompanists) {
				if (level.getEntity(id) instanceof Villager v && v.distanceToSqr(lead) > 16.0) {
					BehaviorUtils.setWalkAndLookTargetMemories(v, lead.blockPosition(), 0.5F, 2);
				}
			}
		}

		// Manage paired villager dancing while music plays
		if (!playingNow) {
			clearPairs(level, bard);
			return;
		}
		for (Iterator<DancePair> it = bard.pairs.iterator(); it.hasNext();) {
			DancePair pair = it.next();
			Villager a = level.getEntity(pair.a) instanceof Villager va ? va : null;
			Villager b = level.getEntity(pair.b) instanceof Villager vb ? vb : null;
			if (now >= pair.until || !canDance(a, box) || !canDance(b, box)) {
				stopDance(a);
				stopDance(b);
				it.remove();
			}
		}
		if (bard.pairs.size() < MAX_DANCE_PAIRS) {
			List<Villager> free = level.getEntitiesOfClass(Villager.class, box,
				v -> canDance(v, box) && !inBand(v.getUUID()) && !dancing(v) && !Overheard.inScene(v) && !TownFiresides.sitting(v));
			while (free.size() >= 2 && bard.pairs.size() < MAX_DANCE_PAIRS) {
				Villager a = free.removeFirst();
				Villager b = free.removeFirst();
				long until = now + DANCE_MIN + level.getRandom().nextInt(DANCE_MORE);
				bard.pairs.add(new DancePair(a.getUUID(), b.getUUID(), until));
				a.setAttached(DANCING, 1);
				b.setAttached(DANCING, 2);
			}
		}
	}

	private static boolean canDance(Villager v, AABB box) {
		return v != null && v.isAlive() && !v.isBaby() && !v.isSleeping() && !Meals.eating(v)
			&& !McaCompat.panicking(v) && v.getTradingPlayer() == null && box.contains(v.position());
	}

	private static void clearPairs(ServerLevel level, Bard bard) {
		for (DancePair pair : bard.pairs) {
			if (level.getEntity(pair.a) instanceof Villager a) {
				stopDance(a);
			}
			if (level.getEntity(pair.b) instanceof Villager b) {
				stopDance(b);
			}
		}
		bard.pairs.clear();
	}

	private static void stopDance(Villager v) {
		if (v != null && v.hasAttached(DANCING)) {
			v.removeAttached(DANCING);
		}
	}

	/** Plays rhythmic multi-instrument accompaniment and animates dancing pairs facing and stepping in rhythm. */
	private static void tickEnsembleAndDance(ServerLevel level, long now) {
		for (Bard bard : BARDS.values()) {
			if (now >= bard.songEnd) {
				continue;
			}
			int step = bard.step++ % BAND_STEPS;
			// Lead bard note particles
			if (step % 4 == 0 && level.getEntity(bard.villager) instanceof Villager lead && lead.isAlive()) {
				level.sendParticles(ParticleTypes.NOTE, lead.getX(), lead.getEyeY() + 0.55, lead.getZ(), 0,
					(step % 12) / 12.0, 0.0, 0.0, 1.0);
			}
			// Accompanists: 0 = drum, 1 = flute, 2 = shaker
			for (int i = 0; i < bard.accompanists.size(); i++) {
				if (!(level.getEntity(bard.accompanists.get(i)) instanceof Villager m) || !m.isAlive()) {
					continue;
				}
				if (i == 0 && bard.drum[step]) {
					level.playSound(null, m.getX(), m.getEyeY(), m.getZ(), SwampBlocks.DRUM, SoundSource.RECORDS, 0.45F,
						step % 8 == 0 ? 1.0F : 1.15F);
					level.sendParticles(ParticleTypes.NOTE, m.getX(), m.getEyeY() + 0.5, m.getZ(), 0, 0.2, 0.0, 0.0, 1.0);
				} else if (i == 1 && bard.melody[step] != Integer.MIN_VALUE) {
					level.playSound(null, m.getX(), m.getEyeY(), m.getZ(), SwampBlocks.FLUTE, SoundSource.RECORDS, 0.42F,
						GoblinBands.pitch(bard.melody[step]));
					level.sendParticles(ParticleTypes.NOTE, m.getX(), m.getEyeY() + 0.5, m.getZ(), 0,
						(bard.melody[step] + 12) / 24.0, 0.0, 0.0, 1.0);
				} else if (i == 2 && step % 2 == 1) {
					level.playSound(null, m.getX(), m.getEyeY(), m.getZ(), SwampBlocks.SHAKE, SoundSource.RECORDS, 0.35F,
						0.95F + (step % 4 == 3 ? 0.1F : 0.0F));
				}
			}

			// Paired dancers step together facing each other
			for (DancePair pair : bard.pairs) {
				if (!(level.getEntity(pair.a) instanceof Villager a) || !(level.getEntity(pair.b) instanceof Villager b)) {
					continue;
				}
				double distSqr = a.distanceToSqr(b);
				if (distSqr > 5.0) {
					BehaviorUtils.setWalkAndLookTargetMemories(a, b, 0.5F, 1);
					BehaviorUtils.setWalkAndLookTargetMemories(b, a, 0.5F, 1);
				} else {
					a.getNavigation().stop();
					b.getNavigation().stop();
					a.getLookControl().setLookAt(b, 30.0F, 30.0F);
					b.getLookControl().setLookAt(a, 30.0F, 30.0F);
					if (step == 0 && !pair.logged) {
						pair.logged = true;
						McaCompat.cheer(a, 1);
						McaCompat.cheer(b, 1);
						ThoughtBubbles.show(level, a, ThoughtBubbles.HAPPY);
						ThoughtBubbles.show(level, b, ThoughtBubbles.HAPPY);
						VillagerDiary.record(level, a, "dance", b.getName().getString());
						VillagerDiary.record(level, b, "dance", a.getName().getString());
					}
					if (step % 8 == 0 && level.getRandom().nextInt(3) == 0) {
						Vec3 mid = a.position().add(b.position()).scale(0.5);
						level.sendParticles(ParticleTypes.NOTE, mid.x, mid.y + 1.9, mid.z, 0,
							level.getRandom().nextDouble(), 0.0, 0.0, 1.0);
					}
				}
			}
		}
	}

	/** A player is within {@link #HEAR} blocks of {@code box}. */
	private static boolean listening(ServerLevel level, AABB box) {
		return !level.getEntitiesOfClass(ServerPlayer.class, box.inflate(HEAR), p -> !p.isSpectator()).isEmpty();
	}

	/** The bard {@code id} if they still stand in {@code box} holding the lute. */
	private static Villager find(ServerLevel level, UUID id, AABB box) {
		Entity entity = level.getEntity(id);
		return entity instanceof Villager v && holdsLute(v) && box.contains(v.position()) ? v : null;
	}

	/** A villager in {@code box}: the one already holding a lute, or else one who is given it. */
	private static Villager pick(ServerLevel level, AABB box) {
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && !v.isBaby());
		for (Villager v : folk) {
			if (holdsLute(v) && bardOf(v) == null) {
				return v;
			}
		}
		for (Villager v : folk) {
			if (bardOf(v) == null && v.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty()) {
				v.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Nightfall.LUTE));
				v.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
				return v;
			}
		}
		return null;
	}

	private static void play(ServerLevel level, Villager villager, Bard bard, long now) {
		int next;
		do {
			next = level.getRandom().nextInt(SONGS.length);
		} while (next == bard.song && SONGS.length > 1);
		bard.song = next;
		bard.songEnd = now + LENGTH[next];
		bard.free = bard.songEnd + REST_TICKS;
		bard.compose(now ^ villager.getUUID().getMostSignificantBits());
		level.playSound(null, villager.getX(), villager.getEyeY(), villager.getZ(), Holder.direct(event(next)), SoundSource.RECORDS, 1.0F, 1.0F);
		com.jaymoskingdoms.wild.SnakeWays.music(level, villager.position(), LENGTH[next]);
		// (Andy's field-battle pick a2) now and then a big battle of late sung of over it
		FieldLegacy.sing(level, villager, bard.songEnd);
	}

	/** Stops the song that sounds, for those who can hear it. */
	private static void stop(ServerLevel level, Villager villager, Bard bard) {
		if (bard.song < 0) {
			return;
		}
		ClientboundStopSoundPacket packet = new ClientboundStopSoundPacket(event(bard.song).location(), SoundSource.RECORDS);
		for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, villager.getBoundingBox().inflate(HEAR * 2.0))) {
			p.connection.send(packet);
		}
	}

	private static SoundEvent event(int song) {
		return SoundEvent.createVariableRangeEvent(JaymosKingdoms.id("bard." + SONGS[song]));
	}
}
