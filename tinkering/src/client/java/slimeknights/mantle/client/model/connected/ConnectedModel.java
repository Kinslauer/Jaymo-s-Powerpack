package slimeknights.mantle.client.model.connected;

import com.google.gson.JsonSyntaxException;
import com.mojang.math.Quadrant;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.client.model.loading.v1.CustomUnbakedBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.resources.model.cuboid.CuboidModelElement;
import net.minecraft.client.resources.model.cuboid.UnbakedCuboidGeometry;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.Plane;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4fc;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.client.model.util.RetexturedQuads;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Block model whose textures join up with the same block next to it, such as clear glass.
 *
 * <p>Used from a block state file in place of a plain variant:
 * <pre>{ "fabric:type": "mantle:connected", "model": "mod:block/glass", "connection": { "textures": { "all": "cornerless_full" } } }</pre>
 * Each connected texture has the textures for its joined forms in a folder of the same name, named by
 * {@link ConnectedModelRegistry}. Every form of every face is baked with the model; the forms for a set of connections
 * are put together the first time that set is met.
 */
public class ConnectedModel implements BlockStateModel {
  /** Model type ID */
  public static final Identifier ID = Mantle.getResource("connected");
  private static final Identifier MARKER = Mantle.getResource("connected_marker");

  /** Faces of the model, in the order they were baked */
  private final List<Face> faces;
  /** Rotation of the model in the world */
  private final Matrix4fc rotation;
  /** Function to run to check if this block connects to another */
  private final BiPredicate<BlockState,BlockState> connectionPredicate;
  /** Sides of the model to check for connections */
  private final List<Direction> sides;
  private final boolean useAmbientOcclusion;
  private final Material.Baked particle;
  /** Parts for each set of connections, a 6 bit number with each bit representing a direction of the unrotated model */
  private final AtomicReferenceArray<BlockStateModelPart> parts = new AtomicReferenceArray<>(64);
  /** Part for no connections */
  private final BlockStateModelPart normal;

  /**
   * One face of the model
   * @param side        Side of the block that hides this face, null if none
   * @param quads       Quad for each of the 16 ways to connect, or a single quad for a face that never connects
   * @param directions  For the texture's up, down, left and right by {@link Direction#get2DDataValue()}, the side of the unrotated model it is on
   */
  private record Face(@Nullable Direction side, BakedQuad[] quads, int[] directions) {
    /** Gets the quad for the given set of connections */
    private BakedQuad get(int connections) {
      if (quads.length == 1) {
        return quads[0];
      }
      int key = 0;
      for (int i = 0; i < 4; i++) {
        if ((connections & (1 << directions[i])) != 0) {
          key |= 1 << i;
        }
      }
      return quads[key];
    }
  }

  private ConnectedModel(List<Face> faces, Matrix4fc rotation, BiPredicate<BlockState,BlockState> connectionPredicate, List<Direction> sides, boolean useAmbientOcclusion, Material.Baked particle) {
    this.faces = faces;
    this.rotation = rotation;
    this.connectionPredicate = connectionPredicate;
    this.sides = sides;
    this.useAmbientOcclusion = useAmbientOcclusion;
    this.particle = particle;
    this.normal = getPart(0);
  }

  /** Registers the model; called once at client start-up */
  public static void register() {
    CustomUnbakedBlockStateModel.register(ID, Unbaked.MAP_CODEC);
  }

  /** Gets the set of sides this block connects on */
  private int getConnections(BlockAndTintGetter level, BlockPos pos, BlockState state) {
    int connections = 0;
    for (Direction side : sides) {
      if (connectionPredicate.test(state, level.getBlockState(pos.relative(Direction.rotate(rotation, side))))) {
        connections |= 1 << side.get3DDataValue();
      }
    }
    return connections;
  }

  /** Gets the part for the given set of connections */
  private BlockStateModelPart getPart(int connections) {
    BlockStateModelPart part = parts.get(connections);
    if (part == null) {
      QuadCollection.Builder builder = new QuadCollection.Builder();
      for (Face face : faces) {
        RetexturedQuads.add(builder, face.side, face.get(connections));
      }
      part = new SimpleModelWrapper(builder.build(), useAmbientOcclusion, particle);
      parts.set(connections, part);
    }
    return part;
  }

