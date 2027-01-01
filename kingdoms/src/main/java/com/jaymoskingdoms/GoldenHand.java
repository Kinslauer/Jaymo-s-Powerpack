package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Faiths;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Tamsin Orrel, whose family came of the one Solmeri who stayed (docs/Solmeri-Quests-Plan.md, "The Unanswered Letter"; the tale
 * {@code the_unanswered_letter}). She is an ordinary townswoman, picked the moment it shows:
 * <ul>
 * <li><b>The hand.</b> A raider, or a beast, strikes at a townswoman with a player near enough to see. Her raised hand turns gold
 * ({@link Gravitas}, no further than the hand), the weapon breaks on it, and the tale is that player's. The first in a world is
 * Tamsin Orrel; another player's keeps her own name.</li>
 * <li><b>She can't die of it</b> while the tale runs, though she can be hurt.</li>
 * <li><b>She comes to you.</b> At the steps she speaks at, she turns up out of sight wherever you are and walks over, and goes
 * home when it is said. Told the truth, she goes to Solmere with you: she is at your side whenever you stand on it.</li>
 * <li><b>What becomes of her</b> ({@link Fate}) goes by what she was told and how the letter ended.</li>
 * </ul>
 * She is one villager throughout, never a copy: out of loaded land her last place is held loaded until she can be moved.
 */
public final class GoldenHand {
	public static final String TALE = "the_unanswered_letter";
	/** On whoever has the golden hand: Powers looks for it beside a player on Solmere. */
	public static final String TAG = "jaymoskingdoms.golden_hand";
	/** The name of the first in a world. */
	static final String NAME = "Tamsin Orrel";
	// ---- tuning ----
	/** How near a player must be to have seen it (blocks); how long the gold shows (ticks). */
	static final double SEES = 24.0;
	static final int SHOWS = 80;
	/** She sets out to find you from this far off, and only if you are further from her than that already. */
	static final int COMES_LEAST = 16, COMES_MOST = 28;
	static final double NEAR = 32.0;
	/** How far from her door she counts as home. */
	static final double HOME = 40.0;
	/** Days before a woman the town was told about is gone. */
	static final int GONE_IN = 6;
	/** On Solmere, further from you than this she is brought back to your side. */
	static final double STRAYS = 24.0;
	/** Between things she says of it afterwards (ticks), and how near you must be. */
	static final int SAYS_GAP = 2400;
	static final double SAYS_NEAR = 7.0;
	/** Hearts lost when somebody else tells her you lied. */
	static final int LIED_HEARTS = -40;

	/** What she was last told: nothing yet, the truth, half of it, or that it was raiders. */
	enum Told {
		NOTHING, TRUTH, HALF, LIE
	}

	/** What becomes of her; the names are saved. */
	enum Fate {
		/** The truth, and the letter read: she stays on Solmere. */
		STAYS,
		/** The truth and the letter kept quiet, or half the truth and the letter read: home, her sleeves up. */
		BARE,
		/** Half of it, and the letter kept quiet: she asks once. */
		ASKS, ASKED,
		/** A lie, and the letter read: somebody told her. */
		SHUNS,
		/** A lie nobody will ever find out. */
		BRAVE,
		/** Nothing more comes of it. */
		NONE
	}

