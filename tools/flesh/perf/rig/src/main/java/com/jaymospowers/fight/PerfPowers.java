package com.jaymospowers.fight;

import com.jaymospowers.core.LimbBoxes;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyClips.Clip;
import com.jaymospowers.fight.anim.BodyClips.Motion;
import com.jaymospowers.fight.anim.BodyRig;
import com.jaymospowers.fight.anim.BodyRig.Grip;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.web.KitchenCompat;
import com.jaymospowers.test.perf.Sums;
import com.mojang.authlib.GameProfile;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Test-only, beside Powers' own fight so it can ask it directly: where every pose puts the body and the blade, what every guard
 * stops of what comes at it, where the rest lands, whole bouts, and what a broken posture does. Nothing here is a copy of the
 * fight's sums: each number comes out of the version under test. Only what the old version has too is asked.
 */
public final class PerfPowers {
	private static final float[] YAWS = {-75.0F, -30.0F, 0.0F, 30.0F, 75.0F}, PITCHES = {-80.0F, -40.0F, 0.0F, 40.0F, 80.0F};
	/** FLESH_MUTATE: one guard pose channel a hair off, to show that the comparison sees it. */
	private static final boolean MUTATE = System.getenv("FLESH_MUTATE") != null;

	private PerfPowers() {
	}

	// ---------------------------------------------------------------- poses

	public static void poses(final Sums out) {
		for (Style style : Style.values()) {
			for (Map.Entry<Motion, Clip> each : new java.util.TreeMap<>(style.clips).entrySet()) {
				clip(out, "pose/" + style + "/" + each.getKey(), each.getValue(), style.grip, style, null);
			}
			for (Move move : moves(style)) {
				final Clip clip = School.clip(style, move, false);
				if (clip != null) {
					clip(out, "stroke/" + style + "/" + move.index(), clip, style.grip, style, move);
				}
			}
			for (GuardStance stance : GuardStance.values()) {
				if (stance.fits(style)) {
					still(out, "guard/" + style + "/" + stance, stance.pose(style.grip), style.grip, style);
				}
				final float[] bashed = stance.pose(style.grip).clone();
				for (float t = 0; t <= GuardStance.BASH; t += 0.5F) {
					final float[] pose = bashed.clone();
					GuardStance.bash(t, pose, style.grip);
					still(out, "bash/" + style + "/" + stance, pose, style.grip, style);
				}
				still(out, "shield/" + style + "/" + stance, stance.shieldPose(style.grip), style.grip, style);
			}
		}
		for (int index = School.FIRST; ; index++) {
			final Move move = School.move(index);
			if (move == null) {
				break;
			}
			for (Grip grip : new Grip[] {Grip.HILT, Grip.HAFT}) {
				for (boolean back : new boolean[] {false, true}) {
					clip(out, "school/" + index + (back ? "/back" : ""), School.clip(Style.SWORD, move, back), grip, Style.SPEAR, null);
				}
			}
		}
	}

	private static List<Move> moves(final Style style) {
		final List<Move> all = new ArrayList<>(List.of(style.moves));
		all.addAll(List.of(style.rising, style.aerial, style.aerialCombo, style.plunge));
		return all;
	}

	private static void clip(final Sums out, final String group, final Clip clip, final Grip grip, final Style style, final Move move) {
		final float[] pose = new float[BodyClips.CHANNELS];
		for (float tick = 0; tick <= clip.duration() + 1; tick += 0.5F) {
			clip.sample(tick, pose);
			out.group(group + "/channels");
			for (float channel : pose) {
				out.add(channel);
			}
			rigs(out, group, pose, grip, style, move);
		}
	}

	private static void still(final Sums out, final String group, final float[] pose, final Grip grip, final Style style) {
		if (pose != null) {
			rigs(out, group, pose, grip, style, null);
		}
	}

