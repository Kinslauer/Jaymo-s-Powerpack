package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.SmokerBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Territory occupation shifts and standing player-haven work orders:
 * <ul>
 * <li><b>Camp &amp; seat occupation and leader-fall world shifts:</b> when a hostile camp chief falls, the conqueror
 * gets a hail choice to claim and garrison the site as a forward outpost (facing a counter-siege wave to cement control),
 * hand it over to the nearest allied realm for an occupation bounty and garrison, or raze it into splinter road ambushes.</li>
 * <li><b>Standing work orders for hired folk at a player home or haven:</b> hired {@link Company} folk near a player's
 * home or supply chests run an ordered 5-chore priority queue (crops, hauling, cooking, anvil mending, perimeter watch),
 * configured directly on the follower or home lectern/supply chest with no slash commands.</li>
 * </ul>
 */
final class OutpostRule {
	static final int WORK_EVERY = 40, TERRITORY_EVERY = 100;
	/** How often a garrison looks about for a foe (ticks); how far round the seat it watches, and how far a man strays with none (blocks). */
	static final int GARRISON_EVERY = 20;
	static final double GARRISON_WATCH = 28.0, GARRISON_STRAY = 20.0;
	/** A hired-in spokesman, an ambush and a counter-siege last no longer than this (ticks). */
	static final long SPEAKER_TICKS = 20L * 60 * 3, RAID_TICKS = 20L * 60 * 5;
	static final String GUARD_TAG = "jaymoskingdoms.outpost_guard", COUNTER_TAG = "jaymoskingdoms.counter_raider";
	static final int HANDOVER_BOUNTY = 18;
	static final long COUNTER_ATTACK_DELAY = 24000L;
	static final long SPLINTER_DURATION = 24000L * 3;
	static final double WORK_RADIUS = 18.0, HOME_LEASH = 36.0;
	static final int LINES = 3;

	/** Default ordered chore priorities for a hired worker at home. */
	static final List<String> DEFAULT_ORDERS = List.of("crops", "haul", "cook", "mend", "watch");

