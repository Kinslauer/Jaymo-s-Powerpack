package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.client.films.TeaserCity.Flight;
import com.jaymoskingdoms.client.films.TeaserCity.Place;
import com.jaymoskingdoms.client.films.TeaserCity.Scene;
import com.jaymoskingdoms.creatures.Creatures;
import com.jaymoskingdoms.creatures.Shapeshifter;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** The teaser's stolen crown: the king alone on his throne at night, the camera closing on his face until it slips; then the true king, chained in a vault under his own keep. */
final class CityCrown {
	private CityCrown() {
	}

	/** The king's face with so many eighths of it gone to the thing that wears it (the game's shapeshifter, whose head lies 19 rows down its sheet). */
	static String face(int eighths) {
		return eighths <= 0 ? CityHall.KING : CityHall.KING + FilmGear.DRESSED + FilmGear.MASK + "creatures/shapeshifter:" + Math.round(eighths * 12.5F) + ":19";
	}

	/** The king alone. */
	static final class Alone extends Scene {
		/**
		 * When his face slips for good (ticks into the shot), and before it the two flickers of what is under it:
		 * {from this tick, so many eighths of his face are gone}. After the slip an eighth more goes about every tick and a half.
		 */
		static final int SLIP = 31, SHIVERS = SLIP - 10;
		static final int[][] FLICKERS = {{21, 3}, {23, 0}, {27, 5}, {29, 1}, {31, 2}};
		static final double GOING = 13.0 / 20.0;
		private CityFolk.@Nullable Folk king;
		private int gone;

		Alone(TeaserCity city) {
			super(city, TeaserCity.CROWN_A, TeaserCity.CROWN_B);
			// (the year's snow whites out the street before it; his own dark takes him at the end)
			this.veilOut = TeaserCity.WHITE;
			this.falls = 14.0F;
			this.lifts = 6.0F;
		}

		@Override
		List<Vec3> needs() {
			return List.of(TeaserCity.middle(this.city.throne), TeaserCity.middle(this.city.hallMid));
		}

		@Override
		long hour() {
			return TeaserCity.NIGHT;
		}

		@Override
		void fit() {
			CityHall hall = this.city.hall;
			hall.read();
			double room = Math.max(1.5, hall.length() - 1.2), face = CityHall.KING_FACE - 1.07;
			Flight alone = this.flight(this.from, this.to);
			// {ticks in, out from the chair, aside, the eye's height, what it looks at's height, the lens}
			double[][] keys = {{0, 6.3, 1.5, 0.6, 0.95, 42}, {24, 2.9, 0.6, 0.95, 1.0, 36}, {42, 1.4, 0.1, 1.1, 1.05, 34}, {55, 0.9, -0.05, 1.09, 1.07, 34}, {66, 0.35, -0.125, 1.075, 1.072, 34}};
			for (double[] k : keys) {
				double d = Math.min(k[1] + 0.3, room);
				alone.key(this.from + k[0], hall.court.at(d, -hall.within(d, k[2]), k[3] + face), hall.court.at(0.3, 0.0, k[4] + face), k[5], 0.2);
			}
			alone.fly();
		}

		@Override
		void enter() {
			CityHall hall = this.city.hall;
			Place k = hall.court;
			float out = k.yaw(1.0, 0.0);
			this.gone = 0;
			this.king = this.add(CityFolk.put(this, CityHall.KING, hall.throne(), out, 1.0F));
			if (this.king != null) {
				LoreFilmClient.hold(this.f, this.king.a, EquipmentSlot.HEAD, CityHall.CROWN);
				this.act(this.king, "town_sit");
				// (every face he will show, made now, so none is made in the middle of the shot)
				for (int i = 1; i <= 8; i++) {
					FilmGear.texture(face(i), FilmGear.key(this.king.e));
				}
			}
			// his guard, far down the hall by its walls: no one near him
			List<Vec3> taken = new ArrayList<>();
			int guards = 0;
			for (double d : new double[] {Mth.clamp(hall.length() * 0.45, 2.6, 7.0), Mth.clamp(hall.length() * 0.85, 5.2, 13.0)}) {
				for (int way = -1; way <= 1; way += 2) {
					double over = hall.room(d, way) - 0.7;
					Vec3 p = over < 2.6 ? null : hall.stand(d, way * over);
					boolean free = p != null;
					for (Vec3 other : taken) {
						free &= p != null && other.distanceTo(p) >= 1.5;
					}
					if (free) {
						taken.add(p);
						Vec3 across = hall.at(d, 0.0, 0.0);
						this.add(CityFolk.guard(this, guards++, p, CityFolk.yawTo(across.x - p.x, across.z - p.z)));
					}
				}
			}
			for (int way = -1; way <= 1; way += 2) {
				Vec3 p = hall.stand(-0.1, way * (hall.table() ? 2.4 : 1.9));
				if (p != null) {
					this.standard(p, out, (float)Math.min(TeaserField.STANDARD, hall.headroom(1.0) + hall.court.y + hall.floor(1.0) - hall.ground() - 0.4));
				}
			}
		}