  @Override
  public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
    output.add(normal);
  }

  @Override
  public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cullTest) {
    getPart(getConnections(level, pos, state)).emitQuads(emitter, cullTest);
  }

  @Override
  public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
    return getPart(getConnections(level, pos, state));
  }

  @Override
  public Material.Baked particleMaterial() {
    return particle;
  }

  @Override
  public int materialFlags() {
    return normal.materialFlags();
  }


  /* Rotations */

  /**
   * Gets the direction rotated
   * @param direction  Original direction to rotate
   * @param rotation   Rotation origin, aka the face of the block we are looking at. As a result, UP is identity
   * @return  Rotated direction
   */
  private static Direction rotateDirection(Direction direction, Direction rotation) {
    if (rotation == Direction.UP) {
      return direction;
    }
    if (rotation == Direction.DOWN) {
      // Z is backwards on the bottom
      if (direction.getAxis() == Axis.Z) {
        return direction.getOpposite();
      }
      // X is normal
      return direction;
    }
    // sides all just have the next side for left and right, and consistent up and down
    return switch (direction) {
      case NORTH -> Direction.UP;
      case SOUTH -> Direction.DOWN;
      case EAST -> rotation.getCounterClockWise();
      case WEST -> rotation.getClockWise();
      default -> throw new IllegalArgumentException("Direction must be horizontal axis");
    };
  }

  /**
   * Gets a transform function based on the block part UV and block face
   * @param side  Block face in question
   * @param face  Face with its texture coordinates and rotation
   * @return  Direction transform function
   */
  private static Function<Direction,Direction> getTransform(Direction side, CuboidFace face) {
    // final transform switches from face (NSWE) to world direction, the rest are composed in to apply first
    Function<Direction,Direction> transform = d -> rotateDirection(d, side);

    // flipping
    CuboidFace.UVs uvs = face.uvs();
    if (uvs != null) {
      boolean flipU = uvs.minU() > uvs.maxU();
      boolean flipV = uvs.minV() > uvs.maxV();
      if (flipU || flipV) {
        transform = transform.compose(d -> (d.getAxis() == Axis.X ? flipU : flipV) ? d.getOpposite() : d);
      }
    }

    // rotation
    Quadrant rotation = face.rotation();
    if (rotation == Quadrant.R90) {
      return transform.compose(Direction::getClockWise);
    }
    if (rotation == Quadrant.R180) {
      return transform.compose(Direction::getOpposite);
    }
    if (rotation == Quadrant.R270) {
      return transform.compose(Direction::getCounterClockWise);
    }
    return transform;
  }


  /* Loading */

  /**
   * Which textures connect and to what
   * @param textures   Map of texture name to index of suffixes (indexed as 0bENWS)
   * @param predicate  Function to run to check if this block connects to another
   * @param sides      Sides of the model to check for connections
   */
  public record Connection(Map<String,String[]> textures, BiPredicate<BlockState,BlockState> predicate, List<Direction> sides) {
    public static final MapCodec<Connection> MAP_CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
      Codec.unboundedMap(Codec.STRING, Codec.STRING.comapFlatMap(name -> read(() -> ConnectedModelRegistry.getType(name)), types -> "unknown")).fieldOf("textures").forGetter(Connection::textures),
      Codec.STRING.comapFlatMap(name -> read(() -> ConnectedModelRegistry.getPredicate(name)), predicate -> "unknown").optionalFieldOf("predicate").forGetter(connection -> Optional.of(connection.predicate)),
      Direction.CODEC.listOf().optionalFieldOf("sides", List.of(Direction.values())).forGetter(Connection::sides)
    ).apply(inst, (textures, predicate, sides) -> new Connection(textures, predicate.orElseGet(() -> ConnectedModelRegistry.getPredicate("block")), sides)));

    /** Turns the registry's errors into codec errors */
    private static <T> DataResult<T> read(Supplier<T> supplier) {
      try {
        return DataResult.success(supplier.get());
      } catch (JsonSyntaxException e) {
        return DataResult.error(e::getMessage);
      }
    }
  }

  /**
   * Model before baking
   * @param variant     Model file and its rotation, as a plain block state variant has
   * @param connection  Which textures connect and to what
   */
  public record Unbaked(Variant variant, Connection connection) implements CustomUnbakedBlockStateModel {
    public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
      Variant.MAP_CODEC.forGetter(Unbaked::variant),
      Connection.MAP_CODEC.codec().fieldOf("connection").forGetter(Unbaked::connection)
    ).apply(inst, Unbaked::new));

    @Override
    public MapCodec<Unbaked> codec() {
      return MAP_CODEC;
    }

    @Override
    public void resolveDependencies(Resolver resolver) {
      variant.resolveDependencies(resolver);
    }

    @Override
    public BlockStateModel bake(ModelBaker baker) {
      ResolvedModel model = baker.getModel(variant.modelLocation());
      TextureSlots textures = model.getTopTextureSlots();
      ModelState state = variant.modelState().asModelState();
      if (!(model.getTopGeometry() instanceof UnbakedCuboidGeometry(List<CuboidModelElement> elements))) {
        Mantle.logger.error("Model {} has no elements, it will not connect", model.debugName());
        return new SingleVariant(variant.bake(baker));
      }

      // a face connects if setting a connected texture changes the texture the face ends up with
      Map<String,TextureSlots> marked = new HashMap<>();
      for (String name : connection.textures.keySet()) {
        if (textures.getMaterial(name) != null) {
          marked.put(name, RetexturedQuads.withTexture(model, List.of(name), MARKER));
        }
      }

      List<Face> faces = new ArrayList<>();
      for (CuboidModelElement element : elements) {
        for (Entry<Direction,CuboidFace> entry : element.faces().entrySet()) {
          CuboidFace face = entry.getValue();
          String connected = null;
          for (Entry<String,TextureSlots> check : marked.entrySet()) {
            Material material = check.getValue().getMaterial(face.texture());
            if (material != null && MARKER.equals(material.sprite())) {
              connected = check.getKey();
              break;
            }
          }
          if (connected == null) {
            addFace(baker, model, state, textures, element, entry.getKey(), face, null, null, faces);
          } else {
            addFace(baker, model, state, textures, element, entry.getKey(), face, connected, connection.textures.get(connected), faces);
          }
        }
      }
      return new ConnectedModel(List.copyOf(faces), state.transformation().getMatrix(), connection.predicate, connection.sides, model.getTopAmbientOcclusion(), model.resolveParticleMaterial(textures, baker));
    }

    /** Bakes a single face in each form it can take */
    private static void addFace(ModelBaker baker, ResolvedModel model, ModelState state, TextureSlots textures, CuboidModelElement element, Direction side, CuboidFace face, @Nullable String name, @Nullable String[] suffixes, List<Face> output) {
      BakedQuad[] quads = new BakedQuad[suffixes == null ? 1 : 16];
      Direction cullSide = face.cullForDirection() == null ? null : Direction.rotate(state.transformation().getMatrix(), face.cullForDirection());
      CuboidModelElement single = new CuboidModelElement(element.from(), element.to(), Map.of(side, face), element.rotation(), element.shadeDirectionOverride(), element.lightEmission());
      for (int i = 0; i < quads.length; i++) {
        TextureSlots slots = textures;
        if (suffixes != null && !suffixes[i].isEmpty()) {
          // a model may name the texture of a form itself, otherwise it is found by its name
          Material material = textures.getMaterial(name + "_" + suffixes[i]);
          if (material == null) {
            material = textures.getMaterial(name).withSuffix("/" + suffixes[i]);
          }
          slots = RetexturedQuads.withTexture(model, List.of(name), material);
        }
        List<BakedQuad> baked = UnbakedCuboidGeometry.bake(List.of(single), slots, baker, state, model).getQuads(cullSide);
        if (baked.isEmpty()) {
          // flat elements have no faces along their edge
          return;
        }
        quads[i] = baked.getFirst();
      }
      int[] directions = new int[4];
      if (suffixes != null) {
        Function<Direction,Direction> transform = getTransform(side, face);
        for (Direction direction : Plane.HORIZONTAL) {
          directions[direction.get2DDataValue()] = transform.apply(direction).get3DDataValue();
        }
      }
      output.add(new Face(cullSide, quads, directions));
    }
  }
}