	record OutpostSite(int id, String name, BlockPos seat, String state, String owner, int realmId, long counterAt,
		boolean counterDefeated, long splinterUntil) {
		static final Codec<OutpostSite> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("id").forGetter(OutpostSite::id),
			Codec.STRING.fieldOf("name").forGetter(OutpostSite::name),
			BlockPos.CODEC.fieldOf("seat").forGetter(OutpostSite::seat),
			Codec.STRING.fieldOf("state").forGetter(OutpostSite::state),
			Codec.STRING.optionalFieldOf("owner", "").forGetter(OutpostSite::owner),
			Codec.INT.optionalFieldOf("realm_id", -1).forGetter(OutpostSite::realmId),
			Codec.LONG.optionalFieldOf("counter_at", -1L).forGetter(OutpostSite::counterAt),
			Codec.BOOL.optionalFieldOf("counter_defeated", false).forGetter(OutpostSite::counterDefeated),
			Codec.LONG.optionalFieldOf("splinter_until", -1L).forGetter(OutpostSite::splinterUntil)
		).apply(i, OutpostSite::new));
	}

	static final AttachmentType<List<OutpostSite>> OUTPOSTS = AttachmentRegistry.create(
		JaymosKingdoms.id("captured_outposts"),
		builder -> builder.persistent(OutpostSite.CODEC.listOf()));

	/** Per player UUID: ordered list of enabled work-order task ids ("crops", "haul", "cook", "mend", "watch"). */
	static final AttachmentType<Map<String, List<String>>> WORK_ORDERS = AttachmentRegistry.create(
		JaymosKingdoms.id("haven_work_orders"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING.listOf())));

	private static final Map<UUID, Long> SPLINTER_COOLDOWN = new HashMap<>();

	private OutpostRule() {
	}

	static void register() {
		Identifier entityPhase = JaymosKingdoms.id("outpost_work_orders_talk");
		UseEntityCallback.EVENT.addPhaseOrdering(entityPhase, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(entityPhase, (player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp)
				|| !(world instanceof ServerLevel level) || !sp.isShiftKeyDown() || !sp.getMainHandItem().isEmpty()
				|| !(entity instanceof Villager v) || !v.isAlive() || !Company.ownedBy(v, sp)) {
				return InteractionResult.PASS;
			}
			openWorkOrdersMenu(level, sp, v);
			return InteractionResult.SUCCESS;
		});

		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp)
				|| !(world instanceof ServerLevel level) || !sp.isShiftKeyDown() || !sp.getMainHandItem().isEmpty()) {
				return InteractionResult.PASS;
			}
			BlockPos pos = hit.getBlockPos();
			Company.Roll roll = Company.roll(level.getServer(), sp.getStringUUID());
			boolean supplyChest = roll.supply().contains(pos.asLong());
			boolean homeLectern = level.getBlockState(pos).getBlock() instanceof LecternBlock && nearPlayerHome(level, sp, pos);
			if (!supplyChest && !homeLectern) {
				return InteractionResult.PASS;
			}
			Villager steward = level.getEntitiesOfClass(Villager.class, new AABB(pos).inflate(24.0),
				v -> v.isAlive() && Company.ownedBy(v, sp) && v.distanceTo(sp) <= Menus.REACH).stream().findFirst().orElse(null);
			if (steward != null) {
				openWorkOrdersMenu(level, sp, steward);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});

		ServerTickEvents.END_SERVER_TICK.register(OutpostRule::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SPLINTER_COOLDOWN.clear());
	}

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (tick % 5 == 3 && level.hasAttached(WORK_ORDERS)) {
			stepWorkOrders(server, level, tick);
		}
		if (tick % TERRITORY_EVERY == 41) {
			SPLINTER_COOLDOWN.values().removeIf(until -> now >= until);
			stepOutposts(server, level, now);
		}
		if (tick % GARRISON_EVERY == 11) {
			for (OutpostSite s : level.getAttachedOrElse(OUTPOSTS, List.of())) {
				if (s.state().endsWith("_garrison") && level.isPositionEntityTicking(s.seat())) {
					driveOutpostGarrison(level, s);
				}
			}
		}
	}

	// ---- 13. Capturing & garrisoning camps or towns, with leader-fall world shifts ---------------------------------

	static void leaderCaptured(ServerLevel level, ServerPlayer player, LivingEntity prisoner) {
		MinecraftServer server = level.getServer();
		for (Faction site : Factions.all(server)) {
			if (site.fallen() || site.leader().filter(prisoner.getUUID()::equals).isEmpty()) continue;
			if (site.type() == FactionType.BARBARIAN) {
				Camps.clearCamp(level, prisoner, site.id(), player);
			} else if (site.type().isRealm()) {
				Factions.update(server, site.id(), f -> f.withLeader(java.util.Optional.empty())
					.withSuccessionAt(level.getGameTime() + KingdomEvents.SUCCESSION_TICKS));
				Wardens.rulerFell(level, site);
				if (Wars.rulerFell(level, site, level.damageSources().playerAttack(player))) {
					Crowns.offerConquest(server, site, player);
				}
			}
			return;
		}
	}

	/** The crown service still decides who has a valid claim and consumes it exactly once. */
	static void offerTown(ServerLevel level, Faction town, ServerPlayer victor) {
		if (Menus.asking(victor) || victor.level() != level) return;
		Villager envoy = speaker(level, victor);
		if (envoy == null) return;
		Menus.ask(victor, envoy, Component.translatable("outpost.jaymoskingdoms.town.open", town.name()), List.of(
			Menus.Choice.of(Component.translatable("outpost.jaymoskingdoms.town.claim"), p -> {
				Faction current = Factions.get(level.getServer(), town.id());
				if (current != null) Crowns.claim(p, current);
			}),
			Menus.Choice.of(Component.translatable("outpost.jaymoskingdoms.town.wait"), p -> {})));
	}

	static void townClaimed(ServerLevel level, Faction town, ServerPlayer victor) {
		// The lord may claim from afar. Muster only once the seat is ticking again.
		recordSite(level, new OutpostSite(town.id(), town.name(), town.seat(), "muster",
			victor.getStringUUID(), town.id(), -1L, false, -1L));
	}

	static void campFell(ServerLevel level, Faction camp, @Nullable ServerPlayer killer) {
		long now = level.getGameTime();
		if (killer == null) {
			recordSite(level, new OutpostSite(camp.id(), camp.name(), camp.seat(), "splinter", "", -1, -1L, false, now + SPLINTER_DURATION));
			return;
		}
		// A live handover may happen far away at court. Let the victor return to the site to post guards.
		recordSite(level, new OutpostSite(camp.id(), camp.name(), camp.seat(), "awaiting", killer.getStringUUID(),
			-1, -1L, false, now + SPLINTER_DURATION));
	}

	private static @Nullable Villager speaker(ServerLevel level, ServerPlayer commander) {
		Villager envoy = level.getEntitiesOfClass(Villager.class, commander.getBoundingBox().inflate(Menus.REACH),
			v -> v.isAlive() && !Downed.isDowned(v) && v.distanceTo(commander) <= Menus.REACH && Company.ownedBy(v, commander)).stream().findFirst().orElse(null);
		if (envoy == null) {
			BlockPos spot = Construction.standable(level, commander.blockPosition().offset(2, 0, 2), 3);
			if (spot != null) {
				VillagerProfession job = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.NONE).value();
				if (McaCompat.visitor(level, Vec3.atBottomCenterOf(spot), job, false) instanceof Villager v) {
					// one of the commander's own for as long as the talk lasts
					FrontierCast.ready(v, "p:" + commander.getStringUUID(), SPEAKER_TICKS, false);
					FrontierCast.talkingTo(v, commander);
					FrontierCast.arm(v, EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
					FrontierCast.arm(v, EquipmentSlot.CHEST, new ItemStack(Items.CHAINMAIL_CHESTPLATE));
					envoy = v;
				}
			}
		}
		return envoy;
	}

	private static boolean offerCamp(ServerLevel level, OutpostSite camp, ServerPlayer commander) {
		Villager speaker = speaker(level, commander);
		if (speaker == null) return false;
		MinecraftServer server = level.getServer();
		Faction own = Factions.of(server, commander.getUUID());
		Faction ally = Factions.all(server).stream().filter(f -> f.type().isRealm() && !f.fallen()
			&& f.seat().distSqr(camp.seat()) <= 480.0 * 480.0
			&& (own != null ? own.id() != f.id() && Relations.between(own, f) == Relation.ALLIED
				: Reputation.get(commander, f.id()) >= 400))
			.min(Comparator.comparingDouble(f -> f.seat().distSqr(camp.seat()))).orElse(null);
		Component words = Component.translatable("outpost.jaymoskingdoms.fell.open", camp.name());
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable("outpost.jaymoskingdoms.fell.opt.garrison"), p -> {
			recordSite(level, new OutpostSite(camp.id(), camp.name(), camp.seat(), "player_garrison",
				p.getStringUUID(), -1, level.getGameTime() + COUNTER_ATTACK_DELAY, false, -1L));
			spawnGarrisonGuards(level, camp.seat(), 3, "p:" + p.getStringUUID());
			Speech.sayTo(level, speaker, p,
				Component.translatable("outpost.jaymoskingdoms.fell.garrisoned", camp.name()), Speech.YELLOW);
			level.playSound(null, camp.seat(), SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.8F, 1.0F);
		}));
		if (ally != null && !ally.fallen()) {
			long reward = Money.worth(HANDOVER_BOUNTY);
			choices.add(Menus.Choice.of(Component.translatable("outpost.jaymoskingdoms.fell.opt.ally", ally.name(), Money.text(ally, reward)), p -> {
				recordSite(level, new OutpostSite(camp.id(), camp.name(), camp.seat(), "ally_garrison",
					p.getStringUUID(), ally.id(), -1L, true, -1L));
				spawnGarrisonGuards(level, camp.seat(), 3, "f:" + ally.id());
				Money.pay(p, ally, reward);
				Reputation.change(p, ally, 20);
				Speech.sayTo(level, speaker, p,
					Component.translatable("outpost.jaymoskingdoms.fell.handed_over", ally.name()), Speech.YELLOW);
			}));
		}
		choices.add(Menus.Choice.of(Component.translatable("outpost.jaymoskingdoms.fell.opt.raze"), p -> {
			recordSite(level, new OutpostSite(camp.id(), camp.name(), camp.seat(), "splinter",
				p.getStringUUID(), -1, -1L, false, level.getGameTime() + SPLINTER_DURATION));
			Speech.sayTo(level, speaker, p,
				Component.translatable("outpost.jaymoskingdoms.fell.razed", camp.name()), Speech.WHITE);
		}));
		Menus.ask(commander, speaker, words, choices);
		return Menus.askedBy(commander, speaker);
	}

	private static void recordSite(ServerLevel level, OutpostSite site) {
		if ("player_garrison".equals(site.state()) || "ally_garrison".equals(site.state())) {
			Camps.CampData data = Camps.data(level.getServer(), site.id());
			if (data != null) Camps.putData(level.getServer(), site.id(), data.withRot(List.of(), level.getGameTime()));
		}
		List<OutpostSite> next = new ArrayList<>(level.getAttachedOrElse(OUTPOSTS, List.of()));
		next.removeIf(s -> s.id() == site.id());
		next.add(site);
		level.setAttached(OUTPOSTS, List.copyOf(next));
	}

	/** {@code count} guards for the outpost at {@code seat}, on {@code side} ({@link Comrades#side}): its lord's, or the realm's it was given to. */
	private static void spawnGarrisonGuards(ServerLevel level, BlockPos seat, int count, String side) {
		VillagerProfession job = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.NONE).value();
		for (int i = 0; i < count; i++) {
			BlockPos spot = Construction.standable(level, seat.offset((i - 1) * 2, 0, i % 2 == 0 ? 2 : -2), 3);
			if (spot == null) {
				continue;
			}
			if (McaCompat.visitor(level, Vec3.atBottomCenterOf(spot), job, false) instanceof VillagerEntityMCA g) {
				FrontierCast.ready(g, side, FrontierCast.STAYS, false);
				g.addTag(GUARD_TAG);
				g.addTag("jaymospowers_downable");
				g.setHomeTo(seat, 22);
				AttributeInstance hp = g.getAttribute(Attributes.MAX_HEALTH);
				if (hp != null) {
					hp.setBaseValue(32.0);
					g.setHealth(32.0F);
				}
				AttributeInstance dmg = g.getAttribute(Attributes.ATTACK_DAMAGE);
				if (dmg != null) {
					dmg.setBaseValue(5.5);
				}
				if (i != 2 || !McaBridge.toBow(g)) {
					FrontierCast.arm(g, EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
				}
				FrontierCast.arm(g, EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
				FrontierCast.arm(g, EquipmentSlot.HEAD, new ItemStack(Items.CHAINMAIL_HELMET));
			}
		}
	}

	private static void stepOutposts(MinecraftServer server, ServerLevel level, long now) {
		List<OutpostSite> sites = level.getAttachedOrElse(OUTPOSTS, List.of());
		if (sites.isEmpty()) {
			return;
		}
		boolean changed = false;
		List<OutpostSite> next = new ArrayList<>(sites.size());
		for (OutpostSite s : sites) {
			if ("awaiting".equals(s.state())) {
				ServerPlayer victor = server.getPlayerList().getPlayer(UUID.fromString(s.owner()));
				if (now < s.splinterUntil() && (victor == null || victor.level() != level || !victor.isAlive() || victor.isSpectator()
					|| Downed.isDowned(victor) || Menus.asking(victor) || !level.isPositionEntityTicking(s.seat())
					|| victor.blockPosition().distSqr(s.seat()) > 36.0 * 36.0 || !offerCamp(level, s, victor))) {
					next.add(s);
					continue;
				}
				// No answer leaves the remnants on the road. A choice replaces this entry.
				next.add(new OutpostSite(s.id(), s.name(), s.seat(), "splinter", s.owner(), -1, -1L, false, now + SPLINTER_DURATION));
				changed = true;
				continue;
			}
			if ("splinter".equals(s.state())) {
				if (now >= s.splinterUntil()) {
					changed = true;
					continue;
				}
				trySpawnSplinterAmbush(level, s, now);
				next.add(s);
				continue;
			}
			if (level.isPositionEntityTicking(s.seat())) {
				if ("muster".equals(s.state())) {
					spawnGarrisonGuards(level, s.seat(), 3, "p:" + s.owner());
					next.add(new OutpostSite(s.id(), s.name(), s.seat(), "player_garrison", s.owner(), s.realmId(),
						now + COUNTER_ATTACK_DELAY, false, -1L));
					changed = true;
					continue;
				}
				if ("player_garrison".equals(s.state()) && !s.counterDefeated() && s.counterAt() > 0 && now >= s.counterAt()) {
					ServerPlayer near = level.getNearestPlayer(s.seat().getX(), s.seat().getY(), s.seat().getZ(), 72.0, false) instanceof ServerPlayer p ? p : null;
					if (near != null) {
						launchCounterSiege(level, s, near);
						next.add(new OutpostSite(s.id(), s.name(), s.seat(), s.state(), s.owner(), s.realmId(), -1L, true, -1L));
						changed = true;
						continue;
					}
				}
			}
			next.add(s);
		}
		if (changed) {
			level.setAttached(OUTPOSTS, List.copyOf(next));
		}
	}

	/** The garrison's men are set on whatever threatens the place (they fight as any MCA guard does), and drift back once it's quiet. */
	private static void driveOutpostGarrison(ServerLevel level, OutpostSite site) {
		AABB area = new AABB(site.seat()).inflate(GARRISON_WATCH);
		List<Villager> guards = level.getEntitiesOfClass(Villager.class, area,
			v -> v.isAlive() && !Downed.isDowned(v) && v.entityTags().contains(GUARD_TAG));
		if (guards.isEmpty()) {
			return;
		}
		List<Mob> threats = level.getEntitiesOfClass(Mob.class, area,
			m -> m.isAlive() && !Downed.isDowned(m) && (m instanceof Enemy && !(m instanceof Villager) || m.entityTags().contains(COUNTER_TAG)));
		for (Villager g : guards) {
			if (Comrades.target(g) != null || Comrades.busy(g)) {
				continue;
			}
			Mob threat = threats.stream().filter(g::canAttack).min(Comparator.comparingDouble(g::distanceToSqr)).orElse(null);
			if (threat != null) {
				Comrades.aim(g, threat);
			} else if (g.distanceToSqr(Vec3.atCenterOf(site.seat())) > GARRISON_STRAY * GARRISON_STRAY) {
				g.getNavigation().moveTo(site.seat().getX() + 0.5, site.seat().getY(), site.seat().getZ() + 0.5, 1.0);
			}
		}
	}

	private static void launchCounterSiege(ServerLevel level, OutpostSite site, ServerPlayer defender) {
		VillagerProfession job = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.NONE).value();
		RandomSource random = level.getRandom();
		String side = FrontierCast.newSide();
		for (int i = 0; i < 4; i++) {
			double angle = (Math.PI * 2.0 * i) / 4.0;
			BlockPos col = site.seat().offset((int)Math.round(Math.cos(angle) * 26.0), 0, (int)Math.round(Math.sin(angle) * 26.0));
			if (!level.isPositionEntityTicking(col)) {
				continue;
			}
			BlockPos spot = Construction.standable(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col), 3);
			if (spot != null && McaCompat.visitor(level, Vec3.atBottomCenterOf(spot), job, false) instanceof VillagerEntityMCA r) {
				FrontierCast.ready(r, side, RAID_TICKS, true);
				FrontierCast.turnRaider(r);
				r.addTag(COUNTER_TAG);
				r.addTag("jaymospowers_downable");
				FrontierCast.arm(r, EquipmentSlot.MAINHAND, new ItemStack(i % 2 == 0 ? Items.IRON_AXE : Items.IRON_SWORD));
				FrontierCast.arm(r, EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
				FrontierCast.arm(r, EquipmentSlot.HEAD, new ItemStack(Bandits.MASK != null ? Bandits.MASK : Items.LEATHER_HELMET));
				FrontierCast.fight(r, defender);
				if (i == 0) {
					Speech.say(level, r,
						Component.translatable("outpost.jaymoskingdoms.counter.shout." + random.nextInt(LINES)), Speech.RED, 28.0);
				}
			}
		}
		level.playSound(null, site.seat(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 1.5F, 0.9F);
		defender.sendOverlayMessage(Component.translatable("outpost.jaymoskingdoms.counter.alert", site.name()).withStyle(ChatFormatting.RED));
	}

	private static void trySpawnSplinterAmbush(ServerLevel level, OutpostSite site, long now) {
		for (ServerPlayer player : level.players()) {
			if (!player.isAlive() || player.isCreative() || player.isSpectator() || Downed.isDowned(player)) {
				continue;
			}
			double dSqr = player.distanceToSqr(Vec3.atCenterOf(site.seat()));
			if (dSqr < 45.0 * 45.0 || dSqr > 190.0 * 190.0 || now < SPLINTER_COOLDOWN.getOrDefault(player.getUUID(), 0L)) {
				continue;
			}
			if (level.getRandom().nextFloat() >= 0.08F) {
				continue;
			}
			SPLINTER_COOLDOWN.put(player.getUUID(), now + 20L * 60 * 6);
			VillagerProfession job = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.NONE).value();
			String side = FrontierCast.newSide();
			for (int i = 0; i < 2; i++) {
				BlockPos col = player.blockPosition().offset(i == 0 ? 18 : -16, 0, 16);
				if (!level.isPositionEntityTicking(col)) {
					continue;
				}
				BlockPos spot = Construction.standable(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col), 3);
				if (spot != null && McaCompat.visitor(level, Vec3.atBottomCenterOf(spot), job, false) instanceof VillagerEntityMCA r) {
					FrontierCast.ready(r, side, RAID_TICKS, true);
					FrontierCast.turnRaider(r);
					r.addTag("jaymospowers_downable");
					FrontierCast.arm(r, EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
					FrontierCast.arm(r, EquipmentSlot.HEAD, new ItemStack(Bandits.BANDANA != null ? Bandits.BANDANA : Items.LEATHER_HELMET));
					FrontierCast.fight(r, player);
					if (i == 0) {
						Speech.say(level, r,
							Component.translatable("outpost.jaymoskingdoms.splinter.shout." + level.getRandom().nextInt(LINES), site.name()),
							Speech.RED, 22.0);
					}
				}
			}
		}
	}

	// ---- 14. Standing work orders for hired folk at a player home or haven -----------------------------------------

	private static boolean nearPlayerHome(ServerLevel level, ServerPlayer player, BlockPos pos) {
		BlockPos home = TavernLife.findPlayerHome(level, player);
		return home != null && home.distSqr(pos) <= HOME_LEASH * HOME_LEASH;
	}

	static List<String> ordersOf(ServerLevel level, UUID owner) {
		List<String> saved = level.getAttachedOrElse(WORK_ORDERS, Map.of()).get(owner.toString());
		return saved == null || saved.isEmpty() ? DEFAULT_ORDERS : saved;
	}

	private static void setOrders(ServerLevel level, UUID owner, List<String> orders) {
		Map<String, List<String>> all = new HashMap<>(level.getAttachedOrElse(WORK_ORDERS, Map.of()));
		all.put(owner.toString(), List.copyOf(orders));
		level.setAttached(WORK_ORDERS, Map.copyOf(all));
	}

	private static void openWorkOrdersMenu(ServerLevel level, ServerPlayer player, Villager worker) {
		List<String> cur = new ArrayList<>(ordersOf(level, player.getUUID()));
		boolean assigned = level.getAttachedOrElse(WORK_ORDERS, Map.of()).containsKey(player.getStringUUID());
		String summary = cur.stream()
			.map(id -> Component.translatable("work_orders.jaymoskingdoms.task." + id).getString())
			.reduce((a, b) -> a + " -> " + b).orElse("");
		Component words = Component.translatable("work_orders.jaymoskingdoms.menu.open", summary);
		List<Menus.Choice> choices = new ArrayList<>();
		for (String task : DEFAULT_ORDERS) {
			if ("watch".equals(task)) {
				continue;
			}
			boolean on = cur.contains(task);
			Component label = Component.translatable(on ? "work_orders.jaymoskingdoms.menu.top_or_off" : "work_orders.jaymoskingdoms.menu.enable",
				Component.translatable("work_orders.jaymoskingdoms.task." + task));
			choices.add(Menus.Choice.of(label, p -> {
				List<String> updated = new ArrayList<>(ordersOf(level, p.getUUID()));
				if (updated.contains(task)) {
					if (updated.getFirst().equals(task)) {
						updated.remove(task);
					} else {
						updated.remove(task);
						updated.addFirst(task);
					}
				} else {
					updated.addFirst(task);
				}
				if (!updated.contains("watch")) {
					updated.add("watch");
				}
				setOrders(level, p.getUUID(), updated);
				openWorkOrdersMenu(level, p, worker);
			}));
		}
		choices.add(Menus.Choice.of(Component.translatable(assigned ? "work_orders.jaymoskingdoms.menu.reset" : "work_orders.jaymoskingdoms.menu.assign"), p -> {
			setOrders(level, p.getUUID(), DEFAULT_ORDERS);
			Speech.sayTo(level, worker, p, Component.translatable("work_orders.jaymoskingdoms.ack"), Speech.YELLOW);
		}));
		choices.add(Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.opt.leave"), p -> {
		}));
		Menus.askNow(player, worker, words, List.of(), choices);
	}

	private static void stepWorkOrders(MinecraftServer server, ServerLevel level, int tick) {
		if (Company.LOADED.isEmpty()) {
			return;
		}
		for (Villager worker : List.copyOf(Company.LOADED.values())) {
			if (Math.floorMod(worker.getId(), WORK_EVERY / 5) != (tick % WORK_EVERY) / 5
				|| !worker.isAlive() || worker.isRemoved() || worker.level() != level || Downed.isDowned(worker) || worker.isSleeping()) {
				continue;
			}
			Company.Soldier s = worker.getAttached(Company.SOLDIER);
			if (s == null || !level.getAttachedOrElse(WORK_ORDERS, Map.of()).containsKey(s.owner())) {
				continue;
			}
			UUID ownerId;
			try {
				ownerId = UUID.fromString(s.owner());
			} catch (IllegalArgumentException e) {
				continue;
			}
			// Drop chores immediately if any enemy is nearby!
			if (!level.getEntitiesOfClass(Mob.class, worker.getBoundingBox().inflate(18.0),
				m -> m.isAlive() && m instanceof Enemy && !(m instanceof Villager)).isEmpty()) {
				continue;
			}
			List<Container> stores = findWorkerStores(server, level, ownerId, worker.blockPosition());
			ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
			BlockPos home = owner != null ? TavernLife.findPlayerHome(level, owner) : null;
			if (stores.isEmpty() && (home == null || worker.blockPosition().distSqr(home) > HOME_LEASH * HOME_LEASH)) {
				continue;
			}
			// Skip if actively following the owner out on the road far from home
			if (owner != null && owner.level() == level && home != null
				&& owner.blockPosition().distSqr(home) > HOME_LEASH * HOME_LEASH && worker.distanceToSqr(owner) < 20.0 * 20.0) {
				continue;
			}
			for (String task : ordersOf(level, ownerId)) {
				if (runWorkTask(level, worker, ownerId, task, stores, home)) {
					break;
				}
			}
		}
	}

	private static List<Container> findWorkerStores(MinecraftServer server, ServerLevel level, UUID ownerId, BlockPos around) {
		List<Container> out = new ArrayList<>();
		Company.Roll roll = Company.roll(server, ownerId.toString());
		for (long packed : roll.supply()) {
			BlockPos pos = BlockPos.of(packed);
			if (pos.distSqr(around) <= HOME_LEASH * HOME_LEASH && level.isPositionEntityTicking(pos)) {
				BlockEntity be = level.getBlockEntity(pos);
				if (be instanceof Container c) {
					out.add(c);
				}
			}
		}
		return out;
	}

	private static boolean runWorkTask(ServerLevel level, Villager worker, UUID owner, String task, List<Container> stores, @Nullable BlockPos home) {
		return switch (task) {
			case "crops" -> doTendCrops(level, worker, owner, stores);
			case "haul" -> doHaulDrops(level, worker, stores);
			case "cook" -> doCookStores(level, worker, stores);
			case "mend" -> doMendGear(level, worker, stores);
			default -> {
				if (home != null && worker.blockPosition().distSqr(home) <= HOME_LEASH * HOME_LEASH
					&& worker.distanceToSqr(Vec3.atCenterOf(home)) > WORK_RADIUS * WORK_RADIUS) {
					worker.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.9);
				}
				yield true;
			}
		};
	}

	/**
	 * Whether the crop at {@code pos} is {@code owner}'s to reap: one they planted, or on their own homestead. Not one another
	 * player planted, or on another's homestead; and on a settlement's ground nothing else, unless they wear its crown.
	 * {@code townland} keeps the answer for a settlement's ground by chunk while one worker looks about.
	 */
	private static boolean mayReap(ServerLevel level, UUID owner, BlockPos pos, BlockState state, Map<Long, Boolean> townland) {
		UUID planter = Placed.placer(level, pos, state);
		if (planter != null) {
			return planter.equals(owner);
		}
		UUID holder = Homesteads.ownerAt(level, pos);
		if (holder != null) {
			return holder.equals(owner);
		}
		return townland.computeIfAbsent(ChunkPos.pack(pos), c -> {
			Faction law = Theft.lawAt(level, pos);
			return law == null || Crowns.rules(level.getServer(), law, owner);
		});
	}

	private static boolean doTendCrops(ServerLevel level, Villager worker, UUID owner, List<Container> stores) {
		BlockPos base = worker.blockPosition();
		Map<Long, Boolean> townland = new HashMap<>();
		for (BlockPos p : BlockPos.betweenClosed(base.offset(-10, -2, -10), base.offset(10, 2, 10))) {
			if (!level.isLoaded(p)) continue;
			BlockState state = level.getBlockState(p);
			if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state) && mayReap(level, owner, p, state, townland)) {
				BlockPos target = p.immutable();
				if (worker.distanceToSqr(Vec3.atCenterOf(target)) > 6.25) {
					worker.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 0.95);
					return true;
				}
				List<ItemStack> drops = Block.getDrops(state, level, target, null, worker, new ItemStack(Items.IRON_HOE));
				level.setBlock(target, crop.getStateForAge(0), 3);
				worker.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, target, SoundEvents.CROP_BREAK, SoundSource.BLOCKS, 0.7F, 1.0F);
				boolean replanted = false;
				for (ItemStack d : drops) {
					if (!replanted && (d.is(Items.WHEAT_SEEDS) || d.is(Items.CARROT) || d.is(Items.POTATO) || d.is(Items.BEETROOT_SEEDS))) {
						d.shrink(1);
						replanted = true;
					}
					if (!d.isEmpty()) {
						depositToStores(stores, level, target, d);
					}
				}
				return true;
			}
		}
		return false;
	}

	private static boolean doHaulDrops(ServerLevel level, Villager worker, List<Container> stores) {
		if (stores.isEmpty()) {
			return false;
		}
		ItemEntity drop = level.getEntitiesOfClass(ItemEntity.class, worker.getBoundingBox().inflate(14.0),
			e -> e.isAlive() && !e.hasPickUpDelay() && !e.getItem().isEmpty()).stream()
			.min(Comparator.comparingDouble(e -> e.distanceToSqr(worker))).orElse(null);
		if (drop == null) {
			return false;
		}
		if (worker.distanceToSqr(drop) > 5.0) {
			worker.getNavigation().moveTo(drop, 1.0);
			return true;
		}
		ItemStack stack = drop.getItem().copy();
		ItemStack rem = putIntoContainers(stores, stack);
		if (rem.getCount() < drop.getItem().getCount()) {
			worker.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			if (rem.isEmpty()) {
				drop.discard();
			} else {
				drop.setItem(rem);
			}
			return true;
		}
		return false;
	}

	private static final Map<Item, Item> RECIPES = Map.of(
			Items.BEEF, Items.COOKED_BEEF,
			Items.PORKCHOP, Items.COOKED_PORKCHOP,
			Items.MUTTON, Items.COOKED_MUTTON,
			Items.CHICKEN, Items.COOKED_CHICKEN,
			Items.COD, Items.COOKED_COD,
			Items.SALMON, Items.COOKED_SALMON,
			Items.POTATO, Items.BAKED_POTATO
		);

	private static boolean doCookStores(ServerLevel level, Villager worker, List<Container> stores) {
		if (stores.isEmpty()) {
			return false;
		}
		boolean ready = false;
		for (Container c : stores) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack stack = c.getItem(i);
				if (RECIPES.containsKey(stack.getItem()) || stack.is(Items.WHEAT) && countInContainer(c, Items.WHEAT) >= 3) {
					ready = true;
					break;
				}
			}
			if (ready) break;
		}
		if (!ready) return false;
		BlockPos heat = findNearbyBlock(level, worker.blockPosition(), 12, state -> {
			Block b = state.getBlock();
			return b instanceof CampfireBlock && state.getValueOrElse(CampfireBlock.LIT, false)
				|| b instanceof SmokerBlock || b instanceof FurnaceBlock;
		});
		if (heat == null) {
			return false;
		}
		for (Container c : stores) {
			for (int slot = 0; slot < c.getContainerSize(); slot++) {
				ItemStack s = c.getItem(slot);
				Item cooked = RECIPES.get(s.getItem());
				if (cooked != null && !s.isEmpty()) {
					if (worker.distanceToSqr(Vec3.atCenterOf(heat)) > 6.25) {
						worker.getNavigation().moveTo(heat.getX() + 0.5, heat.getY(), heat.getZ() + 0.5, 0.95);
						return true;
					}
					s.shrink(1);
					c.setChanged();
					worker.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, heat, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 0.8F, 1.1F);
					depositToStores(stores, level, heat, new ItemStack(cooked));
					return true;
				}
			}
			// Bake 3 wheat into bread
			int wheat = countInContainer(c, Items.WHEAT);
			if (wheat >= 3) {
				if (worker.distanceToSqr(Vec3.atCenterOf(heat)) > 6.25) {
					worker.getNavigation().moveTo(heat.getX() + 0.5, heat.getY(), heat.getZ() + 0.5, 0.95);
					return true;
				}
				takeFromContainer(c, Items.WHEAT, 3);
				worker.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				depositToStores(stores, level, heat, new ItemStack(Items.BREAD));
				return true;
			}
		}
		return false;
	}

	private static boolean doMendGear(ServerLevel level, Villager worker, List<Container> stores) {
		ItemStack damaged = findDamagedEquipment(worker);
		if (damaged == null || stores.isEmpty()) {
			return false;
		}
		Container ironBox = stores.stream().filter(c -> countInContainer(c, Items.IRON_INGOT) > 0 || countInContainer(c, Items.LEATHER) > 0)
			.findFirst().orElse(null);
		if (ironBox == null) {
			return false;
		}
		BlockPos anvil = findNearbyBlock(level, worker.blockPosition(), 12, state -> state.getBlock() instanceof AnvilBlock);
		if (anvil == null) return false;
		if (worker.distanceToSqr(Vec3.atCenterOf(anvil)) > 6.25) {
			worker.getNavigation().moveTo(anvil.getX() + 0.5, anvil.getY(), anvil.getZ() + 0.5, 0.95);
			return true;
		}
		if (!takeFromContainer(ironBox, Items.IRON_INGOT, 1)) {
			takeFromContainer(ironBox, Items.LEATHER, 1);
		}
		damaged.setDamageValue(Math.max(0, damaged.getDamageValue() - Math.max(25, damaged.getMaxDamage() / 3)));
		worker.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, anvil, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.65F, 1.1F);
		return true;
	}

	private static @Nullable ItemStack findDamagedEquipment(Villager worker) {
		for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.MAINHAND, EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			ItemStack s = worker.getItemBySlot(slot);
			if (!s.isEmpty() && s.isDamageableItem() && s.getDamageValue() > s.getMaxDamage() / 5) {
				return s;
			}
		}
		return null;
	}

	private static @Nullable BlockPos findNearbyBlock(ServerLevel level, BlockPos center, int r, java.util.function.Predicate<BlockState> test) {
		for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -2, -r), center.offset(r, 3, r))) {
			if (level.isLoaded(p) && test.test(level.getBlockState(p))) {
				return p.immutable();
			}
		}
		return null;
	}

	private static int countInContainer(Container c, Item item) {
		int n = 0;
		for (int i = 0; i < c.getContainerSize(); i++) {
			ItemStack s = c.getItem(i);
			if (s.is(item)) {
				n += s.getCount();
			}
		}
		return n;
	}

	private static boolean takeFromContainer(Container c, Item item, int count) {
		if (countInContainer(c, item) < count) {
			return false;
		}
		int left = count;
		for (int i = 0; i < c.getContainerSize() && left > 0; i++) {
			ItemStack s = c.getItem(i);
			if (s.is(item)) {
				int t = Math.min(left, s.getCount());
				s.shrink(t);
				left -= t;
			}
		}
		c.setChanged();
		return true;
	}

	private static void depositToStores(List<Container> stores, ServerLevel level, BlockPos fallbackPos, ItemStack stack) {
		ItemStack rem = putIntoContainers(stores, stack);
		if (!rem.isEmpty()) {
			Block.popResource(level, fallbackPos.above(), rem);
		}
	}

	private static ItemStack putIntoContainers(List<Container> stores, ItemStack stack) {
		ItemStack rem = stack.copy();
		for (Container c : stores) {
			for (int i = 0; i < c.getContainerSize() && !rem.isEmpty(); i++) {
				if (!c.canPlaceItem(i, rem)) continue;
				ItemStack cur = c.getItem(i);
				if (!cur.isEmpty() && !ItemStack.isSameItemSameComponents(cur, rem)) continue;
				int add = Math.min(rem.getCount(), c.getMaxStackSize(rem) - cur.getCount());
				if (add <= 0) continue;
				if (cur.isEmpty()) {
					c.setItem(i, rem.split(add));
				} else {
					cur.grow(add);
					rem.shrink(add);
				}
				c.setChanged();
			}
		}
		return rem;
	}
}