		@Override
		void tick(int t) {
			int in = t - this.from, gone = 0;
			for (int[] flicker : FLICKERS) {
				gone = in >= flicker[0] ? flicker[1] : gone;
			}
			if (in > SLIP) {
				gone = Math.min(8, 2 + (int)((in - SLIP) * GOING));
			}
			if (this.king != null && gone != this.gone) {
				this.gone = gone;
				this.king.e.skin = face(gone);
			}
			if (in == SHIVERS) {
				this.act(this.king, "town_sit_slip");
			}
			if (in == SLIP && this.king != null) {
				// (what the game's own gives out when it is found: a husk's breath, pitched down)
				LoreFilmClient.sound(this.f, this.king.at().add(0.0, 1.4, 0.0), SoundEvents.HUSK_AMBIENT, 0.6F, 0.9F);
			}
		}

		@Override
		void leave() {
			super.leave();
			this.king = null;
		}
	}

	/** The vault under the keep. */
	static final class Vault extends Scene {
		/** How far under the lowest of the keep's floors the vault's own floor is, its inside half-width, its height inside, and how high the way up out of it runs. */
		static final int DEEP = 26, HALF = 2, HIGH = 3, SHAFT = 14;
		/** Where the king kneels (from the middle of the vault's floor), how high his face is, and where his wrists are: aside of him and up. */
		static final double KNEELS = -1.25, FACE = 1.0, WRIST_ASIDE = 0.98, WRIST_UP = 1.15, CHAIN_HIGH = 2.55, CHAIN_BACK = -1.9, CHAIN_SAG = 0.06;
		/** When the nearer of the things turns to look at whoever is there, and for how long (ticks into the shot). */
		static final int LOOKS = 44, LOOKS_FOR = 10;
		/** The vault floor's middle block. */
		private BlockPos floor = BlockPos.ZERO;
		private final List<Shapeshifter> things = new ArrayList<>();
		private float lookFrom, lookTo;

		Vault(TeaserCity city) {
			super(city, TeaserCity.CROWN_B, TeaserCity.ROOST);
			this.falls = 4.0F;
			this.lifts = 7.0F;
		}

		@Override
		List<Vec3> needs() {
			return List.of(TeaserCity.middle(this.city.throne), TeaserCity.middle(this.city.hallMid));
		}

		@Override
		long hour() {
			return TeaserCity.NIGHT;
		}

		/** A point of the vault: {@code x, y, z} from the middle of its floor (z: toward the way up). */
		private Vec3 at(double x, double y, double z) {
			return new Vec3(this.floor.getX() + 0.5 + x, this.floor.getY() + y, this.floor.getZ() + 0.5 + z);
		}

		@Override
		void fit() {
			TeaserCity c = this.city;
			// under the keep, deeper than anything of the castle's: nothing built is touched, and nothing of it is seen
			int low = Math.min(c.throne.getY(), Math.min(c.door.getY(), c.cellar.getY())) - DEEP;
			this.floor = new BlockPos(c.throne.getX(), Math.max(this.f.level.getMinY() + 3, low), c.throne.getZ());
			Flight vault = this.flight(this.from, this.to);
			double shaft = HALF + 2.32;
			// (the drawn film's way through it: his face, back from him to the things that keep him, round to the ladder, and up it into the day)
			vault.key(this.from, this.at(0.14, FACE, KNEELS + 0.8), this.at(0.02, FACE, KNEELS), 60);
			vault.key(this.from + 12, this.at(0.2, FACE + 0.03, KNEELS + 1.05), this.at(0.02, FACE - 0.03, KNEELS), 60);
			vault.key(this.from + 38, this.at(0.7, 1.7, 2.1), this.at(-0.1, 0.95, -1.4), 60);
			vault.key(this.from + 52, this.at(0.2, 1.5, 2.45), this.at(-0.06, 1.05, -1.2), 60);
			vault.key(this.from + 66, this.at(0.0, 1.3, shaft - 0.07), this.at(0.0, 1.4, 1.2), 60);
			vault.key(this.from + 75, this.at(0.0, 1.5, shaft), this.at(0.0, 5.2, shaft - 0.9), 60);
			vault.key(this.from + 83, this.at(0.0, 3.6, shaft), this.at(0.0, 9.5, shaft + 0.1), 60);
			vault.key(this.to, this.at(0.0, SHAFT - 2.6, shaft), this.at(0.0, SHAFT + 4.0, shaft + 0.18), 60);
			vault.fly();
		}

