package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.Patrons;
import com.jaymoskingdoms.player.faith.RealmFaiths;
import com.jaymoskingdoms.player.skills.AttributePractice;
import com.jaymoskingdoms.player.skills.Presence;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Road triage, shopkeeper hours and thief memory, and player-home delegations:
 * <ul>
 * <li><b>Passing patrol triage &amp; bandage gratitude:</b> passing friendly guards, road traders and clerics bind bleeding
 * cuts and lift downed travellers once immediate hostiles clear; players who bandage wounded road NPCs earn lasting
 * gratitude, reward pouches and merchant goodwill.</li>
 * <li><b>Shopkeeper hours, thief bans &amp; regular bulk haggling:</b> shopkeepers warn lingering strangers at closing time
 * (escalating to {@link Trespass}), bar cutpockets and stolen-goods fences from their counters until restitution is paid,
 * and offer bulk-lot haggling to trusted high-reputation regulars.</li>
 * <li><b>Tax collectors, faith inspectors &amp; camp tribute envoys at player homes:</b> living inside or bordering a
 * realm or camp eventually draws a delegation to the door with hail choices and real enforcement or raid consequences.</li>
 * </ul>
 */
final class Frontierfolk {
	static final int TRIAGE_EVERY = 20, SHOP_EVERY = 40, ENVOY_EVERY = 400;
	static final double TRIAGE_RANGE = 18.0, THREAT_CLEAR_RANGE = 12.0;
	static final long CLOSING_FROM = 12600L, CLOSING_TO = 23200L, CLOSING_GRACE_TICKS = 20L * 15;
	static final int RESTITUTION_COINS = 6, TAX_BASE_COINS = 6, ALMS_COINS = 3, TRIBUTE_COINS = 8, TRIBUTE_FOOD = 6;
	static final int HAGGLE_REP = 140;
	static final long ENVOY_GAP_DAYS = 4L;
	/** How long a realm hunts one who defied its collectors or its clergy (ticks): a day. */
	static final long DEFIANCE_TICKS = 24000L;
	/** The longest a door delegation stays about (ticks). */
	static final long ENVOY_STAY_TICKS = 20L * 60 * 5;
	static final double HOME_VISIT_NEAR = 32.0, ENVOY_SPAWN_MIN = 22.0, ENVOY_SPAWN_MAX = 32.0;
	static final int LINES = 3;