	/** One pose on every hand, look, footing and way of carrying. */
	private static void rigs(final Sums out, final String group, final float[] pose, final Grip grip, final Style style, final Move move) {
		final BodyRig rig = new BodyRig();
		final Vec3 feet = new Vec3(12.25, 64.0, -7.5);
		final Vec3[] edge = new Vec3[2];
		out.group(group);
		for (int hand = -1; hand <= 1; hand += 2) {
			for (float yaw : YAWS) {
				for (float pitch : PITCHES) {
					for (int footing = 0; footing < 4; footing++) {
						for (int full = 0; full < (grip == Grip.ONE ? 3 : 1); full++) {
							rig.second = full == 2 ? pose : null;
							rig.standing().apply(pose, hand, yaw, pitch, 0.0F, footing != 2, footing == 1, footing == 3, false, grip, full > 0);
							if (move != null && style == Style.FIST) {
								Fists.strikeWith(rig, move);
							}
							for (BodyRig.Part part : new BodyRig.Part[] {rig.head, rig.body, rig.rightArm, rig.leftArm, rig.rightLeg, rig.leftLeg}) {
								out.add(part.x);
								out.add(part.y);
								out.add(part.z);
								out.add(part.xRot);
								out.add(part.yRot);
								out.add(part.zRot);
								out.add(part.bend);
							}
							final float scale = full == 1 ? 1.4F : 1.0F;
							rig.blade(feet, 37.0F, scale, style.edgeFrom, style.length + Style.REACH, edge);
							out.add(edge);
							out.add(rig.forearms(feet, 37.0F, scale, 2.0F));
							out.add(rig.arms(feet, 37.0F, scale));
							out.add(rig.legs(feet, 37.0F, scale, hand));
							out.add(rig.torso(feet, 37.0F, scale));
							out.add(rig.head(feet, 37.0F, scale));
							out.add(rig.torsoAxes(37.0F));
							if (full == 2) {
								rig.strikeWithOther();
								rig.blade(feet, 37.0F, scale, style.edgeFrom, style.length + Style.REACH, edge);
								out.add(edge);
							}
							out.tried("poses");
						}
					}
				}
			}
		}
	}

	// ---------------------------------------------------------------- blows against guards and bodies

	static ItemStack stack(final Style style) {
		return switch (style) {
			case FIST -> ItemStack.EMPTY;
			case SWORD -> new ItemStack(Items.IRON_SWORD);
			case AXE -> new ItemStack(Items.IRON_AXE);
			case MACE -> new ItemStack(Items.MACE);
			case SPEAR -> new ItemStack(Items.IRON_SPEAR);
			case GREATSWORD -> new ItemStack(com.jaymospowers.gear.Greatsword.ITEM);
			case DAGGER -> armory("iron_dagger");
			case RAPIER -> armory("iron_rapier");
			case HAMMER -> armory("copper_forge_hammer");
			case STAFF -> armory("iron_quarterstaff");
			case POLEARM -> armory("iron_glaive");
		};
	}

