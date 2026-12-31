package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Ship;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The older quest kinds that take you afield, given scenes (Andy's beat sheet, 2026-12-02; {@link ErrandScenes} has the
 * ones handed in at home):
 * <ul>
 * <li><b>A camp's chief</b>: look down on the camp from higher ground, crouched and still, and you keep a vigil: the view
 * goes to the chief a moment. Walk up and sneak-use him to call him out to single combat before his men: they stand back
 * and watch, and if he falls they keep back and let you go. Strike one of them and it's off.</li>
 * <li><b>Regicide</b>: a king doesn't give that decree in open court. That night his spymaster finds you for a word
 * somewhere quiet. Swearing to a realm is a kneeling shot before its ruler (a false oath has a low note under it). The
 * deed brings the bells, a hue and cry (the guards after you) and the gates and doors slammed shut round the hall.</li>
 * <li><b>A war party</b>: called up under a warlord's decree, it musters: the warlord (or the first of the men) speaks,
 * the men cheer, and a shot from up ahead looks back at you at their head. Sacked, a feast at his side (ErrandScenes);
 * given up, a grave for the ones who marched, by his seat.</li>
 * <li><b>A race</b>: a crowd at the start, a flag raised and dropped, and a rival rider off beside you. At the finish
 * someone there cuts your time on a tally stick, and says whether the rival beat you.</li>
 * <li><b>A legend</b>: the one who saw it finds you for a private word, shaking. And on the night, signs first: the birds
 * and crickets fall silent, a tree cracks out in the dark, eyes at the edge of your light.</li>
 * <li><b>A merchant ship</b>: she casts off seen from the pier, and her captain greets you when you're aboard. A sail on
 * the horizon is called out and shown to you before anything else, and you're asked: run, or turn and fight.</li>
 * <li><b>A carried-off child</b>: their mother shows you the empty cot. Freed, the child is carried home on you, and at
 * the gate won't let go of you for a while before running to her.</li>
 * </ul>
 */
public final class ErrandsAfield {
	// ---- tuning ----
	/** A vigil: how much higher than the chief, how near and far, how long crouched and still (ticks). */
	static final double VIGIL_ABOVE = 5.0, VIGIL_NEAR = 18.0, VIGIL_FAR = 72.0;
	static final int VIGIL_TICKS = 60;
	/** Calling a chief out: how near; how far his men are held back from; how long they keep back after he falls (ticks). */
	static final double CALL_OUT_NEAR = 10.0, MEN_NEAR = 48.0;
	static final int KEEP_BACK_TICKS = 20 * 60, DUEL_TICKS = 20 * 60 * 5;
	/** The spymaster: night from (time of day), how near the king you must be, how many days the decree waits. */
	static final long NIGHT_FROM = 13000L, NIGHT_TO = 23000L;
	static final double SPY_NEAR = 96.0;
	static final int DECREE_DAYS = 2;
	/** The deed done: how many bells, how far guards hear the hue and cry, how far gates and doors are shut (blocks). */
	static final int BELLS = 10;
	static final double CRY_RANGE = 64.0;
	static final int SHUT_RANGE = 40;
	/** A race's rival: how far behind you he gives up the road (blocks); his pace either side of a fair one. */
	static final double RIVAL_LOST = 96.0;
	static final float RIVAL_SLOWEST = 1.2F, RIVAL_FASTEST = 0.85F;
	/** The night's signs: how long the hush lasts (ticks); how far off the crack and the eyes are (blocks). */
	static final int HUSH_TICKS = 20 * 45;
	static final double CRACK_FAR = 18.0, EYES_FAR = 12.0;
	/** How long the signs come before the beast (ticks); after how long they'd come again (a beast lost and coming back). */
	static final int SIGNS_BEFORE = 20 * 12, SIGNS_STALE = 20 * 60 * 10;
	static final int EYES_COLOR = 0xE8D070;
	/** A sail sighted: how long she holds her course while you choose (ticks); how near the captain you must be to be asked. */
	static final int CHOOSE_TICKS = 20 * 10;
	static final double ASKED_NEAR = 24.0, GREET_NEAR = 6.0;
	/** The child home: how long they cling on (ticks). */
	static final int CLING_TICKS = 60;
	static final int LINES = 3;

	/** Server → one player: a film ({@link #KNEEL} before entity, {@link #FROM} the spot at entity, {@link #HUSH}, {@link #SILENCE}) for {@code ticks}. */
	public record Film(int kind, int entityId, double x, double y, double z, int ticks) implements CustomPacketPayload {
		public static final int KNEEL = 0, FROM = 1, HUSH = 2, SILENCE = 3;
		public static final Type<Film> TYPE = new Type<>(JaymosKingdoms.id("errand_film"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Film> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.kind);
				buf.writeVarInt(p.entityId);
				buf.writeDouble(p.x);
				buf.writeDouble(p.y);
				buf.writeDouble(p.z);
				buf.writeVarInt(p.ticks);
			},
			buf -> new Film(buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readVarInt()));