	/** Villager attachment: player UUIDs who bandaged them on the road -> last reward day (-1 if thank-you pouch still due). */
	static final AttachmentType<Map<String, Long>> TRIAGE_DEBT = AttachmentRegistry.create(
		JaymosKingdoms.id("triage_debt"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** Villager attachment: player UUIDs barred from this shopkeeper's counter for theft/stolen goods -> day barred. */
	static final AttachmentType<Map<String, Long>> BARRED_CUSTOMERS = AttachmentRegistry.create(
		JaymosKingdoms.id("barred_customers"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** Overworld attachment: player UUID -> last Overworld day a door delegation visited their home. */
	static final AttachmentType<Map<String, Long>> HOME_VISITS = AttachmentRegistry.create(
		JaymosKingdoms.id("home_envoy_visits"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	/** Overworld attachment: player UUID -> unpaid tax strike count with nearby realm. */
	static final AttachmentType<Map<String, Integer>> TAX_ARREARS = AttachmentRegistry.create(
		JaymosKingdoms.id("home_tax_arrears"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	private record ActiveTriage(Mob medic, LivingEntity patient, long startedAt, int ticks) {
	}

	private record ClosingWarn(UUID shopkeeper, long warnedAt) {
	}

	private record EnvoyVisit(String kind, UUID player, Mob envoy, List<Mob> escort, int factionId, BlockPos home, long spawnedAt, boolean hailed) {
	}

	private static final Map<UUID, ActiveTriage> TRIAGING = new HashMap<>();
	private static final Map<UUID, ClosingWarn> CLOSING_WARNS = new HashMap<>();
	private static final Map<String, Long> HAGGLED_DAY = new HashMap<>();
	private static final List<EnvoyVisit> ENVOYS = new ArrayList<>();

	private Frontierfolk() {
	}

	static void register() {
		Identifier phase = JaymosKingdoms.id("frontierfolk_use");
		UseEntityCallback.EVENT.addPhaseOrdering(phase, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(phase, (player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp)
				|| !(world instanceof ServerLevel level) || sp.isSpectator() || !(entity instanceof Villager v) || !v.isAlive()) {
				return InteractionResult.PASS;
			}
			// 10b. Player bandaging a wounded or downed stranger on the road
			ItemStack held = sp.getMainHandItem();
			if (isBandageMaterial(held) && needsPlayerBandage(v)) {
				applyPlayerBandage(level, sp, v, held);
				return InteractionResult.SUCCESS;
			}
			if (Downed.isDowned(v)) {
				return InteractionResult.PASS;
			}
			// 10c. Thank-you gift pouch the next time you meet someone whose wounds you bound
			Map<String, Long> debts = v.getAttachedOrElse(TRIAGE_DEBT, Map.of());
			Long debtState = debts.get(sp.getStringUUID());
			long today = level.getGameTime() / 24000L;
			if (debtState != null && debtState < 0L && -debtState < today) {
				deliverTriageGratitude(level, sp, v, debts, today);
				return InteractionResult.SUCCESS;
			}
			// 11b. Shopkeeper thief memory & night closing refusal (a hand going for their pocket from behind is Pickpocket's)
			if (isMerchantVillager(v) && !Pickpocket.poised(sp, v)) {
				if (recordOrCheckThiefBan(level, sp, v)) {
					offerRestitutionHail(level, sp, v);
					return InteractionResult.SUCCESS;
				}
				long clock = Math.floorMod(level.getOverworldClockTime(), 24000L);
				ClosingWarn warn = CLOSING_WARNS.get(sp.getUUID());
				if (clock >= CLOSING_FROM && clock <= CLOSING_TO && warn != null && warn.shopkeeper.equals(v.getUUID())
					&& level.getGameTime() - warn.warnedAt >= CLOSING_GRACE_TICKS) {
					Speech.sayTo(level, v, sp,
						Component.translatable("frontier.jaymoskingdoms.shop.closed_shut." + level.getRandom().nextInt(LINES)), Speech.RED);
					return InteractionResult.SUCCESS;
				}
				// 11c. Sneak + empty-hand talk to a merchant as a high-rep regular (or triage lifesaver) opens bulk haggling
				if (sp.isShiftKeyDown() && held.isEmpty() && qualifiesForBulkHaggle(level, sp, v)) {
					openBulkHaggle(level, sp, v, today);
					return InteractionResult.SUCCESS;
				}
			}
			return InteractionResult.PASS;
		});

		ServerTickEvents.END_SERVER_TICK.register(Frontierfolk::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			CLOSING_WARNS.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TRIAGING.clear();
			CLOSING_WARNS.clear();
			HAGGLED_DAY.clear();
			ENVOYS.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (tick % TRIAGE_EVERY == 9) {
			stepPatrolTriage(server, level, now);
			stepEnvoys(server, level, now);
		}
		if (tick % SHOP_EVERY == 17) {
			stepShopkeepers(server, level, now);
		}
		if (tick % ENVOY_EVERY == 53) {
			for (ServerPlayer player : level.players()) {
				if (player.isAlive() && !player.isCreative() && !player.isSpectator() && !Downed.isDowned(player)) {
					considerHomeEnvoy(server, level, player, now);
				}
			}
		}
	}

	// ---- 10. Passing patrol triage & gratitude for bandaging strangers ---------------------------------------------

	private static void stepPatrolTriage(MinecraftServer server, ServerLevel level, long now) {
		for (Iterator<ActiveTriage> it = TRIAGING.values().iterator(); it.hasNext();) {
			ActiveTriage t = it.next();
			if (!t.medic.isAlive() || Downed.isDowned(t.medic) || !t.patient.isAlive() || !Downed.isDowned(t.patient)
				|| now - t.startedAt > 20L * 25 || hasHostileNear(level, t.patient, THREAT_CLEAR_RANGE)) {
				t.medic.setShiftKeyDown(false);
				it.remove();
				continue;
			}
			if (t.medic.distanceToSqr(t.patient) > 5.0) {
				t.medic.setShiftKeyDown(false);
				t.medic.getNavigation().moveTo(t.patient, 1.1);
				continue;
			}
			t.medic.getNavigation().stop();
			t.medic.getLookControl().setLookAt(t.patient, 30.0F, 30.0F);
			t.medic.setShiftKeyDown(true);
			t.medic.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			t.patient.addTag(Downed.BANDAGED_TAG);
			int nextTicks = t.ticks + TRIAGE_EVERY;
			if (nextTicks >= 60) {
				t.medic.setShiftKeyDown(false);
				t.patient.addTag("jaymospowers_revive");
				t.patient.setHealth(Math.max(6.0F, t.patient.getHealth()));
				level.playSound(null, t.patient.blockPosition(), SoundEvents.WOOL_PLACE, SoundSource.NEUTRAL, 0.8F, 1.1F);
				if (t.patient instanceof ServerPlayer sp) {
					Speech.sayTo(level, t.medic, sp,
						Component.translatable("frontier.jaymoskingdoms.triage.revived." + level.getRandom().nextInt(LINES)), Speech.YELLOW);
				}
				it.remove();
			} else {
				TRIAGING.put(t.patient.getUUID(), new ActiveTriage(t.medic, t.patient, t.startedAt, nextTicks));
			}
		}

		for (ServerPlayer player : level.players()) {
			if (!player.isAlive() || player.isSpectator()) {
				continue;
			}
			if (Downed.isDowned(player) && !TRIAGING.containsKey(player.getUUID()) && !PowersCompat.isCarried(player)
				&& !hasHostileNear(level, player, THREAT_CLEAR_RANGE)) {
				Mob medic = findPassingSamaritan(server, level, player);
				if (medic != null) {
					TRIAGING.put(player.getUUID(), new ActiveTriage(medic, player, now, 0));
					Speech.sayTo(level, medic, player,
						Component.translatable("frontier.jaymoskingdoms.triage.coming." + level.getRandom().nextInt(LINES)), Speech.WHITE);
				}
			}
			// Also let passing patrols triage downed non-hostile villagers on the road nearby
			for (Villager fallen : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(TRIAGE_RANGE),
				v -> v.isAlive() && !v.isBaby() && Downed.isDowned(v) && !TRIAGING.containsKey(v.getUUID())
					&& !FieldMedics.claimed(v) && !Downed.tended(v))) {
				if (hasHostileNear(level, fallen, THREAT_CLEAR_RANGE)) {
					continue;
				}
				Mob medic = findPassingSamaritanForVillager(level, fallen);
				if (medic != null) {
					TRIAGING.put(fallen.getUUID(), new ActiveTriage(medic, fallen, now, 0));
					break;
				}
			}
		}
	}

	private static boolean hasHostileNear(ServerLevel level, LivingEntity around, double range) {
		return !level.getEntitiesOfClass(Mob.class, around.getBoundingBox().inflate(range),
			m -> m.isAlive() && !Downed.isDowned(m) && (m instanceof Enemy && !(m instanceof Villager) || Comrades.target(m) == around)).isEmpty();
	}

	private static @Nullable Mob findPassingSamaritan(MinecraftServer server, ServerLevel level, ServerPlayer patient) {
		for (Mob m : level.getEntitiesOfClass(Mob.class, patient.getBoundingBox().inflate(TRIAGE_RANGE),
			x -> x.isAlive() && !x.isBaby() && !Downed.isDowned(x) && Comrades.target(x) == null)) {
			if (m.entityTags().contains(Manhunters.BOUNTY_TAG) || m.entityTags().contains(Manhunters.CATCHER_TAG) || Outlaws.is(m)
				|| passing(m)) {
				continue;
			}
			if (m instanceof Folk folk && (folk.role() == Folk.GUARD || folk.role() == Folk.ARCHER)) {
				Faction f = Factions.get(server, folk.factionId());
				if (f != null && f.type() != FactionType.BARBARIAN && Reputation.get(patient, f.id()) > Reputation.HOSTILE
					&& !Theft.wanted(patient, f.id())) {
					return m;
				}
			}
			if (m instanceof Villager v) {
				String job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
				if ("cleric".equals(job) || Downed.isGuard(v) || RoadTraders.is(v)) {
					Faction f = Approaches.home(level, v);
					if (f == null || Reputation.get(patient, f.id()) > Reputation.HOSTILE && !Theft.wanted(patient, f.id())) {
						return v;
					}
				}
			}
		}
		return null;
	}

	private static @Nullable Mob findPassingSamaritanForVillager(ServerLevel level, Villager patient) {
		return level.getEntitiesOfClass(Mob.class, patient.getBoundingBox().inflate(TRIAGE_RANGE),
				m -> m != patient && m.isAlive() && !m.isBaby() && !Downed.isDowned(m) && Comrades.target(m) == null && !Outlaws.is(m) && !passing(m)
					&& (m instanceof Folk f && f.role() == Folk.GUARD || m instanceof Villager v && (Downed.isGuard(v) || RoadTraders.is(v))))
			.stream().min(Comparator.comparingDouble(m -> m.distanceToSqr(patient))).orElse(null);
	}

	/** One of an encounter's people passing through, with their own business: nobody's medic. */
	private static boolean passing(Mob m) {
		FrontierCast.Part part = m.getAttached(FrontierCast.PART);
		return part != null && part.until() != FrontierCast.STAYS;
	}

	private static boolean isBandageMaterial(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (stack.is(ItemTags.WOOL) || stack.is(Items.PAPER)) {
			return true;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return path.contains("bandage") || path.contains("poultice") || path.contains("salve");
	}

	private static boolean needsPlayerBandage(Villager v) {
		return !v.isBaby() && (Downed.isDowned(v) || v.getHealth() < v.getMaxHealth() - 2.0F);
	}

	private static void applyPlayerBandage(ServerLevel level, ServerPlayer player, Villager v, ItemStack held) {
		if (!player.isCreative()) {
			held.shrink(1);
		}
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		v.addTag(Downed.BANDAGED_TAG);
		if (Downed.isDowned(v)) {
			v.addTag("jaymospowers_revive");
		}
		v.heal(6.0F);
		level.playSound(null, v.blockPosition(), SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 0.85F, 1.15F);
		if (v instanceof VillagerEntityMCA mca) {
			var mem = mca.getVillagerBrain().getMemoriesForPlayer(player);
			mem.setHearts(mem.getHearts() + 8);
		}
		Faction home = Approaches.home(level, v);
		if (home != null) {
			Reputation.change(player, home, 6);
		}
		long today = level.getGameTime() / 24000L;
		Map<String, Long> debts = new HashMap<>(v.getAttachedOrElse(TRIAGE_DEBT, Map.of()));
		// Negative day marks an uncollected thank-you gift due on any future day!
		debts.put(player.getStringUUID(), -Math.max(1L, today));
		v.setAttached(TRIAGE_DEBT, Map.copyOf(debts));
		Speech.sayTo(level, v, player,
			Component.translatable("frontier.jaymoskingdoms.triage.thank_now." + level.getRandom().nextInt(LINES)), Speech.YELLOW);
	}

	private static void deliverTriageGratitude(ServerLevel level, ServerPlayer player, Villager v, Map<String, Long> debts, long today) {
		Map<String, Long> next = new HashMap<>(debts);
		next.put(player.getStringUUID(), today);
		v.setAttached(TRIAGE_DEBT, Map.copyOf(next));
		Money.pay(player, Money.worth(3));
		player.getInventory().placeItemBackInInventory(new ItemStack(Items.BREAD, 3), Prediction.SERVER_ONLY);
		Speech.sayTo(level, v, player,
			Component.translatable("frontier.jaymoskingdoms.triage.thank_later." + level.getRandom().nextInt(LINES)), Speech.YELLOW);
		level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.8F, 1.05F);
	}

	// ---- 11. Shopkeeper closing-time warnings, thief memory & regular haggling -------------------------------------

	private static boolean isMerchantVillager(Villager v) {
		String job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
		return !job.equals("none") && !job.equals("nitwit") && !job.equals("outlaw") && !job.equals("cultist") && !Downed.isGuard(v)
			&& !FrontierCast.is(v);
	}

	private static void stepShopkeepers(MinecraftServer server, ServerLevel level, long now) {
		long clock = Math.floorMod(level.getOverworldClockTime(), 24000L);
		for (ServerPlayer player : level.players()) {
			if (!player.isAlive() || player.isCreative() || player.isSpectator()) {
				continue;
			}
			// Catch live pickpocketing near or against a merchant and stamp thief memory immediately.
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(8.0),
				x -> x.isAlive() && isMerchantVillager(x))) {
				if (Pickpocket.handIn(player, v)) {
					barCustomer(v, player, now / 24000L);
				}
			}
			if (clock < CLOSING_FROM || clock > CLOSING_TO) {
				CLOSING_WARNS.remove(player.getUUID());
				continue;
			}
			// Check if player is indoors near a merchant who is closing up for the night.
			if (level.canSeeSky(player.blockPosition().above())) {
				continue;
			}
			Villager keeper = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(7.0),
					v -> v.isAlive() && !v.isSleeping() && isMerchantVillager(v) && !Storefronts.late(v) && !Trespass.belongs(player, v)
						&& !level.canSeeSky(v.blockPosition().above()))
				.stream().min(Comparator.comparingDouble(v -> v.distanceToSqr(player))).orElse(null);
			if (keeper == null || Frights.unsafeForWork(keeper) || PowersCompat.inCombat(player)) {
				CLOSING_WARNS.remove(player.getUUID());
				continue;
			}
			ClosingWarn warn = CLOSING_WARNS.get(player.getUUID());
			if (warn == null || !warn.shopkeeper.equals(keeper.getUUID())) {
				CLOSING_WARNS.put(player.getUUID(), new ClosingWarn(keeper.getUUID(), now));
				Speech.sayTo(level, keeper, player,
					Component.translatable("frontier.jaymoskingdoms.shop.closing." + level.getRandom().nextInt(LINES)), Speech.YELLOW);
			} else if (now - warn.warnedAt >= CLOSING_GRACE_TICKS) {
				Trespass.bump(player, 0.45F);
			}
		}
	}

	private static void barCustomer(Villager shopkeeper, ServerPlayer player, long day) {
		Map<String, Long> barred = new HashMap<>(shopkeeper.getAttachedOrElse(BARRED_CUSTOMERS, Map.of()));
		barred.put(player.getStringUUID(), day);
		shopkeeper.setAttached(BARRED_CUSTOMERS, Map.copyOf(barred));
	}

	private static boolean recordOrCheckThiefBan(ServerLevel level, ServerPlayer player, Villager shopkeeper) {
		Map<String, Long> barred = shopkeeper.getAttachedOrElse(BARRED_CUSTOMERS, Map.of());
		if (barred.containsKey(player.getStringUUID())) {
			return true;
		}
		Faction f = Approaches.home(level, shopkeeper);
		if (f != null && StolenGoods.carries(player, f.id()) && Approaches.suspected(player, f.id(), level.getGameTime())) {
			barCustomer(shopkeeper, player, level.getGameTime() / 24000L);
			return true;
		}
		return false;
	}

	private static void offerRestitutionHail(ServerLevel level, ServerPlayer player, Villager shopkeeper) {
		Faction f = Approaches.home(level, shopkeeper);
		long fine = Money.worth(RESTITUTION_COINS);
		RandomSource random = level.getRandom();
		Component words = Component.translatable("frontier.jaymoskingdoms.shop.barred." + random.nextInt(LINES));
		Menus.ask(player, shopkeeper, words, List.of(
			Menus.Choice.of(Component.translatable("frontier.jaymoskingdoms.shop.opt.restitution", Money.text(f, fine)),
				Money.canPay(player, f, fine), p -> {
					if (Money.charge(p, f, fine)) {
						if (f != null) {
							StolenGoods.confiscate(level, p, f);
							Reputation.change(p, f, 4);
						}
						Map<String, Long> barred = new HashMap<>(shopkeeper.getAttachedOrElse(BARRED_CUSTOMERS, Map.of()));
						barred.remove(p.getStringUUID());
						shopkeeper.setAttached(BARRED_CUSTOMERS, Map.copyOf(barred));
						Speech.sayTo(level, shopkeeper, p,
							Component.translatable("frontier.jaymoskingdoms.shop.forgiven." + random.nextInt(LINES)), Speech.WHITE);
					}
				}),
			Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.opt.leave"), p -> {
			})
		));
	}

	private static boolean qualifiesForBulkHaggle(ServerLevel level, ServerPlayer player, Villager shopkeeper) {
		if (shopkeeper.getAttachedOrElse(TRIAGE_DEBT, Map.of()).containsKey(player.getStringUUID())) {
			return true;
		}
		Faction f = Approaches.home(level, shopkeeper);
		return f != null && Reputation.get(player, f.id()) >= HAGGLE_REP || McaCompat.heartsOf(shopkeeper, player) >= 35;
	}

	private static record BulkLot(Item item, int count, int fullCoins, int haggleCoins) {
	}

	private static BulkLot bulkLotFor(Villager v) {
		String job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
		return switch (job) {
			case "farmer" -> new BulkLot(Items.BREAD, 24, 5, 3);
			case "butcher" -> new BulkLot(Items.COOKED_BEEF, 16, 6, 4);
			case "fisherman" -> new BulkLot(Items.COOKED_COD, 20, 5, 3);
			case "fletcher" -> new BulkLot(Items.ARROW, 48, 5, 3);
			case "armorer", "weaponsmith", "toolsmith" -> new BulkLot(Items.IRON_INGOT, 12, 8, 5);
			case "leatherworker" -> new BulkLot(Items.LEATHER, 16, 6, 4);
			case "mason" -> new BulkLot(Items.STONE_BRICKS, 48, 4, 2);
			case "cleric" -> new BulkLot(Items.GLOWSTONE_DUST, 16, 6, 4);
			default -> new BulkLot(Items.BREAD, 16, 4, 2);
		};
	}

	private static void openBulkHaggle(ServerLevel level, ServerPlayer player, Villager v, long today) {
		String key = v.getUUID() + "|" + player.getUUID();
		if (HAGGLED_DAY.getOrDefault(key, -1L) == today) {
			Speech.sayTo(level, v, player,
				Component.translatable("frontier.jaymoskingdoms.shop.haggle_done." + level.getRandom().nextInt(LINES)), Speech.WHITE);
			return;
		}
		Faction f = Approaches.home(level, v);
		BulkLot lot = bulkLotFor(v);
		long regularPrice = Money.worth(lot.fullCoins());
		long lowPrice = Money.worth(lot.haggleCoins());
		ItemStack sample = new ItemStack(lot.item());
		Component words = Component.translatable("frontier.jaymoskingdoms.shop.bulk_open",
			lot.count(), sample.getHoverName(), Money.text(f, regularPrice));
		Menus.askNow(player, v, words, List.of(), List.of(
			Menus.Choice.of(Component.translatable("frontier.jaymoskingdoms.shop.opt.haggle", Money.text(f, lowPrice)),
				Money.canPay(player, f, lowPrice), p -> {
					HAGGLED_DAY.put(key, today);
					boolean savedLife = v.getAttachedOrElse(TRIAGE_DEBT, Map.of()).containsKey(p.getStringUUID());
					float chance = (savedLife ? 0.85F : 0.55F) + Presence.talk(p);
					if (level.getRandom().nextFloat() < chance && Money.charge(p, f, lowPrice)) {
						AttributePractice.talked(p);
						p.getInventory().placeItemBackInInventory(new ItemStack(lot.item(), lot.count()), Prediction.SERVER_ONLY);
						Speech.sayTo(level, v, p,
							Component.translatable("frontier.jaymoskingdoms.shop.haggle_won." + level.getRandom().nextInt(LINES)), Speech.YELLOW);
					} else {
						Speech.sayTo(level, v, p,
							Component.translatable("frontier.jaymoskingdoms.shop.haggle_lost." + level.getRandom().nextInt(LINES)), Speech.WHITE);
					}
				}),
			Menus.Choice.of(Component.translatable("frontier.jaymoskingdoms.shop.opt.buy_fair", Money.text(f, regularPrice)),
				Money.canPay(player, f, regularPrice), p -> {
					HAGGLED_DAY.put(key, today);
					if (Money.charge(p, f, regularPrice)) {
						p.getInventory().placeItemBackInInventory(new ItemStack(lot.item(), lot.count()), Prediction.SERVER_ONLY);
						Speech.sayTo(level, v, p,
							Component.translatable("frontier.jaymoskingdoms.shop.haggle_fair." + level.getRandom().nextInt(LINES)), Speech.WHITE);
					}
				}),
			Menus.Choice.of(Component.translatable("tavern.jaymoskingdoms.opt.leave"), p -> {
			})
		));
	}

	// ---- 12. Tax collectors, faith inspectors & tribute demands at player homes ------------------------------------

	private static void considerHomeEnvoy(MinecraftServer server, ServerLevel level, ServerPlayer player, long now) {
		if (Menus.asking(player) || ENVOYS.stream().anyMatch(e -> e.player.equals(player.getUUID()))) {
			return;
		}
		long today = now / 24000L;
		Map<String, Long> visits = level.getAttachedOrElse(HOME_VISITS, Map.of());
		long lastDay = visits.getOrDefault(player.getStringUUID(), -99L);
		if (today - lastDay < ENVOY_GAP_DAYS) {
			return;
		}
		BlockPos home = TavernLife.findPlayerHome(level, player);
		if (home == null || !level.isPositionEntityTicking(home)
			|| player.distanceToSqr(Vec3.atCenterOf(home)) > HOME_VISIT_NEAR * HOME_VISIT_NEAR) {
			return;
		}
		// Pick the regional power claiming or bordering this player home: a realm (tax / faith) or a hostile camp (tribute).
		Faction realm = Factions.realmNear(server, home, 220.0);
		Faction camp = nearestCampForTribute(server, home, 240.0);
		Faction sender = null;
		String kind = null;
		if (realm != null && !realm.fallen() && !Crowns.rules(server, realm, player.getUUID())) {
			if (GreatWars.creed(server, realm) == GreatWars.Creed.FAITH || Purists.is(realm)) {
				sender = realm;
				kind = "faith";
			} else if (taxesHomes(server, realm)) {
				sender = realm;
				kind = "tax";
			}
		}
		if (sender == null && camp != null) {
			sender = camp;
			kind = "tribute";
		}
		if (sender == null || kind == null) {
			return;
		}
		BlockPos spawn = findDoorApproach(level, home, sender.seat(), level.getRandom());
		if (spawn == null) {
			return;
		}
		String party = FrontierCast.newSide();
		Mob envoy = spawnEnvoy(level, spawn, kind, party, true);
		if (envoy == null) {
			return;
		}
		List<Mob> escort = new ArrayList<>();
		// (a priest doesn't fight, so two of the watch walk with one)
		for (int i = 0; i < ("faith".equals(kind) ? 2 : 1); i++) {
			BlockPos side = Construction.standable(level, spawn.offset(i == 0 ? 2 : -2, 0, 1), 2);
			Mob guard = side == null ? null : spawnEnvoy(level, side, kind, party, false);
			if (guard != null) {
				escort.add(guard);
			}
		}
		Map<String, Long> updated = new HashMap<>(visits);
		updated.put(player.getStringUUID(), today);
		level.setAttached(HOME_VISITS, Map.copyOf(updated));
		ENVOYS.add(new EnvoyVisit(kind, player.getUUID(), envoy, escort, sender.id(), home, now, false));
	}

	private static boolean taxesHomes(MinecraftServer server, Faction f) {
		Tempers.Temper t = Tempers.of(f);
		if (t == Tempers.Temper.TYRANT || t == Tempers.Temper.PARANOID || t == Tempers.Temper.WARLORD) {
			return true;
		}
		GreatWars.Creed c = GreatWars.creed(server, f);
		return c == GreatWars.Creed.CROWN || c == GreatWars.Creed.COIN || c == GreatWars.Creed.CONQUEST;
	}

	private static @Nullable Faction nearestCampForTribute(MinecraftServer server, BlockPos home, double maxDist) {
		Faction best = null;
		double bestD = maxDist * maxDist;
		for (Faction c : Factions.all(server, FactionType.BARBARIAN)) {
			if (c.fallen() || c.seat() == null) {
				continue;
			}
			double d = c.seat().distSqr(home);
			if (d < bestD) {
				bestD = d;
				best = c;
			}
		}
		return best;
	}

	private static @Nullable BlockPos findDoorApproach(ServerLevel level, BlockPos home, BlockPos seat, RandomSource random) {
		Vec3 dir = Vec3.atCenterOf(seat).subtract(Vec3.atCenterOf(home)).multiply(1.0, 0.0, 1.0);
		dir = dir.lengthSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : dir.normalize();
		for (int i = 0; i < 6; i++) {
			double dist = ENVOY_SPAWN_MIN + random.nextDouble() * (ENVOY_SPAWN_MAX - ENVOY_SPAWN_MIN);
			double ang = Math.atan2(dir.z, dir.x) + (random.nextDouble() - 0.5) * 0.9;
			BlockPos col = new BlockPos(home.getX() + (int)Math.round(Math.cos(ang) * dist), home.getY(),
				home.getZ() + (int)Math.round(Math.sin(ang) * dist));
			if (!level.isPositionEntityTicking(col)) {
				continue;
			}
			BlockPos stand = Construction.standable(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col), 3);
			if (stand != null) {
				return stand;
			}
		}
		return null;
	}

	private static @Nullable Mob spawnEnvoy(ServerLevel level, BlockPos at, String kind, String party, boolean lead) {
		boolean priest = "faith".equals(kind) && lead;
		var jobKey = priest ? VillagerProfession.CLERIC : VillagerProfession.NONE;
		VillagerProfession job = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(jobKey).value();
		if (!(McaCompat.visitor(level, Vec3.atBottomCenterOf(at), job, false) instanceof VillagerEntityMCA v)) {
			return null;
		}
		if (priest) {
			FrontierCast.enter(v, party, ENVOY_STAY_TICKS, true);
		} else {
			// (a camp's own come in what they stand up in, a realm's in its watch's coat)
			FrontierCast.ready(v, party, ENVOY_STAY_TICKS, "tribute".equals(kind));
		}
		v.addTag("jaymospowers_downable");
		AttributeInstance hp = v.getAttribute(Attributes.MAX_HEALTH);
		if (hp != null) {
			hp.setBaseValue(30.0);
			v.setHealth(30.0F);
		}
		AttributeInstance dmg = v.getAttribute(Attributes.ATTACK_DAMAGE);
		if (dmg != null) {
			dmg.setBaseValue(5.0);
		}
		if ("tribute".equals(kind)) {
			FrontierCast.arm(v, EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
			FrontierCast.arm(v, EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
		} else if (!priest) {
			FrontierCast.arm(v, EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
			FrontierCast.arm(v, EquipmentSlot.CHEST, new ItemStack(Items.CHAINMAIL_CHESTPLATE));
			if (lead) {
				// (the roll of dues)
				v.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.BOOK));
			}
		}
		return v;
	}

	private static void stepEnvoys(MinecraftServer server, ServerLevel level, long now) {
		if (ENVOYS.isEmpty()) {
			return;
		}
		for (int i = ENVOYS.size() - 1; i >= 0; i--) {
			EnvoyVisit ev = ENVOYS.get(i);
			ServerPlayer player = server.getPlayerList().getPlayer(ev.player);
			Faction f = Factions.get(server, ev.factionId);
			boolean here = player != null && player.level() == level && player.isAlive() && f != null && !f.fallen();
			// (struck, even one struck down at a blow, the rest answer for it)
			boolean attacked = here && attacked(ev, player);
			if (!here || !attacked && (!ev.envoy.isAlive() || Downed.isDowned(ev.envoy) || now - ev.spawnedAt > 20L * 150)) {
				dismissEnvoy(ev);
				ENVOYS.remove(i);
				continue;
			}
			if (attacked) {
				if ("tribute".equals(ev.kind)) {
					spawnPunitiveRaiders(level, ev, player);
					hostileEnvoy(ev, player);
				} else {
					defied(level, player, f, ev, "tax".equals(ev.kind) ? "tax_defiance" : "heresy", null);
				}
				continue;
			}
			if (!ev.hailed) {
				if (ev.envoy.distanceTo(player) > Menus.REACH - 1.0) {
					ev.envoy.getNavigation().moveTo(player, 1.05);
					for (Mob g : ev.escort) {
						if (g.isAlive()) {
							g.getNavigation().moveTo(ev.envoy, 1.05);
						}
					}
				} else if (!Menus.asking(player)) {
					EnvoyVisit hailed = new EnvoyVisit(ev.kind, ev.player, ev.envoy, ev.escort, ev.factionId, ev.home, ev.spawnedAt, true);
					ENVOYS.set(i, hailed);
					hailHomeholder(server, level, player, f, hailed);
				}
			}
		}
	}

	private static void hailHomeholder(MinecraftServer server, ServerLevel level, ServerPlayer player, Faction f, EnvoyVisit ev) {
		ev.envoy.getNavigation().stop();
		ev.envoy.getLookControl().setLookAt(player, 30.0F, 30.0F);
		RandomSource random = level.getRandom();
		switch (ev.kind) {
			case "tax" -> {
				long coins = Math.max(2L, Tempers.taxes(f, TAX_BASE_COINS));
				long due = Money.worth(coins);
				boolean honoured = Reputation.get(player, f.id()) >= 180;
				Component words = Component.translatable("frontier.jaymoskingdoms.envoy.tax.open." + random.nextInt(LINES),
					f.name(), Money.text(f, due));
				Menus.ask(player, ev.envoy, words, List.of(
					Menus.Choice.of(Component.translatable("frontier.jaymoskingdoms.envoy.tax.opt.pay", Money.text(f, due)),
						Money.canPay(player, f, due), p -> {
							if (Money.charge(p, f, due)) {
								Factions.update(server, f.id(), cur -> cur.withTreasury(cur.treasury() + coins));
								Reputation.change(p, f, 5);
								clearTaxArrears(level, p);
								Speech.sayTo(level, ev.envoy, p,
									Component.translatable("frontier.jaymoskingdoms.envoy.tax.paid." + random.nextInt(LINES)), Speech.YELLOW);
								finishEnvoy(ev);
							}
						}),
					Menus.Choice.of(Component.translatable("frontier.jaymoskingdoms.envoy.tax.opt.service"), honoured, p -> {
						clearTaxArrears(level, p);
						Speech.sayTo(level, ev.envoy, p,
							Component.translatable("frontier.jaymoskingdoms.envoy.tax.waived." + random.nextInt(LINES)), Speech.WHITE);
						finishEnvoy(ev);
					}),
					Menus.Choice.of(Component.translatable("frontier.jaymoskingdoms.envoy.tax.opt.refuse"), p -> {
						int strikes = bumpTaxArrears(level, p);
						Reputation.change(p, f, -10);
						if (strikes >= 2) {
							defied(level, p, f, ev, "tax_defiance",
								Component.translatable("frontier.jaymoskingdoms.envoy.tax.enforce." + random.nextInt(LINES)));
						} else {
							Speech.sayTo(level, ev.envoy, p,
								Component.translatable("frontier.jaymoskingdoms.envoy.tax.warn." + random.nextInt(LINES)), Speech.RED);
							finishEnvoy(ev);
						}
					})
				));
			}
			case "faith" -> {
				Patron realmPatron = RealmFaiths.patron(server, f);
				Patron playerPatron = Patrons.of(player);
				boolean kindred = realmPatron != null && realmPatron == playerPatron;
				long alms = Money.worth(ALMS_COINS);
				Component words = Component.translatable("frontier.jaymoskingdoms.envoy.faith.open." + random.nextInt(LINES), f.name());
				Menus.ask(player, ev.envoy, words, List.of(
					Menus.Choice.of(Component.translatable("frontier.jaymoskingdoms.envoy.faith.opt.pray"), p -> {
						Reputation.change(p, f, kindred ? 6 : 3);
						Speech.sayTo(level, ev.envoy, p,
							Component.translatable("frontier.jaymoskingdoms.envoy.faith.blessed." + random.nextInt(LINES)), Speech.YELLOW);
						finishEnvoy(ev);
					}),
					Menus.Choice.of(Component.translatable("frontier.jaymoskingdoms.envoy.faith.opt.alms", Money.text(f, alms)),
						Money.canPay(player, f, alms), p -> {
							if (Money.charge(p, f, alms)) {
								Reputation.change(p, f, 8);
								Speech.sayTo(level, ev.envoy, p,
									Component.translatable("frontier.jaymoskingdoms.envoy.faith.blessed." + random.nextInt(LINES)), Speech.YELLOW);
								finishEnvoy(ev);
							}
						}),
					Menus.Choice.of(Component.translatable("frontier.jaymoskingdoms.envoy.faith.opt.shut"), p -> {
						Reputation.change(p, f, -10);
						if (Prejudice.degree(p) > 0 || PowersCompat.rigLimbs(p) > 0) {
							defied(level, p, f, ev, "heresy",
								Component.translatable("frontier.jaymoskingdoms.envoy.faith.seize." + random.nextInt(LINES)));
						} else {
							Speech.sayTo(level, ev.envoy, p,
								Component.translatable("frontier.jaymoskingdoms.envoy.faith.cursed." + random.nextInt(LINES)), Speech.RED);
							finishEnvoy(ev);
						}
					})
				));
			}
			default -> {
				long tribute = Money.worth(TRIBUTE_COINS);
				boolean hasFood = countPlayerFood(player) >= TRIBUTE_FOOD;
				Component words = Component.translatable("frontier.jaymoskingdoms.envoy.tribute.open." + random.nextInt(LINES),
					f.name(), Money.text(player, tribute));
				Menus.ask(player, ev.envoy, words, List.of(
					Menus.Choice.of(Component.translatable("frontier.jaymoskingdoms.envoy.tribute.opt.coin", Money.text(player, tribute)),
						Money.canPay(player, tribute), p -> {
							if (Money.charge(p, tribute)) {
								Speech.sayTo(level, ev.envoy, p,
									Component.translatable("frontier.jaymoskingdoms.envoy.tribute.paid." + random.nextInt(LINES)), Speech.YELLOW);
								finishEnvoy(ev);
							}
						}),
					Menus.Choice.of(Component.translatable("frontier.jaymoskingdoms.envoy.tribute.opt.food", TRIBUTE_FOOD),
						hasFood, p -> {
							if (takePlayerFood(p, TRIBUTE_FOOD)) {
								Camps.deposit(level, f, new ItemStack(Items.BREAD, TRIBUTE_FOOD));
								Speech.sayTo(level, ev.envoy, p,
									Component.translatable("frontier.jaymoskingdoms.envoy.tribute.paid." + random.nextInt(LINES)), Speech.YELLOW);
								finishEnvoy(ev);
							}
						}),
					Menus.Choice.of(Component.translatable("frontier.jaymoskingdoms.envoy.tribute.opt.defy"), p -> {
						if (!ENVOYS.contains(ev)) {
							// (it came to blows, or they left, while the question stood)
							return;
						}
						Speech.say(level, ev.envoy,
							Component.translatable("frontier.jaymoskingdoms.envoy.tribute.war." + random.nextInt(LINES)), Speech.RED, 22.0);
						spawnPunitiveRaiders(level, ev, p);
						hostileEnvoy(ev, p);
					})
				));
			}
		}
	}

	private static int countPlayerFood(ServerPlayer player) {
		int n = 0;
		for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
			if (!s.isEmpty() && s.has(DataComponents.FOOD) && !Approaches.NOT_FOOD.contains(s.getItem())) {
				n += s.getCount();
			}
		}
		return n;
	}

	private static boolean takePlayerFood(ServerPlayer player, int need) {
		if (countPlayerFood(player) < need) {
			return false;
		}
		int left = need;
		for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
			if (left <= 0) {
				break;
			}
			if (!s.isEmpty() && s.has(DataComponents.FOOD) && !Approaches.NOT_FOOD.contains(s.getItem())) {
				int t = Math.min(left, s.getCount());
				s.shrink(t);
				left -= t;
			}
		}
		return true;
	}