	private static ItemStack armory(final String id) {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("jaymospowers", id)));
	}

	static ServerPlayer player(final ServerLevel level, final String name) {
		final ServerPlayer player = FakePlayer.get(level, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)), name));
		player.setGameMode(GameType.SURVIVAL);
		player.setAttached(FightMode.MODE, true);
		return player;
	}

	/** Stood whole at {@code pos}, as it would stand in a fight, with the same dice every time. */
	static void stand(final LivingEntity body, final Vec3 pos, final float yaw, final float headYaw, final float pitch, final ItemStack main, final ItemStack off, final HumanoidArm arm, final int footing) {
		body.snapTo(pos.x, pos.y, pos.z, yaw, pitch);
		body.setYHeadRot(yaw + headYaw);
		body.yBodyRot = yaw;
		body.yBodyRotO = yaw;
		body.setXRot(pitch);
		if (body instanceof ServerPlayer player) {
			player.setMainArm(arm);
			player.setAttached(FightMode.MODE, true);
			player.getFoodData().setFoodLevel(20);
		} else if (body instanceof Mob mob) {
			mob.setLeftHanded(arm == HumanoidArm.LEFT);
		}
		body.setItemInHand(InteractionHand.MAIN_HAND, main);
		body.setItemInHand(InteractionHand.OFF_HAND, off);
		body.setShiftKeyDown(footing == 1);
		body.setPose(footing == 1 ? Pose.CROUCHING : Pose.STANDING);
		body.setOnGround(footing != 2);
		body.setHealth(body.getMaxHealth());
		body.setDeltaMovement(Vec3.ZERO);
		body.invulnerableTime = 0;
		body.getRandom().setSeed(4619L);
	}

	private record Blow(String name, Vec3[][] edges, int from) {
	}

	/** Every stroke, as its blade goes round, off every hand, look and footing, from many places before whoever it's meant for. */
	private static List<Blow> blows(final ServerLevel level, final Vec3 middle) {
		final ServerPlayer a = player(level, "flesh_striker");
		final List<Blow> all = new ArrayList<>();
		for (Style style : Style.values()) {
			for (HumanoidArm arm : HumanoidArm.values()) {
				for (float pitch : new float[] {-25.0F, 0.0F, 25.0F}) {
					for (int footing = 0; footing < 3; footing++) {
						for (Move move : moves(style)) {
							for (double gap : new double[] {1.0, 1.5, 2.1, 2.8}) {
								for (double side : new double[] {-0.7, 0.0, 0.7}) {
									stand(a, middle.add(side, footing == 2 ? 0.6 : 0.0, -gap), (float) (side * 14.0), 0.0F, pitch, stack(style), ItemStack.EMPTY, arm, footing);
									Swing.press(a);
									final Swing swing = Swing.of(a);
									if (swing == null) {
										throw new IllegalStateException("No stroke from " + style);
									}
									swing.begin(move);
									final int steps = (move.liveAfter() + move.peak() - move.liveFrom() + 1) * BladeSweep.STEPS;
									final Vec3[][] edges = new Vec3[steps + 1][];
									for (int k = 0; k <= steps; k++) {
										edges[k] = new Vec3[2];
										swing.edge(move.liveFrom() + k / (float) BladeSweep.STEPS, edges[k]);
									}
									all.add(new Blow(style + "/" + move.index(), edges, all.size()));
									swing.stop();
								}
							}
						}
					}
				}
			}
		}
		return all;
	}

	private record Held(String name, ItemStack main, ItemStack off, List<GuardStance> stances) {
	}

	private static List<Held> held() {
		final List<Held> all = new ArrayList<>();
		for (Style style : Style.values()) {
			final List<GuardStance> stances = new ArrayList<>();
			for (GuardStance stance : GuardStance.values()) {
				if (stance.fits(style) || style == Style.FIST && stance == GuardStance.MIDDLE) {
					stances.add(stance);
				}
			}
			all.add(new Held(style.name(), stack(style), ItemStack.EMPTY, stances));
			if (style.grip == Grip.ONE) {
				all.add(new Held(style.name() + "+" + style.name(), stack(style), stack(style), stances));
			}
		}
		final List<GuardStance> three = List.of(GuardStance.LOW, GuardStance.MIDDLE, GuardStance.HIGH);
		all.add(new Held("SWORD+SHIELD", stack(Style.SWORD), new ItemStack(Items.SHIELD), three));
		all.add(new Held("SHIELD", new ItemStack(Items.SHIELD), ItemStack.EMPTY, three));
		// (the shields of our own and others', whatever they're called, by kind)
		final java.util.Set<Shields.Kind> kinds = new java.util.HashSet<>();
		for (net.minecraft.world.item.Item item : BuiltInRegistries.ITEM) {
			final ItemStack stack = new ItemStack(item);
			if (!stack.isEmpty() && Shields.isShield(stack) && kinds.add(Shields.kind(stack))) {
				all.add(new Held("SWORD+" + Shields.kind(stack), stack(Style.SWORD), stack, three));
			}
		}
		return all;
	}

	/** Each guard against a fair draw of every blow: where it's met, or else which part of the body the blow comes to, and where. */
	public static void guards(final Sums out, final ServerLevel level, final Vec3 middle) {
		final List<Blow> blows = blows(level, middle);
		out.cases.put("blows drawn from", (long) blows.size());
		final LivingEntity[] bodies = {player(level, "flesh_guard"), spawn(level, EntityTypes.ZOMBIE, middle), spawn(level, EntityTypes.WITHER_SKELETON, middle)};
		final Random draw = new Random(4619);
		final Map<String, int[]> tally = new java.util.TreeMap<>();
		for (LivingEntity body : bodies) {
			for (Held held : held()) {
				for (GuardStance stance : held.stances) {
					for (HumanoidArm arm : HumanoidArm.values()) {
						for (int footing = 0; footing < 3; footing++) {
							for (int turn = 0; turn < 3; turn++) {
								final float look = (turn - 1) * 30.0F;
								stand(body, middle, 180.0F, look, look * 0.6F, held.main, held.off, arm, footing);
								final Guard guard = Guard.of(body);
								final int stepped = draw.nextInt(GuardStance.STEP + 1);
								guard.before = held.stances.get(draw.nextInt(held.stances.size()));
								guard.stance = stance;
								guard.stepped = body.tickCount - stepped;
								guard.shieldHand = Shields.hand(body);
								guard.shield = guard.shieldHand != null;
								final String name = "met/" + body.getType().toShortString() + "/" + held.name + "/" + stance;
								out.group(name + "/line");
								final Vec3[][] lines = guard.shield ? new Vec3[0][] : guard.lines();
								final Shields.Face face = guard.shield ? guard.shieldFace() : null;
								if (MUTATE && lines.length > 0 && stance == GuardStance.LOW && held.name.equals("RAPIER")) {
									lines[0][1] = lines[0][1].add(0.0, 1.0E-12, 0.0);
								}
								out.add(lines);
								if (face != null) {
									out.add(new Vec3[] {face.center(), face.right(), face.up(), face.normal(), new Vec3(face.halfW(), face.halfH(), face.halfD())});
								}
								final List<LimbBoxes.Box> boxes = LimbBoxes.of(body);
								for (LimbBoxes.Box box : boxes) {
									out.add((long) box.part());
									out.add(box.center());
									out.add(box.axes());
									out.add(box.half());
								}
								out.group(name);
								final AABB whole = body.getBoundingBox();
								final int[] sum = tally.computeIfAbsent(held.name + "/" + stance, n -> new int[3]);
								for (int i = 0; i < 150; i++) {
									final Blow blow = blows.get(draw.nextInt(blows.size()));
									Vec3 met = null;
									Integer struck = null;
									int k = 1;
									for (; k < blow.edges.length && met == null && struck == null; k++) {
										met = guard.meetsBlade(blow.edges[k - 1], blow.edges[k]);
										if (met == null) {
											struck = BladeSweep.struckPart(boxes, whole, blow.edges[k - 1], blow.edges[k]);
										}
									}
									out.add((long) k);
									out.add(met);
									out.add(struck == null ? -99L : (long) struck);
									sum[met != null ? 0 : struck != null ? 1 : 2]++;
									out.tried("blows against a guard");
								}
							}
						}
					}
				}
			}
		}
		tally.forEach((name, sum) -> out.line("guard " + name + ": stopped " + sum[0] + ", landed " + sum[1] + ", missed " + sum[2]));
		for (LivingEntity body : bodies) {
			if (!(body instanceof ServerPlayer)) {
				body.discard();
			}
		}
	}

	static Mob spawn(final ServerLevel level, final EntityType<?> type, final Vec3 at) {
		final Mob body = (Mob) type.create(level, EntitySpawnReason.MOB_SUMMONED);
		body.snapTo(at.x, at.y, at.z, 180.0F, 0.0F);
		body.setBaby(false);
		body.setNoAi(true);
		body.setPersistenceRequired();
		// (the same body every run: what it's drawn from its dice as it was made is put back)
		body.setUUID(UUID.nameUUIDFromBytes(("flesh" + made++).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
			if (body.canUseSlot(slot)) {
				body.setItemSlot(slot, ItemStack.EMPTY);
			}
		}
		level.addFreshEntity(body);
		body.getRandom().setSeed(4619L);
		body.tickCount = 100;
		return body;
	}

	private static int made;

	// ---------------------------------------------------------------- whole bouts

	private static void run(final ServerLevel level, final int ticks, final LivingEntity... fighters) {
		for (int t = 0; t < ticks; t++) {
			for (LivingEntity fighter : fighters) {
				fighter.tickCount++;
			}
			Swing.tickAll(level.getServer());
		}
	}

	/** Strokes thrown in earnest at a raised guard, a fair draw of places and looks for each: who stopped it, how hard it landed, who was moved. */
	public static void bouts(final Sums out, final ServerLevel level, final Vec3 middle, final int each) {
		final Random draw = new Random(46190);
		BladeBind.test = false;
		try {
			int count = 0;
			final List<Held> all = held();
			for (Style theirs : Style.values()) {
				for (Move move : theirs.moves) {
					for (Held held : all) {
						for (int i = 0; i < each; i++) {
							final GuardStance stance = held.stances.get(draw.nextInt(held.stances.size()));
							final double gap = 1.2 + draw.nextDouble() * 1.2, side = draw.nextDouble() - 0.5;
							final float pitch = draw.nextFloat() * 40.0F - 20.0F, look = draw.nextFloat() * 40.0F - 20.0F;
							final HumanoidArm mine = draw.nextBoolean() ? HumanoidArm.RIGHT : HumanoidArm.LEFT, other = draw.nextBoolean() ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
							final int air = draw.nextInt(3), settle = draw.nextInt(4) == 0 ? 2 : 20;
							final boolean person = draw.nextBoolean();
							final ServerPlayer a = player(level, "flesh_a" + count / 200);
							final Mob b = spawn(level, person ? EntityTypes.PILLAGER : EntityTypes.ZOMBIE, middle);
							b.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
							level.getRandom().setSeed(count);
							a.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(6.0);
							a.tickCount = 100 + count % 200 * 400;
							stand(a, middle.add(side, 0.0, -gap), 0.0F, 0.0F, pitch, stack(theirs), ItemStack.EMPTY, mine, air == 2 ? 2 : 0);
							stand(b, middle, 180.0F, look, 0.0F, held.main.copy(), held.off.copy(), other, 0);
							b.setNoAi(false); // (one with no mind counts as out of the fight)
							Guard.hold(b, true, stance);
							run(level, settle, a, b);
							a.setOnGround(air != 2);
							Swing.press(a);
							final Swing swing = Swing.of(a);
							if (swing == null) {
								throw new IllegalStateException("No stroke from " + theirs);
							}
							swing.begin(move);
							run(level, move.duration(), a, b);
							final Guard guard = Guard.up(b);
							out.line("bout " + count + " " + theirs + "/" + move.index() + " at " + held.name + "/" + stance + " " + (person ? "pillager" : "zombie") + (air == 2 ? " air" : "")
								+ ": " + (swing.recoil ? guard != null && guard.parried ? "parried" : "stopped" : swing.struck.isEmpty() ? "missed" : "landed")
								+ " health " + Float.toHexString(b.getHealth()) + " at " + hex(b.position()) + " speed " + hex(b.getDeltaMovement()) + " foe " + hex(a.getDeltaMovement())
								+ " guard " + (guard != null) + " stunned " + DarktideStatus.stunned(b) + " down " + down(b) + " broken " + Posture.broken(b) + " wear " + Float.toHexString(Posture.wear(b)));
							out.tried("whole bouts");
							Guard.hold(b, false, GuardStance.MIDDLE);
							run(level, 60, a, b);
							swing.stop();
							b.discard();
							count++;
						}
					}
				}
			}
		} finally {
			BladeBind.test = null;
		}
	}

	private static String hex(final Vec3 at) {
		return Double.toHexString(at.x) + "," + Double.toHexString(at.y) + "," + Double.toHexString(at.z);
	}

	private static boolean down(final LivingEntity body) {
		return Tripped.tripped(body) || KitchenCompat.limpMob(body);
	}

	// ---------------------------------------------------------------- what a broken posture does

	public static void breaks(final Sums out, final ServerLevel level, final Vec3 middle) {
		final ServerPlayer foe = player(level, "flesh_breaker");
		stand(foe, middle.add(0, 0, -1.6), 0.0F, 0.0F, 0.0F, stack(Style.SWORD), ItemStack.EMPTY, HumanoidArm.RIGHT, 0);
		for (EntityType<?> type : List.of(EntityTypes.PILLAGER, EntityTypes.VINDICATOR, EntityTypes.EVOKER, EntityTypes.VILLAGER, EntityTypes.ZOMBIE, EntityTypes.HUSK, EntityTypes.DROWNED,
			EntityTypes.SKELETON, EntityTypes.WITHER_SKELETON, EntityTypes.PIGLIN, EntityTypes.PIGLIN_BRUTE, EntityTypes.ZOMBIFIED_PIGLIN, EntityTypes.ENDERMAN, EntityTypes.IRON_GOLEM,
			EntityTypes.WOLF, EntityTypes.COW, EntityTypes.HORSE, EntityTypes.PIG, EntityTypes.POLAR_BEAR, EntityTypes.RAVAGER, EntityTypes.HOGLIN, EntityTypes.SPIDER, EntityTypes.CREEPER)) {
			for (boolean heavy : new boolean[] {false, true}) {
				int fell = 0, stunned = 0, reeling = 0;
				for (int i = 0; i < 20; i++) {
					final Mob body = spawn(level, type, middle);
					body.setNoAi(false);
					body.getRandom().setSeed(i);
					level.getRandom().setSeed(i);
					Posture.breakGuard(body, foe, heavy);
					fell += down(body) ? 1 : 0;
					stunned += DarktideStatus.stunned(body) ? 1 : 0;
					reeling += Stagger.reeling(body) ? 1 : 0;
					body.discard();
				}
				out.line("break " + type.toShortString() + (heavy ? " heavy" : " light") + ": down " + fell + ", stunned " + stunned + ", off balance " + reeling + " of 20");
			}
		}
	}

	// ---------------------------------------------------------------- the crowd

	private static Method shove;

	/** {@code owner} bashes with the guard now: the very method the game calls as a guard bash lands. */
	public static void guardBash(final LivingEntity owner) {
		try {
			if (shove == null) {
				shove = Guard.class.getDeclaredMethod("shove");
				shove.setAccessible(true);
			}
			shove.invoke(Guard.of(owner));
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	public static void crowd(final boolean on) {
		ArmedHumanoids.testArmed = on ? true : null;
	}

	public static ItemStack weapon(final int i) {
		return stack(Style.WEAPONS.get(i % Style.WEAPONS.size()));
	}

	public static boolean striking(final Mob body) {
		return Swing.busy(body);
	}

	public static boolean isDown(final LivingEntity body) {
		return down(body);
	}
}