	/** Whoever a player found: who, where she was last seen, where she lives, and the step she last came out for. */
	record Her(UUID id, String world, BlockPos at, BlockPos home, String came) {
		static final Codec<Her> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("id").forGetter(Her::id),
			Codec.STRING.fieldOf("world").forGetter(Her::world),
			BlockPos.CODEC.fieldOf("at").forGetter(Her::at),
			BlockPos.CODEC.fieldOf("home").forGetter(Her::home),
			Codec.STRING.fieldOf("came").forGetter(Her::came)).apply(i, Her::new));

		Her seen(Entity e) {
			String now = e.level().dimension().identifier().toString();
			return now.equals(world) && e.blockPosition().closerThan(at, 8.0) ? this : new Her(id, now, e.blockPosition(), home, came);
		}

		Her came(String step) {
			return new Her(id, world, at, home, step);
		}
	}

	/** What became of one, and the player it was with. */
	record After(String fate, UUID player) {
		static final Codec<After> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("fate").forGetter(After::fate),
			UUIDUtil.CODEC.fieldOf("player").forGetter(After::player)).apply(i, After::new));

		Fate is() {
			try {
				return Fate.valueOf(fate);
			} catch (IllegalArgumentException e) {
				return Fate.NONE;
			}
		}
	}

	private static final AttachmentType<Her> HER = AttachmentRegistry.create(JaymosKingdoms.id("golden_hand"), builder -> builder.persistent(Her.CODEC).copyOnDeath());
	private static final AttachmentType<After> AFTER = AttachmentRegistry.create(JaymosKingdoms.id("golden_hand_after"), builder -> builder.persistent(After.CODEC));
	/** On the Overworld: there has been a Tamsin Orrel. */
	private static final AttachmentType<Boolean> NAMED = AttachmentRegistry.create(JaymosKingdoms.id("golden_hand_named"), builder -> builder.persistent(Codec.BOOL));
	/** On the Overworld: whoever the town was told about, and the day she goes. */
	private static final AttachmentType<Map<String, Long>> LEAVING = AttachmentRegistry.create(JaymosKingdoms.id("golden_hand_leaving"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	static final ResourceKey<Level> SOLMERE = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymospowers", "solmere"));
	private static final TicketType FETCH = new TicketType(100L, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION);
	/** Loaded ones it is all over for. */
	private static final Set<Villager> AFTERS = new LinkedHashSet<>();
	private static final Map<UUID, Integer> SAID = new HashMap<>();
	/** Steps she comes out to you for. */
	private static final Set<String> SPEAKS = Set.of("asks", "asks_again", "farewell");

	private GoldenHand() {
	}

	static void register() {
		BurntCity.register();
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(GoldenHand::struck);
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (!entity.entityTags().contains(TAG) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
				return true;
			}
			entity.setHealth(Math.max(1.0F, entity.getMaxHealth() * 0.2F));
			return false;
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager v && v.hasAttached(AFTER)) {
				AFTERS.add(v);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(GoldenHand::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			AFTERS.clear();
			SAID.clear();
		});
	}

	// ---- the hand ---------------------------------------------------------------------------------------------------------

	private static boolean struck(LivingEntity entity, DamageSource source, float amount) {
		if (!(entity instanceof Villager v) || !(source.getEntity() instanceof Mob by) || source.getDirectEntity() != by || !(v.level() instanceof ServerLevel level)) {
			return true;
		}
		ServerPlayer saw = level.getNearestPlayer(v, SEES) == null ? null : witness(level, v);
		if (saw == null || !(by instanceof Enemy) && by.getTarget() != v || !could(level, v)) {
			return true;
		}
		return !raise(level, v, by, saw);
	}

	/** Whoever near enough to {@code v} sees it, and could have the tale. */
	private static @Nullable ServerPlayer witness(ServerLevel level, Villager v) {
		for (ServerPlayer p : level.players()) {
			if (p.isAlive() && !p.isSpectator() && p.distanceTo(v) <= SEES && p.hasLineOfSight(v) && !Introductions.knows(p, v) && Tales.mayFind(p, TALE)) {
				return p;
			}
		}
		return null;
	}

	/** Whether {@code v} is an ordinary grown townswoman, nobody's in particular and in nobody's tale. */
	static boolean could(ServerLevel level, Villager v) {
		if (v.isBaby() || !McaCompat.isMca(v) || !McaCompat.female(v) || Gravitas.of(v) != null || !v.getMainHandItem().isEmpty() || level != Factions.level(level.getServer())) {
			return false;
		}
		if (TaleCast.cast(v) != null || Tales.inTale(level.getServer(), v.getUUID()) || McaCompat.playerFamily(v) || McaCompat.spouseOf(level, v.getUUID()) != null
			|| Bonds.lordOf(v) != null || Captives.bound(v) || McaCompat.following(v) != null || !Faiths.human(VillagerHeritage.of(v))) {
			return false;
		}
		Faction town = Quests.settlement(level, v);
		return town != null && town.type() != FactionType.BARBARIAN && Havens.of(level.getServer(), town).isEmpty();
	}

	/** Her hand goes up and turns gold, what {@code by} struck with breaks on it, and {@code saw} has seen. False if it isn't to be. */
	static boolean raise(ServerLevel level, Villager v, Mob by, ServerPlayer saw) {
		ServerLevel world = Factions.level(level.getServer());
		if (!world.getAttachedOrElse(NAMED, false)) {
			McaCompat.rename(v, NAME);
			world.setAttached(NAMED, true);
		}
		if (!Tales.found(level, saw, TALE, v)) {
			return false;
		}
		v.addTag(TAG);
		v.setPersistenceRequired();
		Gravitas.born(v);
		Gravitas.show(v, SHOWS);
		v.getLookControl().setLookAt(by);
		v.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		ItemStack weapon = by.getMainHandItem();
		if (!weapon.isEmpty()) {
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, weapon.getItem()), v.getX(), v.getEyeY(), v.getZ(), 16, 0.25, 0.25, 0.25, 0.12);
			by.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			level.playSound(null, v.blockPosition(), SoundEvents.ITEM_BREAK.value(), SoundSource.NEUTRAL, 1.0F, 0.8F);
		}
		level.playSound(null, v.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 0.5F, 1.6F);
		level.sendParticles(ParticleTypes.CRIT, v.getX(), v.getEyeY(), v.getZ(), 14, 0.3, 0.3, 0.3, 0.25);
		by.knockback(1.2, v.getX() - by.getX(), v.getZ() - by.getZ(), level.damageSources().mobAttack(v), 0.0F);
		saw.setAttached(HER, new Her(v.getUUID(), level.dimension().identifier().toString(), v.blockPosition(), v.blockPosition(), ""));
		Introductions.learn(saw, v);
		// (the ground for the city is looked for now, so that it stands before anyone gets there)
		BurntCity.wanted(level, v.blockPosition());
		return true;
	}

	// ---- where she is -----------------------------------------------------------------------------------------------------

	static Told told(ServerPlayer player) {
		for (int asked = 2; asked >= 1; asked--) {
			if (Tales.marked(player, "letter_truth_" + asked)) {
				return Told.TRUTH;
			} else if (Tales.marked(player, "letter_half_" + asked)) {
				return Told.HALF;
			} else if (Tales.marked(player, "letter_lie_" + asked)) {
				return Told.LIE;
			}
		}
		return Told.NOTHING;
	}

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		if (tick % 20 != 13) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Her her = player.getAttached(HER);
			if (her != null && player.isAlive() && !player.isSpectator()) {
				tend(server, player, her);
			}
		}
		if (!AFTERS.isEmpty()) {
			AFTERS.removeIf(v -> v.isRemoved() || !v.hasAttached(AFTER));
			for (Villager v : List.copyOf(AFTERS)) {
				after((ServerLevel)v.level(), v, tick);
			}
		}
		if (tick % 200 == 13) {
			leaving(server);
		}
	}

	private static void tend(MinecraftServer server, ServerPlayer player, Her her) {
		Villager v = find(server, her.id());
		if (v != null && her.seen(v) != her) {
			her = her.seen(v);
			player.setAttached(HER, her);
		}
		if (!Tales.running(player, TALE)) {
			over(server, player, her, v);
			return;
		}
		ServerLevel level = player.level();
		if (v != null && v.level() == level && v.distanceTo(player) < 4.0 && !Tales.atStep(player, TALE, "saw") && !Tales.atStep(player, TALE, "edda")
			&& !Tales.atStep(player, TALE, "promise") && !Tales.atStep(player, TALE, "why") && !carries(player) && !Tales.holds(player, null, "zf:letter:ended")) {
			// (it was lost: she has it back for you)
			Tales.handOver(player, TALE, "city");
			Speech.tell(level, v, player, line("dropped"), Speech.WHITE);
		}
		if (level.dimension() == SOLMERE && told(player) == Told.TRUTH && Tales.marked(player, "letter_goodbye")) {
			beside(server, player, her, v);
			return;
		}
		String step = SPEAKS.stream().filter(s -> Tales.atStep(player, TALE, s)).findFirst().orElse("");
		if (!step.isEmpty() && level == Factions.level(server)) {
			comes(server, player, her, v, step);
			return;
		}
		if (her.world().equals(SOLMERE.identifier().toString()) && Tales.holds(player, null, "zf:letter:ended")) {
			// (what becomes of her is settled when the tale closes, at home: till then she is where she stood)
			return;
		}
		home(server, player, her, v);
	}

	/** Out of sight near {@code player}, once a step, and over to them on foot; wherever she is then is where she waits. */
	private static void comes(MinecraftServer server, ServerPlayer player, Her her, @Nullable Villager v, String step) {
		ServerLevel level = player.level();
		boolean here = v != null && v.level() == level;
		if (!her.came().equals(step)) {
			if (here && v.distanceTo(player) <= NEAR) {
				McaCompat.follow(v, player);
			} else {
				BlockPos spot = TaleCast.canVisit(level, player) ? TaleCast.visitSpot(level, player, COMES_LEAST, COMES_MOST) : null;
				if (spot == null || !move(server, her, v, level, spot)) {
					return;
				}
				Villager now = find(server, her.id());
				if (now != null) {
					McaCompat.follow(now, player);
				}
			}
			player.setAttached(HER, player.getAttachedOrElse(HER, her).came(step));
		} else if (!here || v.distanceTo(player) > NEAR * 3.0) {
			// (left behind before she could say it: she tries again)
			player.setAttached(HER, her.came(""));
		} else if (McaCompat.following(v) == null && v.distanceTo(player) > 5.0) {
			McaCompat.follow(v, player);
		}
	}

	/** On Solmere, beside {@code player} as soon as they stand on something. */
	private static void beside(MinecraftServer server, ServerPlayer player, Her her, @Nullable Villager v) {
		ServerLevel level = player.level();
		if (v != null && v.level() == level && v.distanceTo(player) <= STRAYS) {
			if (McaCompat.following(v) == null) {
				McaCompat.follow(v, player);
			}
			return;
		}
		if (player.onGround() && !player.isInWater()) {
			BlockPos spot = Construction.standable(level, player.blockPosition().relative(player.getDirection().getOpposite(), 2), 2);
			if (move(server, her, v, level, spot) && find(server, her.id()) instanceof Villager now) {
				McaCompat.follow(now, player);
			}
		}
	}

	/** Home, once nobody is there to see her go. True when she is. */
	private static boolean home(MinecraftServer server, ServerPlayer player, Her her, @Nullable Villager v) {
		ServerLevel world = Factions.level(server);
		if (her.world().equals(world.dimension().identifier().toString()) && her.at().closerThan(her.home(), HOME)) {
			if (v != null && player.getUUID().equals(McaCompat.following(v)) && !her.came().isEmpty()) {
				McaCompat.stopFollowing(v);
				player.setAttached(HER, her.came(""));
			}
			return true;
		}
		if (v != null && player.getUUID().equals(McaCompat.following(v))) {
			McaCompat.stopFollowing(v);
		}
		if (v != null && v.level() instanceof ServerLevel there && there.getNearestPlayer(v, NEAR) instanceof Player p && p.hasLineOfSight(v)) {
			v.getNavigation().moveTo(her.home().getX(), her.home().getY(), her.home().getZ(), 0.6);
			return false;
		}
		if (!Loaded.made(world, her.home())) {
			hold(world, her.home());
			return false;
		}
		move(server, her, v, world, Construction.standable(world, her.home(), 4));
		return false;
	}

	/** Puts her at {@code spot} of {@code to}; until the land she is in is loaded it is held so, and that is false. */
	private static boolean move(MinecraftServer server, Her her, @Nullable Villager v, ServerLevel to, BlockPos spot) {
		if (v == null) {
			Identifier id = Identifier.tryParse(her.world());
			ServerLevel in = id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
			if (in != null) {
				hold(in, her.at());
			}
			return false;
		}
		McaCompat.stopFollowing(v);
		v.stopRiding();
		v.getNavigation().stop();
		v.teleportTo(to, spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, Set.of(), v.getYRot(), 0.0F, false);
		return true;
	}

	private static void hold(ServerLevel level, BlockPos at) {
		level.getChunkSource().addTicketWithRadius(FETCH, ChunkPos.containing(at), 2);
	}

	private static @Nullable Villager find(MinecraftServer server, UUID id) {
		for (ServerLevel level : server.getAllLevels()) {
			if (level.getEntity(id) instanceof Villager v && v.isAlive()) {
				return v;
			}
		}
		return null;
	}

	/** Whether {@code player} has the letter on them. */
	static boolean carries(ServerPlayer player) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (Tales.tagged(player.getInventory().getItem(i), Tales.KEY_THING).equals(TALE)) {
				return true;
			}
		}
		return false;
	}

	// ---- what becomes of her ----------------------------------------------------------------------------------------------

	static Fate fate(Told told, boolean read) {
		return switch (told) {
			case TRUTH -> read ? Fate.STAYS : Fate.BARE;
			case HALF -> read ? Fate.BARE : Fate.ASKS;
			case LIE -> read ? Fate.SHUNS : Fate.BRAVE;
			case NOTHING -> Fate.NONE;
		};
	}

	/** The tale is over for {@code player}: she is let go where she belongs, and what comes of it begins. */
	private static void over(MinecraftServer server, ServerPlayer player, Her her, @Nullable Villager v) {
		boolean done = Tales.holds(player, null, "done:" + TALE), exposed = Tales.holds(player, null, "done:" + TALE + ":exposed");
		Fate fate = !done || exposed ? Fate.NONE : fate(told(player), Tales.holds(player, null, "done:" + TALE + ":read"));
		if (fate == Fate.STAYS) {
			if (v == null) {
				move(server, her, null, player.level(), player.blockPosition());
				return;
			}
			McaCompat.stopFollowing(v);
		} else if (!home(server, player, her, v) || v == null) {
			if (v == null) {
				move(server, her, null, player.level(), player.blockPosition());
			}
			return;
		}
		v.removeTag(TAG);
		if (exposed) {
			ServerLevel world = Factions.level(server);
			Map<String, Long> going = new HashMap<>(world.getAttachedOrElse(LEAVING, Map.of()));
			going.put(v.getUUID().toString(), Tales.day(world) + GONE_IN);
			world.setAttached(LEAVING, Map.copyOf(going));
		} else if (fate != Fate.NONE) {
			v.setAttached(AFTER, new After(fate.name(), player.getUUID()));
			AFTERS.add(v);
			if (fate == Fate.SHUNS) {
				McaCompat.hearts(v, player, LIED_HEARTS);
			}
		}
		player.removeAttached(HER);
	}

	private static void after(ServerLevel level, Villager v, int tick) {
		After after = v.getAttached(AFTER);
		if (after == null || level.getNearestPlayer(v, NEAR) == null) {
			return;
		}
		Fate fate = after.is();
		if (fate == Fate.STAYS || fate == Fate.BARE) {
			Gravitas.show(v, 60);
		}
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(after.player());
		if (fate == Fate.SHUNS) {
			if (player != null && player.level() == level && player.distanceTo(v) < NEAR) {
				Introductions.shunFor(player, v, 1200);
				if (player.distanceTo(v) < SAYS_NEAR * 1.5 && v.getNavigation().isDone()) {
					v.getNavigation().moveTo(v.getX() * 2.0 - player.getX(), v.getY(), v.getZ() * 2.0 - player.getZ(), 0.7);
				}
			}
			return;
		}
		if (fate == Fate.ASKS) {
			if (player != null && player.level() == level && player.distanceTo(v) < SAYS_NEAR && player.hasLineOfSight(v)) {
				Speech.tell(level, v, player, line("asks"), Speech.WHITE);
				v.setAttached(AFTER, new After(Fate.ASKED.name(), after.player()));
			}
			return;
		}
		if (fate == Fate.ASKED || tick - SAID.getOrDefault(v.getUUID(), -SAYS_GAP) < SAYS_GAP) {
			return;
		}
		boolean heard = fate == Fate.BRAVE ? !level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(SAYS_NEAR), Villager::isBaby).isEmpty()
			: level.getNearestPlayer(v, SAYS_NEAR) != null;
		if (heard) {
			SAID.put(v.getUUID(), tick);
			Speech.say(level, v, line(fate == Fate.STAYS ? "stays" : fate == Fate.BARE ? "bare" : "brave"), Speech.WHITE, 16.0);
		}
	}

	private static Component line(String key) {
		return Component.translatable("golden_hand.jaymoskingdoms." + key);
	}

	/** Those a town was told about pack up when their day comes. */
	private static void leaving(MinecraftServer server) {
		ServerLevel world = Factions.level(server);
		Map<String, Long> going = world.getAttached(LEAVING);
		if (going == null || going.isEmpty()) {
			return;
		}
		Map<String, Long> left = new HashMap<>(going);
		left.entrySet().removeIf(e -> Tales.day(world) >= e.getValue() && TaleAfter.leave(world, UUID.fromString(e.getKey())));
		if (left.size() != going.size()) {
			world.setAttached(LEAVING, Map.copyOf(left));
		}
	}

	/** (For the tests.) Who {@code player} found. */
	static Optional<UUID> of(ServerPlayer player) {
		return Optional.ofNullable(player.getAttached(HER)).map(Her::id);
	}
}