	private static int bumpTaxArrears(ServerLevel level, ServerPlayer player) {
		Map<String, Integer> map = new HashMap<>(level.getAttachedOrElse(TAX_ARREARS, Map.of()));
		int next = map.getOrDefault(player.getStringUUID(), 0) + 1;
		map.put(player.getStringUUID(), next);
		level.setAttached(TAX_ARREARS, Map.copyOf(map));
		return next;
	}

	private static void clearTaxArrears(ServerLevel level, ServerPlayer player) {
		Map<String, Integer> map = new HashMap<>(level.getAttachedOrElse(TAX_ARREARS, Map.of()));
		if (map.remove(player.getStringUUID()) != null) {
			level.setAttached(TAX_ARREARS, Map.copyOf(map));
		}
	}

	private static void spawnPunitiveRaiders(ServerLevel level, EnvoyVisit ev, ServerPlayer target) {
		for (int i = 0; i < 2; i++) {
			BlockPos spot = Construction.standable(level, ev.envoy.blockPosition().offset(i == 0 ? 3 : -3, 0, 2), 3);
			if (spot != null) {
				Mob extra = spawnEnvoy(level, spot, "tribute", FrontierCast.side(ev.envoy), false);
				if (extra != null) {
					FrontierCast.turnRaider(extra);
					FrontierCast.fight(extra, target);
				}
			}
		}
		level.playSound(null, ev.envoy.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 1.4F, 0.95F);
	}