		/** Old stone for the vault's walls: mostly mossed, some whole, some cracked. */
		private static BlockState stone(int x, int y, int z) {
			int mix = x * 73428767 ^ y * 912931 ^ z * 42317861;
			mix = (mix ^ mix >>> 13) * 1274126177;
			int pick = (mix >>> 8 & 0xFF) * 100 / 256;
			return (pick < 75 ? Blocks.MOSSY_STONE_BRICKS : pick < 90 ? Blocks.STONE_BRICKS : Blocks.CRACKED_STONE_BRICKS).defaultBlockState();
		}

		private void set(int x, int y, int z, BlockState state) {
			this.lend(this.floor.getX() + x, this.floor.getY() + y, this.floor.getZ() + z, state);
		}

		/** Iron links from {@code a} to {@code b}, hung a little slack. */
		private void chain(Vec3 a, Vec3 b) {
			int n = Math.max(2, (int)Math.ceil(a.distanceTo(b) / 0.9));
			Vec3 last = a;
			for (int i = 1; i <= n; i++) {
				double v = i / (double)n;
				Vec3 next = a.lerp(b, v).add(0.0, -CHAIN_SAG * 4.0 * v * (1.0 - v) * a.distanceTo(b), 0.0), d = next.subtract(last);
				float far = (float)d.length();
				Display.BlockDisplay link = this.block(Blocks.IRON_CHAIN.defaultBlockState(), last.x, last.y, last.z);
				Quaternionf turn = new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, (float)(d.x / far), (float)(d.y / far), (float)(d.z / far));
				// (the chain hangs down the middle of its block: that line is laid from one point to the next)
				Vector3f off = turn.transform(new Vector3f(0.5F, 0.0F, 0.5F));
				link.setTransformation(new Transformation(new Vector3f(-off.x, -off.y, -off.z), turn, new Vector3f(1.0F, far, 1.0F), null));
				last = next;
			}
		}

