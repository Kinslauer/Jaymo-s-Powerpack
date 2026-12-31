package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Arsenal;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Rallying a realm against its tyrant (Andy's pick A6, after Fable III's revolution, and his answer q45, 2026-12-03). Only
 * in a realm whose ruler is a tyrant ({@link Tempers.Temper#TYRANT}) and no player wears its crown. Win over about a third
 * of its capital's grown folk ({@link #SHARE}, and at least {@link #LEAST}): those with {@link #HEARTS} hearts or more for
 * you, or whom you've freed from captors or helped (a quest done for them, a promise kept: {@link #owe}). Then:
 * <ol>
 * <li>Its leaders ask your word for their backing ({@link RulePledges}), and one of those you've won comes to you by day:
 * "we're with you; say the word and we rise tonight".</li>
 * <li>That night, with you in the capital, the bells ring and the rising begins: the townsfolk you've won take up axes,
 * hoes and swords and fall on the tyrant's guards.</li>
 * <li>Take the tyrant (bring them down) or kill them before dawn, and the crown is yours ({@link Crowns}); the people are
 * glad of it. Dawn with the tyrant still on their feet and the rising is broken: the realm holds it against you, and
 * nobody will rise again for {@link #COOLDOWN_DAYS} days.</li>
 * </ol>
 */
final class Uprisings {
	/** How often support is counted (ticks); how often a rising's fighting is (ticks). */
	static final int EVERY = 200, STEP = 10;
	/** Won over: this many hearts for you; this share of the capital's grown folk, and at least this many of them. */
	static final int HEARTS = 50, LEAST = 6;
	static final double SHARE = 1.0 / 3.0;
	/** A player this near the capital's seat counts its support; the spokesman asks this near; risers fight guards this near. */
	static final double NEAR = 128.0, WORD_NEAR = 6.0, FIGHT_NEAR = 32.0, REACH = 2.4;
	/** A riser's blow; between blows (ticks). */
	static final float BLOW = 4.0F;
	static final int BLOW_EVERY = 20;
	/** Days before a broken rising may come again; what it costs with the realm; the mood the people gain when the tyrant falls. */
	static final long COOLDOWN_DAYS = 10L;
	static final int FAILED_REP = -300, FREED_CHEER = 4;
	static final int LINES = 3;

	static final String READY = "ready", SET = "set", RISING = "rising", FAILED = "failed";
	/** (Andy's field-battle pick o3) Still standing at dawn: the rising has taken to the field ({@link FieldMusters#rising}). */
	static final String FIELD = "field";
	private static final Item[] ARMS = {Items.IRON_AXE, Items.STONE_AXE, Items.IRON_HOE, Items.STONE_SWORD, Items.IRON_SWORD, Items.WOODEN_SHOVEL};

	/** A realm's rising: whose, how far along, and since what day. */
	record Rising(UUID player, String phase, long day) {
		static final Codec<Rising> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.STRING_CODEC.fieldOf("player").forGetter(Rising::player),
			Codec.STRING.fieldOf("phase").forGetter(Rising::phase),
			Codec.LONG.fieldOf("day").forGetter(Rising::day)
		).apply(i, Rising::new));
	}

	/** Realm id → its rising. On the overworld. */
	static final AttachmentType<Map<String, Rising>> RISINGS = AttachmentRegistry.create(JaymosKingdoms.id("risings"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Rising.CODEC)));
	/** The players a villager owes: freed by them, or helped. */
	static final AttachmentType<List<UUID>> OWED = AttachmentRegistry.create(JaymosKingdoms.id("owed"),
		builder -> builder.persistent(UUIDUtil.STRING_CODEC.listOf()).copyOnDeath());

	/** A villager risen against its tyrant (kept on the villager, so a rising survives a restart). */
	static final String RISER_TAG = "jaymoskingdoms_riser";

	/** Villager → when it may strike again; realm id → the day the spokesman last asked. */
	private static final Map<UUID, Long> NEXT_BLOW = new HashMap<>();
	private static final Map<Integer, Long> ASKED = new HashMap<>();

	private Uprisings() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Uprisings::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			NEXT_BLOW.clear();
			ASKED.clear();
		});
	}

	/** {@code v} owes {@code player}: freed by them, a quest done for them, a promise kept to them. */
	static void owe(LivingEntity v, ServerPlayer player) {
		List<UUID> owed = new ArrayList<>(v.getAttachedOrElse(OWED, List.of()));
		if (!owed.contains(player.getUUID())) {
			owed.add(player.getUUID());
			v.setAttached(OWED, List.copyOf(owed));
		}
	}

	/** {@code v} is with {@code player} against its tyrant. */
	static boolean won(Villager v, ServerPlayer player) {
		return McaCompat.heartsOf(v, player) >= HEARTS || v.getAttachedOrElse(OWED, List.of()).contains(player.getUUID());
	}

	private static @Nullable Rising rising(MinecraftServer server, int realm) {
		return Factions.level(server).getAttachedOrElse(RISINGS, Map.of()).get(Integer.toString(realm));
	}

	private static void put(MinecraftServer server, int realm, @Nullable Rising r) {
		ServerLevel level = Factions.level(server);
		Map<String, Rising> all = new HashMap<>(level.getAttachedOrElse(RISINGS, Map.of()));
		if (r == null) {
			all.remove(Integer.toString(realm));
		} else {
			all.put(Integer.toString(realm), r);
		}
		level.setAttached(RISINGS, Map.copyOf(all));
	}

	private static boolean tyranny(MinecraftServer server, Faction f) {
		return f.type().isRealm() && !f.fallen() && f.leader().isPresent() && Tempers.of(f) == Tempers.Temper.TYRANT && Crowns.sovereign(server, f) == null;
	}

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % STEP != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long day = Quests.day(level);
		for (Faction f : Factions.all(server)) {
			Rising r = rising(server, f.id());
			if (r != null && r.phase().equals(RISING)) {
				fight(level, f, r, day);
				continue;
			}
			if (t % EVERY != 0) {
				continue;
			}
			if (!tyranny(server, f)) {
				if (r != null && !r.phase().equals(FAILED)) {
					put(server, f.id(), null);
				}
				continue;
			}
			if (r == null || r.phase().equals(FAILED) && day - r.day() >= COOLDOWN_DAYS) {
				count(level, f, day);
			} else if (r.phase().equals(READY)) {
				word(level, f, r, day);
			} else if (r.phase().equals(SET)) {
				ServerPlayer player = server.getPlayerList().getPlayer(r.player());
				if (!Royals.daytime(level) && player != null && player.level() == level && player.distanceToSqr(Vec3.atCenterOf(f.seat())) <= NEAR * NEAR) {
					begin(level, f, r, player, day);
				}
			}
		}
	}

	/** Counts each player's support in {@code f}'s capital: a third won over and its people are ready. */
	private static void count(ServerLevel level, Faction f, long day) {
		List<Villager> grown = Villages.people(level, f).stream().filter(v -> !v.isBaby() && !Rulers.is(v) && !McaCompat.isGuard(v)).toList();
		if (grown.size() < LEAST) {
			return;
		}
		int need = Math.max(LEAST, (int)Math.ceil(grown.size() * SHARE));
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(Vec3.atCenterOf(f.seat())) > NEAR * NEAR || Crowns.crownOf(level.getServer(), player.getUUID()) != null) {
				continue;
			}
			int with = 0;
			for (Villager v : grown) {
				with += won(v, player) ? 1 : 0;
			}
			if (with >= need) {
				put(level.getServer(), f.id(), new Rising(player.getUUID(), READY, day));
				// (its leaders ask their price for backing it)
				RulePledges.rising(level.getServer(), player, f);
				return;
			}
		}
	}

	/** One of those won over comes up to the player by day: say the word and they rise tonight. */
	private static void word(ServerLevel level, Faction f, Rising r, long day) {
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(r.player());
		if (player == null || player.level() != level || !Royals.daytime(level) || ASKED.getOrDefault(f.id(), -1L) == day) {
			return;
		}
		for (Villager v : Villages.people(level, f)) {
			if (!v.isBaby() && v.distanceTo(player) <= WORD_NEAR && won(v, player) && v.getTarget() == null && !McaCompat.busy(v)) {
				ASKED.put(f.id(), day);
				v.getLookControl().setLookAt(player, 30.0F, 30.0F);
				int count = 0;
				for (Villager x : Villages.people(level, f)) {
					count += !x.isBaby() && won(x, player) ? 1 : 0;
				}
				Menus.ask(player, v, Component.translatable("rising.jaymoskingdoms.ask." + level.getRandom().nextInt(LINES), count, f.name()), List.of(
					Menus.Choice.of(Component.translatable("rising.jaymoskingdoms.go"), p -> {
						put(level.getServer(), f.id(), new Rising(p.getUUID(), SET, day));
						Speech.tell(level, v, p, Component.translatable("rising.jaymoskingdoms.tonight." + level.getRandom().nextInt(LINES)), Speech.GOLD);
					}),
					Menus.Choice.of(Component.translatable("rising.jaymoskingdoms.wait"), p -> Speech.tell(level, v, p,
						Component.translatable("rising.jaymoskingdoms.waiting." + level.getRandom().nextInt(LINES)), Speech.WHITE))));
				return;
			}
		}
	}

	/** Night falls: the bells ring and those won over take up arms. */
	private static void begin(ServerLevel level, Faction f, Rising r, ServerPlayer player, long day) {
		put(level.getServer(), f.id(), new Rising(r.player(), RISING, day));
		RandomSource random = level.getRandom();
		for (int i = 0; i < 3; i++) {
			level.playSound(null, f.seat(), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 3.0F, 0.8F + i * 0.1F);
		}
		for (Villager v : Villages.people(level, f)) {
			if (v.isBaby() || Rulers.is(v) || McaCompat.isGuard(v) || !won(v, player)) {
				continue;
			}
			v.addTag(RISER_TAG);
			// (Andy 2026-12-16, j4) what their trade would take up: a butcher's cleaver, a farmer's pitchfork, a smith's hammer
			if (Arsenal.give(v, Arsenal.trade(v), Arsenal.campMetal(v)).isEmpty()) {
				v.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ARMS[random.nextInt(ARMS.length)]));
			}
			if (random.nextInt(3) == 0) {
				Speech.say(level, v, Component.translatable("rising.jaymoskingdoms.shout." + random.nextInt(LINES), player.getDisplayName()), Speech.RED, 32.0);
			}
		}
	}

	/** The night's fighting: each riser goes for the nearest of the tyrant's guards; the tyrant brought down ends it. */
	private static void fight(ServerLevel level, Faction f, Rising r, long day) {
		MinecraftServer server = level.getServer();
		ServerPlayer player = server.getPlayerList().getPlayer(r.player());
		if (f.leader().isEmpty() || !(level.getEntity(f.leader().get()) instanceof LivingEntity tyrant) || !tyrant.isAlive() || Downed.isDowned(tyrant)) {
			if (f.leader().isPresent() && level.getEntity(f.leader().get()) instanceof LivingEntity tyrant && Downed.isDowned(tyrant)) {
				won(level, f, r, tyrant);
			}
			return;
		}
		if (Royals.daytime(level)) {
			if (FieldMusters.rising(level, f, r.player())) {
				// (Andy's field-battle pick o3) it lasted the night: the risers take to the field against the tyrant's host
				put(server, f.id(), new Rising(r.player(), FIELD, day));
				disarm(level, f);
				return;
			}
			failed(level, f, r, player, day);
			return;
		}
		long now = level.getGameTime();
		for (Villager v : Villages.people(level, f)) {
			if (!v.entityTags().contains(RISER_TAG) || !v.isAlive() || Downed.isDowned(v)) {
				continue;
			}
			PathfinderMob guard = nearestGuard(level, f, v);
			if (guard == null) {
				// (no guard about: on to the keep)
				v.getNavigation().moveTo(tyrant, 0.7);
				continue;
			}
			if (v.distanceTo(guard) > REACH) {
				v.getNavigation().moveTo(guard, 0.7);
				continue;
			}
			v.getNavigation().stop();
			v.getLookControl().setLookAt(guard, 30.0F, 30.0F);
			if (now >= NEXT_BLOW.getOrDefault(v.getUUID(), 0L)) {
				NEXT_BLOW.put(v.getUUID(), now + BLOW_EVERY);
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				guard.hurtServer(level, level.damageSources().mobAttack(v), BLOW);
				if (guard.getTarget() == null) {
					guard.setTarget(v);
				}
			}
		}
	}

	private static @Nullable PathfinderMob nearestGuard(ServerLevel level, Faction f, Villager v) {
		PathfinderMob best = null;
		double near = FIGHT_NEAR * FIGHT_NEAR;
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, new AABB(v.blockPosition()).inflate(FIGHT_NEAR),
			m -> m.isAlive() && !Downed.isDowned(m) && McaCompat.isGuard(m))) {
			double d = m.distanceToSqr(v);
			Faction theirs = Factions.realmNear(level.getServer(), m.blockPosition(), Routines.WATCHED);
			if (d < near && theirs != null && theirs.id() == f.id()) {
				best = m;
				near = d;
			}
		}
		return best;
	}

	/**
	 * The tyrant fell during the rising (from {@link KingdomEvents}, killed; or here, brought down): the crown is the
	 * rising's leader's. True if a rising was under way in {@code f}.
	 */
	static boolean slain(ServerLevel level, Faction f, LivingEntity tyrant) {
		Rising r = rising(level.getServer(), f.id());
		if (r == null || !r.phase().equals(RISING)) {
			return false;
		}
		won(level, f, r, tyrant);
		return true;
	}

	/** (FieldMusters) {@code realm}'s rising is out in the field. */
	static boolean inField(MinecraftServer server, int realm) {
		Rising r = rising(server, realm);
		return r != null && r.phase().equals(FIELD);
	}

	/** (FieldMusters) The risers carried the field: the crown is the rising's, as if the tyrant fell. */
	static void fieldWon(ServerLevel level, Faction f) {
		Rising r = rising(level.getServer(), f.id());
		if (r != null && r.phase().equals(FIELD)) {
			LivingEntity tyrant = f.leader().isPresent() && level.getEntity(f.leader().get()) instanceof LivingEntity t ? t : null;
			won(level, f, r, tyrant);
		}
	}

	/** (FieldMusters) The risers were beaten in the field: the rising is broken. */
	static void fieldLost(ServerLevel level, Faction f) {
		Rising r = rising(level.getServer(), f.id());
		if (r != null && r.phase().equals(FIELD)) {
			failed(level, f, r, level.getServer().getPlayerList().getPlayer(r.player()), Quests.day(level));
		}
	}

	private static void won(ServerLevel level, Faction f, Rising r, @Nullable LivingEntity tyrant) {
		MinecraftServer server = level.getServer();
		put(server, f.id(), null);
		// (high elves are nobody's but their own: the people choose one of theirs)
		if (!CastleCourts.crownless(server, f, r.player())) {
			Crowns.crown(server, f, r.player());
		}
		// (a steward of the people's own by tomorrow; the old tyrant, if they live, is nobody now)
		Factions.update(server, f.id(), x -> x.withLeader(Optional.empty()).withSuccessionAt(level.getGameTime() + KingdomEvents.SUCCESSION_TICKS));
		disarm(level, f);
		for (Villager v : Villages.people(level, f)) {
			if (!v.isBaby()) {
				McaCompat.cheer(v, FREED_CHEER);
			}
		}
		if (tyrant != null) {
			level.sendParticles(ParticleTypes.FIREWORK, tyrant.getX(), tyrant.getY() + 2.0, tyrant.getZ(), 30, 1.0, 1.0, 1.0, 0.1);
		}
		ServerPlayer player = server.getPlayerList().getPlayer(r.player());
		Component name = player != null ? player.getDisplayName() : Component.translatable("message.jaymoskingdoms.someone");
		KingdomEvents.announce(server, Component.translatable("rising.jaymoskingdoms.won", name, f.name()).withStyle(ChatFormatting.GOLD));
		if (player != null) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.crown.yours", f.name()).withStyle(ChatFormatting.GOLD));
		}
	}

	/** Dawn, and the tyrant still stands: the rising is broken. */
	private static void failed(ServerLevel level, Faction f, Rising r, @Nullable ServerPlayer player, long day) {
		put(level.getServer(), f.id(), new Rising(r.player(), FAILED, day));
		disarm(level, f);
		if (player != null) {
			Reputation.change(player, f, FAILED_REP);
		}
		KingdomEvents.announce(level.getServer(), Component.translatable("rising.jaymoskingdoms.failed", f.name()).withStyle(ChatFormatting.RED));
	}

	/** The risers put down their arms and go home. */
	private static void disarm(ServerLevel level, Faction f) {
		for (Villager v : Villages.people(level, f)) {
			if (v.entityTags().contains(RISER_TAG)) {
				v.removeTag(RISER_TAG);
				v.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				v.getNavigation().stop();
				NEXT_BLOW.remove(v.getUUID());
			}
		}
	}
}