	private static void hostileEnvoy(EnvoyVisit ev, ServerPlayer target) {
		ENVOYS.remove(ev);
		boolean raid = "tribute".equals(ev.kind);
		if ("faith".equals(ev.kind)) {
			// the priest steps back and leaves it to the watch
			FrontierCast.leave(ev.envoy);
		} else {
			if (raid) {
				FrontierCast.turnRaider(ev.envoy);
			}
			FrontierCast.fight(ev.envoy, target);
		}
		for (Mob g : ev.escort) {
			if (raid) {
				FrontierCast.turnRaider(g);
			}
			FrontierCast.fight(g, target);
		}
	}

	/** {@code player} struck one of the delegation. */
	private static boolean attacked(EnvoyVisit ev, ServerPlayer player) {
		return FrontierCast.struckBy(ev.envoy, player, TRIAGE_EVERY * 2) || ev.escort.stream().anyMatch(g -> FrontierCast.struckBy(g, player, TRIAGE_EVERY * 2));
	}

	/**
	 * {@code player} defied {@code f}'s delegation: wanted there for a day, charged with {@code crime}, and the escort is set
	 * on them. If the realm lets it go for a favour owed, or they rule it, the delegation just leaves.
	 */
	private static void defied(ServerLevel level, ServerPlayer player, Faction f, EnvoyVisit ev, String crime, @Nullable Component cry) {
		// (wanted first: a charge only stands against someone the realm is after)
		Theft.arrest(player, level, f, DEFIANCE_TICKS);
		Busts.charge(player, f, crime);
		if (!Theft.wanted(player, f.id()) && !Wars.enemy(player, f)) {
			finishEnvoy(ev);
			return;
		}
		if (cry != null) {
			Speech.say(level, ev.envoy, cry, Speech.RED, 20.0);
		}
		hostileEnvoy(ev, player);
	}

	private static void finishEnvoy(EnvoyVisit ev) {
		ENVOYS.remove(ev);
		dismissEnvoy(ev);
	}

	private static void dismissEnvoy(EnvoyVisit ev) {
		FrontierCast.leave(ev.envoy);
		ev.escort.forEach(FrontierCast::leave);
	}
}