		@Override
		void enter() {
			// the vault: a box of old stone, a doorway in one wall, and a ladder up a shaft behind it
			int wall = HALF + 1;
			for (int x = -wall; x <= wall; x++) {
				for (int z = -wall; z <= wall; z++) {
					for (int y = -1; y <= HIGH; y++) {
						boolean shell = Math.abs(x) == wall || Math.abs(z) == wall || y == -1 || y == HIGH;
						this.set(x, y, z, shell ? stone(x, y, z) : Blocks.AIR.defaultBlockState());
					}
				}
			}
			this.set(0, 0, wall, Blocks.AIR.defaultBlockState());
			this.set(0, 1, wall, Blocks.AIR.defaultBlockState());
			for (int y = -1; y <= SHAFT + 1; y++) {
				for (int x = -1; x <= 1; x++) {
					for (int z = wall; z <= wall + 2; z++) {
						boolean way = x == 0 && z == wall + 1 && y >= 0 && y <= SHAFT;
						if (z == wall && y <= HIGH) {
							continue;
						}
						this.set(x, y, z, way ? y < SHAFT ? Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH) : Blocks.LIGHT.defaultBlockState()
							: y == SHAFT + 1 && x == 0 && z == wall + 1 ? Blocks.SNOW_BLOCK.defaultBlockState() : stone(x, y, z));
					}
				}
			}
			this.set(0, HIGH - 1, 0, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
			this.set(-HALF, HIGH - 1, -HALF, Blocks.COBWEB.defaultBlockState());
			this.set(HALF, HIGH - 1, -HALF, Blocks.COBWEB.defaultBlockState());
			this.set(HALF, 0, HALF, Blocks.COBWEB.defaultBlockState());
			this.set(-HALF, 0, -HALF, Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
			this.set(HALF, 0, -HALF, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
			this.set(1, 0, HALF, Blocks.SKELETON_SKULL.defaultBlockState().setValue(SkullBlock.ROTATION, 3));
			// the true king, on his knees, hung by both wrists from the wall behind him; no crown
			Vec3 kneels = this.at(0.0, 0.0, KNEELS);
			CityFolk.Folk king = this.add(CityFolk.put(this, CityHall.KING, kneels, CityFolk.yawTo(0.0, 1.0), 1.0F));
			if (king != null) {
				king.e.close = true;
				this.act(king, "town_chained");
				for (int hand = -1; hand <= 1; hand += 2) {
					Vec3 wrist = kneels.add(hand * WRIST_ASIDE, WRIST_UP, 0.05);
					this.chain(wrist, this.at(hand * (HALF + 0.5), CHAIN_HIGH, CHAIN_BACK));
					Display.BlockDisplay cuff = this.block(Blocks.NETHERITE_BLOCK.defaultBlockState(), wrist.x, wrist.y, wrist.z);
					cuff.setTransformation(new Transformation(new Vector3f(-0.15F, -0.06F, -0.15F), null, new Vector3f(0.3F, 0.12F, 0.3F), null));
				}
			}
			// the things that keep him: the game's own, as they are under the faces they take
			double[][] stand = {{-1.55, -0.2}, {1.65, -0.75}};
			for (double[] where : stand) {
				Shapeshifter thing = Creatures.SHAPESHIFTER.create(this.f.level, EntitySpawnReason.LOAD);
				if (thing == null) {
					continue;
				}
				Vec3 p = this.at(where[0], 0.0, where[1]);
				float yaw = CityFolk.yawTo(kneels.x - p.x, kneels.z - p.z);
				thing.setId(LoreFilmClient.propId());
				thing.snapTo(p.x, p.y, p.z, yaw, 0.0F);
				thing.yBodyRot = thing.yBodyRotO = thing.yHeadRot = thing.yHeadRotO = yaw;
				this.f.level.addEntity(thing);
				this.f.props.add(thing);
				this.props.add(thing);
				this.things.add(thing);
			}
			if (!this.things.isEmpty()) {
				Shapeshifter near = this.things.get(0);
				double[] shot = this.flights.get(0).shot(this.from + LOOKS + LOOKS_FOR);
				this.lookFrom = near.yHeadRot;
				this.lookTo = this.lookFrom + Mth.clamp(Mth.wrapDegrees(CityFolk.yawTo(this.f.origin.x + shot[0] - near.getX(), this.f.origin.z + shot[2] - near.getZ()) - this.lookFrom), -70.0F, 70.0F);
			}
			LoreFilmClient.sound(this.f, kneels, SoundEvents.CHAIN_PLACE, 0.6F, 0.7F);
		}

		@Override
		void tick(int t) {
			int in = t - this.from;
			for (int i = 0; i < this.things.size(); i++) {
				Shapeshifter thing = this.things.get(i);
				float yaw = thing.yBodyRot, head = i == 0 ? Mth.lerp(Mth.clamp((in - LOOKS) / (float)LOOKS_FOR, 0.0F, 1.0F), this.lookFrom, this.lookTo) : yaw;
				// (held where it stands: a thing of the game's own would wander)
				thing.setPos(thing.xo, thing.yo, thing.zo);
				thing.setYRot(yaw);
				thing.yBodyRotO = thing.yBodyRot = yaw;
				thing.yHeadRotO = thing.yHeadRot;
				thing.yHeadRot = head;
			}
			if (in == LOOKS && !this.things.isEmpty()) {
				LoreFilmClient.sound(this.f, this.things.get(0).position(), SoundEvents.HUSK_AMBIENT, 0.6F, 0.8F);
			}
			if (in == 20 || in == 58) {
				LoreFilmClient.sound(this.f, this.at(0.0, 1.4, KNEELS), SoundEvents.CHAIN_STEP, 0.7F, 0.6F);
			}
		}

		@Override
		void leave() {
			super.leave();
			this.things.clear();
		}
	}
}