		@Override
		public Type<Film> type() {
			return TYPE;
		}
	}

	/** A chief called out: who by, his camp, his men held back, until when; whether he's fallen. */
	private static final class Duel {
		final ServerPlayer player;
		final Mob chief;
		final int camp;
		final List<Mob> men;
		long until;
		boolean won;

		Duel(ServerPlayer player, Mob chief, int camp, List<Mob> men, long until) {
			this.player = player;
			this.chief = chief;
			this.camp = camp;
			this.men = men;
			this.until = until;
		}
	}

	/** A decree waiting for night: the king, the quest, the day it was held back. */
	private record Decree(UUID king, String quest, long day) {
	}

	/** A race under way: the rival (and his horse), his time over the course (seconds), his name. */
	private record Rival(@Nullable Mob rider, @Nullable Mob horse, int seconds, String name) {
	}

	/** A sail sighted from an escorted merchantman: the foe, until when she holds her course, and whether she's to stand and fight. */
	private static final class Sighting {
		int foe;
		long until;
		boolean stand;
	}

	private static final Map<UUID, Integer> VIGIL = new HashMap<>();
	private static final Set<String> VIGILED = new HashSet<>();
	private static final List<Duel> DUELS = new ArrayList<>();
	private static final Map<UUID, Decree> DECREES = new HashMap<>();
	private static final Map<String, Rival> RIVALS = new HashMap<>();
	private static final Map<UUID, Sighting> SIGHTINGS = new HashMap<>();
	/** Escorted merchantmen → the player escorting; the ones whose captain has greeted them. */
	private static final Map<UUID, UUID> ESCORTED = new HashMap<>();
	private static final Set<UUID> GREETED = new HashSet<>();
	/** Player|quest → when the night's signs were given for its beast. */
	private static final Map<String, Long> SIGNS = new HashMap<>();

	private ErrandsAfield() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Film.TYPE, Film.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(ErrandsAfield::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			VIGIL.clear();
			VIGILED.clear();
			DUELS.clear();
			DECREES.clear();
			RIVALS.clear();
			SIGHTINGS.clear();
			ESCORTED.clear();
			GREETED.clear();
			SIGNS.clear();
		});
		// (a chief called out: sneak and use him; ahead of the talk that sneak-use opens)
		net.minecraft.resources.Identifier first = JaymosKingdoms.id("errand_call_out");
		UseEntityCallback.EVENT.addPhaseOrdering(first, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(first, (player, world, hand, entity, hit) -> {
			if (world instanceof ServerLevel level && player instanceof ServerPlayer sp && hand == InteractionHand.MAIN_HAND && sp.isShiftKeyDown()
				&& entity instanceof Mob chief && callOut(level, sp, chief)) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		// (a blow at one of his men, and the single combat's off)
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (DUELS.isEmpty() || !(source.getEntity() instanceof ServerPlayer by)) {
				return;
			}
			for (Duel d : DUELS) {
				if (d.player == by && entity instanceof Mob m && d.men.contains(m)) {
					d.until = 0L;
				}
			}
		});
	}

	/** A sound only {@code player} hears, at them. */
	private static void hear(ServerPlayer player, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.Holder.direct(sound), SoundSource.AMBIENT,
			player.getX(), player.getEyeY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
	}

	static void film(ServerPlayer player, int kind, @Nullable Entity of, Vec3 at, int ticks) {
		if (ServerPlayNetworking.canSend(player, Film.TYPE)) {
			ServerPlayNetworking.send(player, new Film(kind, of == null ? -1 : of.getId(), at.x, at.y, at.z, ticks));
		}
	}

	// ---- a camp's chief ----------------------------------------------------------------------------------------------------

	/** The camp of each chief-quest of {@code player}'s still to do. */
	private static List<Integer> chiefCamps(ServerPlayer player) {
		List<Integer> out = new ArrayList<>();
		for (Quest q : Quests.log(player)) {
			if (q.kind() == Quest.CHIEF && !q.counted() && q.objective().target().startsWith("camp:")) {
				try {
					out.add(Integer.parseInt(q.objective().target().substring(5)));
				} catch (NumberFormatException e) {
					// (not a number: no camp)
				}
			}
		}
		return out;
	}

	/** Crouched, still, above the camp, with its chief in sight: a vigil kept. */
	private static void vigil(ServerLevel level, ServerPlayer player) {
		List<Integer> camps = chiefCamps(player);
		if (camps.isEmpty()) {
			VIGIL.remove(player.getUUID());
			return;
		}
		Mob chief = null;
		for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(VIGIL_FAR), m -> m.isAlive() && camps.contains(Quests.campOf(m)))) {
			chief = m;
			break;
		}
		String key = chief == null ? "" : player.getUUID() + "|" + Quests.campOf(chief);
		double d = chief == null ? 0.0 : chief.distanceTo(player);
		boolean keeping = chief != null && !VIGILED.contains(key) && player.isShiftKeyDown() && player.getDeltaMovement().horizontalDistanceSqr() < 1.0E-3
			&& player.getY() >= chief.getY() + VIGIL_ABOVE && d >= VIGIL_NEAR && d <= VIGIL_FAR && player.hasLineOfSight(chief);
		if (!keeping) {
			VIGIL.remove(player.getUUID());
			return;
		}
		int kept = VIGIL.merge(player.getUUID(), 20, Integer::sum);
		if (kept >= VIGIL_TICKS) {
			VIGIL.remove(player.getUUID());
			VIGILED.add(key);
			Glimpses.show(player, chief, chief.getEyePosition(), 90);
			hear(player, SoundEvents.ELYTRA_FLYING, 0.15F, 0.6F);
		}
	}

	/** {@code player} sneak-uses {@code chief}: called out to single combat before his men. True if that's what happened. */
	private static boolean callOut(ServerLevel level, ServerPlayer player, Mob chief) {
		int camp = Quests.campOf(chief);
		if (camp < 0 || !chiefCamps(player).contains(camp) || chief.distanceTo(player) > CALL_OUT_NEAR || !chief.isAlive()) {
			return false;
		}
		for (Duel d : DUELS) {
			if (d.chief == chief) {
				return true;
			}
		}
		List<Mob> men = level.getEntitiesOfClass(Mob.class, chief.getBoundingBox().inflate(MEN_NEAR), m -> m != chief && m.isAlive() && campOf(m) == camp);
		DUELS.add(new Duel(player, chief, camp, men, level.getGameTime() + DUEL_TICKS));
		Speech.say(level, chief, Component.translatable("errand.jaymoskingdoms.chief.called." + level.getRandom().nextInt(LINES), CharacterNames.nameOf(player)), Speech.RED, 32.0);
		level.playSound(null, chief.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.HOSTILE, 1.2F, 0.6F);
		if (!men.isEmpty()) {
			Mob one = men.getFirst();
			ErrandScenes.later(level, 30, () -> {
				if (one.isAlive()) {
					Speech.say(level, one, Component.translatable("errand.jaymoskingdoms.chief.ring." + level.getRandom().nextInt(LINES)), Speech.WHITE, 24.0);
				}
			});
		}
		chief.setTarget(player);
		if (chief instanceof Villager v) {
			v.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, player);
		}
		return true;
	}

	/** One of camp {@code camp}'s own (not its chief): a worker of it, or an illager of it. */
	private static int campOf(Mob m) {
		if (m instanceof Worker w) {
			return w.factionId();
		}
		Illagers.Tag tag = Illagers.tag(m);
		return tag == null ? -1 : tag.camp();
	}

	/** A single combat: his men keep back; he falls and they let you go; you fall, or break it, and it's off. */
	private static void duel(ServerLevel level, Duel d, long now) {
		for (Mob m : d.men) {
			if (!m.isAlive()) {
				continue;
			}
			m.setTarget(null);
			if (m instanceof Villager v) {
				v.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
				v.getBrain().eraseMemory(MemoryModuleType.ANGRY_AT);
			}
			if (m.distanceTo(d.player) < 8.0) {
				m.getNavigation().stop();
			}
			m.getLookControl().setLookAt(d.won ? d.player : d.chief, 20.0F, 20.0F);
		}
		if (!d.won && !d.chief.isAlive()) {
			// (he's down: they lower their weapons and let you go)
			d.won = true;
			d.until = now + KEEP_BACK_TICKS;
			for (Mob m : d.men) {
				if (m.isAlive()) {
					Speech.say(level, m, Component.translatable("errand.jaymoskingdoms.chief.won." + level.getRandom().nextInt(LINES)), Speech.WHITE, 24.0);
					break;
				}
			}
		}
	}

	// ---- regicide ----------------------------------------------------------------------------------------------------------

	/** {@code king}'s day's work for {@code player} is a death: not given in open court; his spymaster finds them tonight. */
	static void decree(ServerLevel level, ServerPlayer player, LivingEntity king, Quest q) {
		DECREES.putIfAbsent(player.getUUID(), new Decree(king.getUUID(), q.id(), Tales.day(level)));
	}

	/** Tonight, near the king, his spymaster comes for a word: the decree, given in the dark. */
	private static void spymaster(ServerLevel level, ServerPlayer player, Decree d) {
		long time = Royals.timeOfDay(level);
		if (time < NIGHT_FROM || time >= NIGHT_TO || PrivateWords.busy(player.getUUID())
			|| !(level.getEntity(d.king()) instanceof LivingEntity king) || !king.isAlive() || king.distanceTo(player) > SPY_NEAR) {
			return;
		}
		Mob spy = null;
		double best = Double.MAX_VALUE;
		int realm = king instanceof Worker w ? w.factionId() : -1;
		for (Mob m : level.getEntitiesOfClass(Mob.class, king.getBoundingBox().inflate(48.0), m -> m != king && m.isAlive() && !m.isBaby()
			&& (m instanceof Folk || m instanceof Villager) && !PrivateWords.taken(m) && (realm < 0 || m instanceof Worker w && w.factionId() == realm))) {
			double dist = m.distanceToSqr(player);
			if (dist < best) {
				best = dist;
				spy = m;
			}
		}
		if (spy == null) {
			return;
		}
		Mob s = spy;
		if (PrivateWords.begin(player, s, PrivateWords.Why.ERRAND, p -> {
			Quest q = offeredDecree(level, king, d.quest());
			String k = "errand.jaymoskingdoms.regicide.";
			if (q == null) {
				Speech.tell(level, s, p, Component.translatable(k + "gone"), Speech.WHITE);
				return;
			}
			Menus.ask(p, s, Component.translatable(k + "decree." + level.getRandom().nextInt(LINES), king.getName(), q.objective().place()), List.of(
				Menus.Choice.of(Component.translatable(k + "yes"), pp -> {
					Speech.tell(level, s, pp, Component.translatable(k + "yes.said"), Speech.WHITE);
					Quests.acceptQuietly(level, pp, king, q.id());
				}),
				Menus.Choice.of(Component.translatable(k + "no"), pp -> Speech.tell(level, s, pp, Component.translatable(k + "no.said"), Speech.WHITE))));
		})) {
			DECREES.remove(player.getUUID());
		}
	}

	private static @Nullable Quest offeredDecree(ServerLevel level, LivingEntity king, String id) {
		Quest q = Quests.offeredNow(king);
		return q != null && q.id().equals(id) ? q : null;
	}

	/** {@code player} swore to {@code realm}: a knee before its ruler, if near (and a low note under it, if the oath is false). */
	static void sworn(ServerLevel level, ServerPlayer player, Faction realm) {
		LivingEntity ruler = null;
		for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(16.0), m -> m.isAlive() && Rulers.is(m)
			&& m instanceof Worker w && w.factionId() == realm.id())) {
			ruler = m;
			break;
		}
		if (ruler == null) {
			return;
		}
		film(player, Film.KNEEL, ruler, Vec3.ZERO, 90);
		if (ruler instanceof Mob m) {
			m.getNavigation().stop();
			m.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
		LivingEntity r = ruler;
		ErrandScenes.later(level, 50, () -> {
			if (r.isAlive()) {
				Speech.tell(level, r, player, Component.translatable("errand.jaymoskingdoms.oath.rise", CharacterNames.nameOf(player), realm.name()), Speech.GOLD);
			}
		});
		boolean falseOath = Quests.log(player).stream().anyMatch(q -> q.kind() == Quest.REGICIDE && !q.counted() && q.objective().target().equals("realm:" + realm.id()));
		if (falseOath) {
			hear(player, SoundEvents.AMBIENT_CAVE.value(), 0.5F, 0.6F);
		}
	}

	/** The king's dead at {@code player}'s hand: the bells, the hue and cry, and the gates shut round his hall. */
	static void hueAndCry(ServerLevel level, ServerPlayer player, LivingEntity king, int realm) {
		BlockPos at = king.blockPosition();
		for (int i = 0; i < BELLS; i++) {
			ErrandScenes.later(level, 10 + i * 25, () -> level.playSound(null, at, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 4.0F, 0.8F));
		}
		RandomSource random = level.getRandom();
		int cried = 0;
		for (Mob m : level.getEntitiesOfClass(Mob.class, king.getBoundingBox().inflate(CRY_RANGE), m -> m.isAlive() && m != king
			&& (m instanceof Villager || m instanceof Folk))) {
			boolean guard = m instanceof Folk f && f.role() == Folk.GUARD || Downed.isGuard(m);
			if (guard) {
				m.setTarget(player);
			} else if (cried < 3 && m.distanceTo(player) < 32.0) {
				Mob crier = m;
				cried++;
				ErrandScenes.later(level, 15 + random.nextInt(40), () -> {
					if (crier.isAlive()) {
						Speech.say(level, crier, Component.translatable("errand.jaymoskingdoms.regicide.cry." + level.getRandom().nextInt(LINES)), Speech.RED, 32.0);
						level.playSound(null, crier.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.2F, 1.2F);
					}
				});
			}
		}
		// (the gates and doors slammed round the hall: you must get past them)
		ErrandScenes.later(level, 40, () -> {
			for (BlockPos p : BlockPos.betweenClosed(at.offset(-SHUT_RANGE, -6, -SHUT_RANGE), at.offset(SHUT_RANGE, 8, SHUT_RANGE))) {
				BlockState s = level.getBlockState(p);
				if ((s.getBlock() instanceof FenceGateBlock || s.getBlock() instanceof DoorBlock) && s.hasProperty(BlockStateProperties.OPEN)
					&& s.getValue(BlockStateProperties.OPEN)) {
					level.setBlock(p, s.setValue(BlockStateProperties.OPEN, false), 10);
					if (!(s.getBlock() instanceof DoorBlock) || s.getValue(DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER) {
						level.playSound(null, p, s.getBlock() instanceof DoorBlock ? SoundEvents.WOODEN_DOOR_CLOSE : SoundEvents.FENCE_GATE_CLOSE, SoundSource.BLOCKS, 1.0F, 0.9F);
					}
				}
			}
		});
	}

	// ---- a war party -------------------------------------------------------------------------------------------------------

	/** A war party called up by {@code player} under a warlord's decree: the muster at the gate. */
	static void muster(ServerLevel level, ServerPlayer player, Collection<UUID> soldiers, Faction target) {
		Quest q = Quests.log(player).stream().filter(x -> x.kind() == Quest.WARBAND && !x.counted()).findFirst().orElse(null);
		List<Mob> men = new ArrayList<>();
		for (UUID id : soldiers) {
			if (level.getEntity(id) instanceof Mob m && m.isAlive()) {
				men.add(m);
			}
		}
		Entity warlord = q == null ? null : level.getEntity(q.giver().uuid());
		Entity speaker = warlord instanceof LivingEntity l && l.isAlive() && l.distanceTo(player) < 64.0 ? warlord : men.isEmpty() ? null : men.getFirst();
		if (speaker != null) {
			Speech.say(level, speaker, Component.translatable("errand.jaymoskingdoms.war.muster." + level.getRandom().nextInt(LINES), CharacterNames.nameOf(player), target.name()),
				Speech.GOLD, 40.0);
		}
		int i = 0;
		for (Mob m : men) {
			int at = 40 + (i++ % 8) * 3;
			ErrandScenes.later(level, at, () -> {
				if (m.isAlive()) {
					m.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					m.getLookControl().setLookAt(player, 30.0F, 30.0F);
					level.playSound(null, m.blockPosition(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.NEUTRAL, 0.6F, 0.9F + level.getRandom().nextFloat() * 0.2F);
					if (level.getRandom().nextBoolean()) {
						level.playSound(null, m.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.8F, 0.8F);
					}
				}
			});
		}
		// (you at their head: seen from up the road, looking back at you and the column behind)
		Vec3 toward = Vec3.atCenterOf(target.seat()).subtract(player.position()).multiply(1.0, 0.0, 1.0);
		toward = toward.lengthSqr() < 1.0 ? player.getLookAngle().multiply(1.0, 0.0, 1.0) : toward.normalize();
		Vec3 spot = player.getEyePosition().add(toward.scale(9.0)).add(0.0, 2.0, 0.0);
		ErrandScenes.later(level, 50, () -> film(player, Film.FROM, player, spot, 70));
	}

	/** A war party's decree given up: a grave by the warlord's seat, for the ones who marched. */
	static void warGrave(ServerLevel level, ServerPlayer player, Quest q) {
		Faction f = Factions.get(level.getServer(), q.giver().faction());
		if (f == null || !Loaded.made(level, f.seat().offset(-15, 0, -15), f.seat().offset(15, 0, 15))) {
			return;
		}
		RandomSource random = level.getRandom();
		BlockPos ground = Construction.standable(level, f.seat().offset(random.nextInt(17) - 8, 0, random.nextInt(17) - 8), 6);
		if (ground == null || !level.getBlockState(ground).isAir() || !level.getBlockState(ground.above()).isAir()) {
			return;
		}
		level.setBlockAndUpdate(ground, Blocks.MOSSY_STONE_BRICK_WALL.defaultBlockState());
		level.setBlockAndUpdate(ground.above(), Blocks.SKELETON_SKULL.defaultBlockState());
		BlockPos sign = ground.relative(Direction.Plane.HORIZONTAL.getRandomDirection(random));
		if (level.getBlockState(sign).isAir()) {
			level.setBlockAndUpdate(sign, Blocks.SPRUCE_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, random.nextInt(16)));
			if (level.getBlockEntity(sign) instanceof SignBlockEntity be) {
				List<Component> rows = List.of(Component.translatable("errand.jaymoskingdoms.war.grave.0"), Component.translatable("errand.jaymoskingdoms.war.grave.1"),
					Component.literal(CharacterNames.nameOf(player).getString()), Component.empty());
				be.setText(new SignText(rows, rows, DyeColor.GRAY, false), SignTextSlot.FRONT);
				be.setWaxed(true);
			}
		}
	}

	// ---- a race ------------------------------------------------------------------------------------------------------------

	/** A race taken: a crowd, the flag raised and dropped, and a rival rider off beside you. */
	static void raceStart(ServerLevel level, ServerPlayer player, LivingEntity giver, Quest q) {
		List<Mob> crowd = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(20.0), m -> m != giver && m.isAlive()
			&& (m instanceof Villager || m instanceof Folk));
		Mob flag = crowd.isEmpty() ? (giver instanceof Mob g ? g : null) : crowd.getFirst();
		if (flag != null) {
			ItemStack before = flag.getItemBySlot(EquipmentSlot.MAINHAND).copy();
			flag.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BANNER.pick(DyeColor.WHITE)));
			flag.getLookControl().setLookAt(player, 30.0F, 30.0F);
			Speech.say(level, flag, Component.translatable("errand.jaymoskingdoms.race.ready"), Speech.WHITE, 24.0);
			ErrandScenes.later(level, 30, () -> {
				if (!flag.isAlive()) {
					return;
				}
				flag.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				Speech.say(level, flag, Component.translatable("errand.jaymoskingdoms.race.go"), Speech.GOLD, 32.0);
				level.playSound(null, flag.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 2.0F, 1.2F);
			});
			ErrandScenes.later(level, 60, () -> {
				if (flag.isAlive()) {
					flag.setItemSlot(EquipmentSlot.MAINHAND, before);
				}
			});
		}
		int i = 0;
		for (Mob m : crowd) {
			int at = 32 + (i++ % 6) * 3;
			ErrandScenes.later(level, at, () -> {
				if (m.isAlive()) {
					m.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					if (level.getRandom().nextBoolean()) {
						level.playSound(null, m.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.8F, 1.0F);
					}
				}
			});
		}
		// (the rival: on a horse beside you, his time over the course rolled now)
		RandomSource random = level.getRandom();
		int fair = Stables.raceSeconds(q) - Stables.RACE_SLACK;
		int seconds = Math.max(10, Math.round(fair * (RIVAL_FASTEST + random.nextFloat() * (RIVAL_SLOWEST - RIVAL_FASTEST))));
		String name = Component.translatable("errand.jaymoskingdoms.race.rival." + random.nextInt(4)).getString();
		Mob rider = null, horse = null;
		BlockPos at = Construction.standable(level, player.blockPosition().relative(player.getDirection().getClockWise(), 3), 3);
		if (at != null && EntityTypes.HORSE.create(level, EntitySpawnReason.EVENT) instanceof AbstractHorse h
			&& McaCompat.newVillager(level, Vec3.atBottomCenterOf(at)) instanceof Villager v) {
			h.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, player.getYRot(), 0.0F);
			h.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
			h.setTamed(true);
			h.setPersistenceRequired();
			v.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, player.getYRot(), 0.0F);
			v.setCustomName(Component.literal(name));
			v.setPersistenceRequired();
			level.addFreshEntity(h);
			level.addFreshEntity(v);
			v.startRiding(h, true, true);
			rider = v;
			horse = h;
			ErrandScenes.later(level, 32, () -> {
				if (v.isAlive()) {
					Speech.say(level, v, Component.translatable("errand.jaymoskingdoms.race.rival.says." + level.getRandom().nextInt(LINES)), Speech.WHITE, 16.0);
				}
			});
		}
		RIVALS.put(q.id(), new Rival(rider, horse, seconds, name));
	}

	/** The rival gallops for the finish while you're near; far behind (or gone from your sight), he's off the road. */
	private static void rivals(ServerLevel level) {
		Iterator<Map.Entry<String, Rival>> it = RIVALS.entrySet().iterator();
		while (it.hasNext()) {
			Rival r = it.next().getValue();
			if (r.rider() == null || r.horse() == null || !r.rider().isAlive() || !r.horse().isAlive()) {
				continue;
			}
			ServerPlayer near = level.getNearestPlayer(r.horse(), RIVAL_LOST) instanceof ServerPlayer p ? p : null;
			Quest q = near == null ? null : Quests.log(near).stream().filter(x -> x.kind() == Quest.RACE && !x.counted()).findFirst().orElse(null);
			if (q == null || q.objective().pos().isEmpty()) {
				McaCompat.vanish(r.rider());
				r.horse().discard();
				continue;
			}
			BlockPos to = q.objective().pos().get();
			r.horse().getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 2.2);
			r.rider().getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 2.2);
		}
	}

	/** A race won, in time: the one waiting at the finish cuts it on a tally stick, and says how the rival did. */
	static void raceWon(ServerLevel level, ServerPlayer player, Quest q) {
		int taken = (int)((level.getGameTime() - q.givenAt()) / 20L);
		Rival r = RIVALS.remove(q.id());
		if (r != null) {
			if (r.rider() != null) {
				McaCompat.vanish(r.rider());
			}
			if (r.horse() != null) {
				r.horse().discard();
			}
		}
		Mob keeper = null;
		for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(32.0), m -> m.isAlive() && !m.isBaby()
			&& (m instanceof Villager || m instanceof Folk))) {
			if (keeper == null || m.distanceToSqr(player) < keeper.distanceToSqr(player)) {
				keeper = m;
			}
		}
		Component rival = r == null ? Component.empty() : taken <= r.seconds()
			? Component.translatable("errand.jaymoskingdoms.race.beat", r.name(), r.seconds() - taken)
			: Component.translatable("errand.jaymoskingdoms.race.beaten", r.name(), taken - r.seconds());
		ItemStack tally = new ItemStack(Items.STICK);
		tally.set(DataComponents.CUSTOM_NAME, Component.translatable("errand.jaymoskingdoms.race.tally").withStyle(style -> style.withItalic(false)));
		List<Component> lore = new ArrayList<>();
		lore.add(Component.translatable("errand.jaymoskingdoms.race.tally.time", q.objective().place(), taken).withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)));
		if (r != null) {
			lore.add(rival.copy().withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)));
		}
		tally.set(DataComponents.LORE, new ItemLore(lore));
		tally.set(DataComponents.MAX_STACK_SIZE, 1);
		if (keeper == null) {
			Quests.give(player, tally);
			return;
		}
		Mob k = keeper;
		k.getLookControl().setLookAt(player, 30.0F, 30.0F);
		k.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
		for (int i = 0; i < 3; i++) {
			ErrandScenes.later(level, 5 + i * 6, () -> {
				k.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, k.blockPosition(), SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, 0.5F, 1.6F);
			});
		}
		ErrandScenes.later(level, 26, () -> {
			if (k.isAlive()) {
				k.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				Speech.tell(level, k, player, Component.translatable("errand.jaymoskingdoms.race.cut", taken).append(r == null ? Component.empty()
					: Component.literal(" ").append(rival)), Speech.GOLD);
			}
			Quests.give(player, tally);
		});
	}

	// ---- a legend ----------------------------------------------------------------------------------------------------------

	/** A beast quest taken: the one who saw it comes to tell you, privately, shaking. */
	static void witness(ServerLevel level, ServerPlayer player, LivingEntity giver, Quest q) {
		Villager seer = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, giver.getBoundingBox().inflate(32.0), v -> v != giver && v.isAlive() && !v.isBaby()
			&& !v.isSleeping() && Approaches.free(v) && !PrivateWords.taken(v))) {
			seer = v;
			break;
		}
		if (seer == null) {
			return;
		}
		Villager w = seer;
		Component beast = beastName(q.objective().target());
		PrivateWords.begin(player, w, PrivateWords.Why.ERRAND, p -> {
			// (shaking: quick looks over the shoulder, sweat)
			for (int t = 0; t < 80; t += 6) {
				ErrandScenes.later(level, t, () -> {
					if (!w.isAlive()) {
						return;
					}
					Vec3 off = new Vec3(level.getRandom().nextDouble() - 0.5, 0.0, level.getRandom().nextDouble() - 0.5).scale(6.0);
					w.getLookControl().setLookAt(w.getX() + off.x, w.getEyeY(), w.getZ() + off.z, 60.0F, 30.0F);
					level.sendParticles(ParticleTypes.FALLING_WATER, w.getX(), w.getEyeY() + 0.15, w.getZ(), 1, 0.15, 0.05, 0.15, 0.0);
				});
			}
			String k = "errand.jaymoskingdoms.legend.saw.";
			Speech.tell(level, w, p, Component.translatable(k + "0", beast), Speech.WHITE);
			ErrandScenes.later(level, 50, () -> {
				if (w.isAlive()) {
					Speech.tell(level, w, p, Component.translatable(k + "1", beast), Speech.WHITE);
				}
			});
			ErrandScenes.later(level, 100, () -> {
				if (w.isAlive()) {
					w.getLookControl().setLookAt(p, 30.0F, 30.0F);
					Speech.tell(level, w, p, Component.translatable(k + "2"), Speech.WHITE);
				}
			});
		});
	}

	private static Component beastName(String id) {
		net.minecraft.resources.Identifier key = net.minecraft.resources.Identifier.tryParse(id);
		EntityType<?> type = key == null ? null : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElse(null);
		return type == null ? Component.translatable("errand.jaymoskingdoms.legend.thing") : type.getDescription();
	}

	/**
	 * A beast quest's beast about to come for {@code player} (from about {@code where}): by night, the signs come first, and
	 * it only once they've had their time. True when it may come now (by day, at once).
	 */
	static boolean signsGiven(ServerLevel level, ServerPlayer player, Quest q, @Nullable BlockPos where) {
		if (!level.isDarkOutside()) {
			return true;
		}
		String key = player.getUUID() + "|" + q.id();
		long now = level.getGameTime();
		Long at = SIGNS.get(key);
		if (at == null || now - at > SIGNS_STALE) {
			SIGNS.put(key, now);
			nightSigns(level, player, where);
			return false;
		}
		return now - at >= SIGNS_BEFORE;
	}

	/** The night it comes: the hush first, then a tree cracking out in the dark, then eyes at the edge of your light. */
	static void nightSigns(ServerLevel level, ServerPlayer player, @Nullable BlockPos from) {
		film(player, Film.HUSH, null, Vec3.ZERO, HUSH_TICKS);
		Vec3 way = from != null ? Vec3.atCenterOf(from).subtract(player.position()).multiply(1.0, 0.0, 1.0) : player.getLookAngle().multiply(-1.0, 0.0, -1.0);
		Vec3 dir = way.lengthSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : way.normalize();
		ErrandScenes.later(level, 80, () -> {
			Vec3 crack = player.position().add(dir.scale(CRACK_FAR)).add(0.0, 4.0, 0.0);
			player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.Holder.direct(SoundEvents.WOOD_BREAK),
				SoundSource.AMBIENT, crack.x, crack.y, crack.z, 2.5F, 0.45F, level.getRandom().nextLong()));
		});
		ParticleOptions eye = Fx.wisp(EYES_COLOR, 0.4F);
		for (int i = 0; i < 4; i++) {
			int t = 160 + i * 12;
			ErrandScenes.later(level, t, () -> {
				Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
				Vec3 at = player.getEyePosition().add(dir.scale(EYES_FAR)).add(side.scale((level.getRandom().nextDouble() - 0.5) * 4.0)).subtract(0.0, 0.3, 0.0);
				Vec3 gap = side.scale(0.12);
				level.sendParticles(player, eye, true, false, at.x + gap.x, at.y, at.z + gap.z, 1, 0.0, 0.0, 0.0, 0.0);
				level.sendParticles(player, eye, true, false, at.x - gap.x, at.y, at.z - gap.z, 1, 0.0, 0.0, 0.0, 0.0);
			});
		}
	}

	// ---- a merchant ship ---------------------------------------------------------------------------------------------------

	/** An escorted merchantman puts out: seen from the pier as she casts off. */
	static void castOff(ServerLevel level, ServerPlayer player, Ship ship, BlockPos shore) {
		ESCORTED.put(ship.getUUID(), player.getUUID());
		Vec3 pier = Vec3.atCenterOf(shore).add(0.0, 2.5, 0.0);
		ErrandScenes.later(level, 20, () -> {
			if (ship.isAlive()) {
				film(player, Film.FROM, ship, pier, 70);
				level.playSound(null, ship.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 1.5F, 1.3F);
			}
		});
	}

	/** Her captain, aboard with you, greets you once. */
	private static void greet(ServerLevel level) {
		Iterator<Map.Entry<UUID, UUID>> it = ESCORTED.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, UUID> e = it.next();
			if (!(level.getEntity(e.getKey()) instanceof Ship ship) || !ship.isAlive()) {
				it.remove();
				GREETED.remove(e.getKey());
				SIGHTINGS.remove(e.getKey());
				continue;
			}
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.getValue());
			LivingEntity captain = captain(ship);
			if (player == null || captain == null || GREETED.contains(ship.getUUID()) || captain.distanceTo(player) > GREET_NEAR) {
				continue;
			}
			GREETED.add(ship.getUUID());
			if (captain instanceof Mob m) {
				m.getLookControl().setLookAt(player, 30.0F, 30.0F);
			}
			Speech.tell(level, captain, player, Component.translatable("errand.jaymoskingdoms.ship.greet." + level.getRandom().nextInt(LINES), CharacterNames.nameOf(player),
				ship.crew == null ? "" : ship.crew.name), Speech.WHITE);
		}
	}

	private static @Nullable LivingEntity captain(Ship ship) {
		if (ship.crew == null || ship.crew.captain == null) {
			return null;
		}
		for (LivingEntity hand : ship.crewAboard()) {
			if (hand.getUUID().equals(ship.crew.captain)) {
				return hand;
			}
		}
		return null;
	}

	/**
	 * An escorted merchantman's lookout sights {@code foe}: the sail is called out and shown, and the escort asked to run or
	 * turn. True while she holds her course (the choice not yet made, or made to stand and fight).
	 */
	public static boolean holdsCourse(ServerLevel level, Ship ship, Crew crew, Ship foe) {
		long now = level.getGameTime();
		Sighting s = SIGHTINGS.computeIfAbsent(ship.getUUID(), u -> new Sighting());
		if (s.foe != foe.getId()) {
			s.foe = foe.getId();
			s.until = now + CHOOSE_TICKS;
			s.stand = false;
			sailHo(level, ship, crew, foe, s);
		}
		return s.stand || now < s.until;
	}

	private static void sailHo(ServerLevel level, Ship ship, Crew crew, Ship foe, Sighting s) {
		LivingEntity captain = captain(ship);
		if (captain != null) {
			Speech.say(level, captain, Component.translatable("errand.jaymoskingdoms.ship.sail"), Speech.RED, 40.0);
		}
		level.playSound(null, ship.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 2.0F, 1.6F);
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			if (p.level() != level || Quests.quest(p, crew.quest) == null || p.distanceTo(ship) > 160.0) {
				continue;
			}
			Glimpses.show(p, foe, foe.position().add(0.0, 6.0, 0.0), 60);
			if (captain == null || captain.distanceTo(p) > ASKED_NEAR) {
				continue;
			}
			String k = "errand.jaymoskingdoms.ship.";
			ErrandScenes.later(level, 50, () -> Menus.ask(p, captain, Component.translatable(k + "choose." + level.getRandom().nextInt(LINES)), List.of(
				Menus.Choice.of(Component.translatable(k + "run"), pp -> {
					s.until = 0L;
					s.stand = false;
					Speech.say(level, captain, Component.translatable(k + "run.said"), Speech.WHITE, 24.0);
				}),
				Menus.Choice.of(Component.translatable(k + "turn"), pp -> {
					s.stand = true;
					Speech.say(level, captain, Component.translatable(k + "turn.said"), Speech.WHITE, 24.0);
				}))));
		}
	}

	// ---- a carried-off child -----------------------------------------------------------------------------------------------

	/** A rescue taken: the mother takes you to the empty cot first. */
	static void emptyCot(ServerLevel level, ServerPlayer player, LivingEntity mother) {
		if (!(mother instanceof Villager v)) {
			return;
		}
		BlockPos bed = McaCompat.home(v).map(g -> g.pos()).orElse(null);
		if (bed == null || !Loaded.made(level, bed) || bed.distSqr(v.blockPosition()) > 64 * 64) {
			return;
		}
		Speech.tell(level, v, player, Component.translatable("errand.jaymoskingdoms.rescue.come." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		ErrandScenes.walkThere(player, v, Vec3.atBottomCenterOf(bed), level.getGameTime() + 20 * 90, () -> {
			v.getLookControl().setLookAt(Vec3.atCenterOf(bed));
			Glimpses.show(player, null, Vec3.atCenterOf(bed), 60);
			level.sendParticles(ParticleTypes.FALLING_WATER, v.getX(), v.getEyeY() - 0.05, v.getZ(), 5, 0.15, 0.05, 0.15, 0.0);
			Speech.tell(level, v, player, Component.translatable("errand.jaymoskingdoms.rescue.cot." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		});
	}

	/** The quest {@code player} has to bring {@code child} home, or null. */
	private static @Nullable Quest rescueOf(ServerPlayer player, Entity child) {
		for (Quest q : Quests.log(player)) {
			if (q.kind() == Quest.RESCUE && q.objective().other().map(child.getUUID()::equals).orElse(false)) {
				return q;
			}
		}
		return null;
	}

	/** A carried-off child freed: they're carried home on you. */
	static void pickedUp(ServerLevel level, ServerPlayer player, Villager child) {
		if (!child.isBaby() || rescueOf(player, child) == null || !player.getPassengers().isEmpty()) {
			return;
		}
		if (child.startRiding(player, true, true)) {
			Speech.tell(level, child, player, Component.translatable("errand.jaymoskingdoms.rescue.carried." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		}
	}

	/** Home: the child clings on a while, then runs to their mother. */
	static void homeAgain(ServerLevel level, ServerPlayer player, Villager child) {
		Quest q = rescueOf(player, child);
		if (q == null) {
			return;
		}
		Speech.tell(level, child, player, Component.translatable("errand.jaymoskingdoms.rescue.cling." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		Entity mother = level.getEntity(q.giver().uuid());
		ErrandScenes.later(level, CLING_TICKS, () -> {
			if (child.getVehicle() == player) {
				child.stopRiding();
			}
			child.getLookControl().setLookAt(player, 30.0F, 30.0F);
			if (mother instanceof Villager m && m.isAlive()) {
				ErrandScenes.comeTo(player, m, level.getGameTime() + 20 * 60, () -> {
					level.sendParticles(ParticleTypes.HEART, child.getX(), child.getEyeY() + 0.4, child.getZ(), 4, 0.3, 0.2, 0.3, 0.0);
					level.playSound(null, m.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.0F, 1.1F);
					Speech.tell(level, m, player, Component.translatable("errand.jaymoskingdoms.rescue.mother." + level.getRandom().nextInt(LINES)), Speech.GOLD);
				});
			}
		});
	}

	// ---- the tick ----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (server.getTickCount() % 10 == 0 && !DUELS.isEmpty()) {
			Iterator<Duel> it = DUELS.iterator();
			while (it.hasNext()) {
				Duel d = it.next();
				if (now > d.until || !d.player.isAlive() || d.player.isRemoved() || Downed.isDowned(d.player) || d.player.distanceTo(d.chief) > MEN_NEAR) {
					it.remove();
					continue;
				}
				duel(level, d, now);
			}
		}
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		for (ServerPlayer p : level.players()) {
			if (!p.isAlive() || p.isSpectator()) {
				continue;
			}
			vigil(level, p);
			Decree d = DECREES.get(p.getUUID());
			if (d != null) {
				if (Tales.day(level) > d.day() + DECREE_DAYS) {
					DECREES.remove(p.getUUID());
				} else {
					spymaster(level, p, d);
				}
			}
		}
		if (!RIVALS.isEmpty()) {
			rivals(level);
		}
		if (!ESCORTED.isEmpty()) {
			greet(level);
		}
	}
}
