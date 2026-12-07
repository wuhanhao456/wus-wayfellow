package io.github.wuhanhao456.wayfellow.forge;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.block.Block;

/** Conservative loaded-chunk-only classifier for harvestable natural trees. */
@SuppressWarnings("deprecation")
final class NaturalTreeScanner {
    private static final Map<Block, String> TRUNK_FAMILY_CACHE = new ConcurrentHashMap<>();

    record Cluster(Set<BlockPos> logs, boolean natural) {}

    private NaturalTreeScanner() {}

    static Cluster inspect(ServerLevel level, BlockPos seed, int maximumLogs) {
        BlockState seedState = level.getBlockState(seed);
        String family = trunkFamily(seedState);
        if (family.isBlank()) return new Cluster(Set.of(), false);

        int limit = Math.max(3, maximumLogs);
        Set<BlockPos> logs = new LinkedHashSet<>();
        Set<BlockPos> visited = new LinkedHashSet<>();
        Deque<BlockPos> frontier = new ArrayDeque<>();
        BlockPos immutableSeed = seed.immutable();
        visited.add(immutableSeed);
        frontier.add(immutableSeed);
        boolean verticalPair = false;
        boolean overflow = false;
        int minX = seed.getX();
        int maxX = seed.getX();
        int minY = seed.getY();
        int maxY = seed.getY();
        int minZ = seed.getZ();
        int maxZ = seed.getZ();
        while (!frontier.isEmpty()) {
            BlockPos position = frontier.removeFirst();
            if (!level.hasChunkAt(position)) continue;
            BlockState state = level.getBlockState(position);
            if (!family.equals(trunkFamily(state))) continue;
            if (logs.size() >= limit) {
                overflow = true;
                continue;
            }
            logs.add(position);
            minX = Math.min(minX, position.getX());
            maxX = Math.max(maxX, position.getX());
            minY = Math.min(minY, position.getY());
            maxY = Math.max(maxY, position.getY());
            minZ = Math.min(minZ, position.getZ());
            maxZ = Math.max(maxZ, position.getZ());
            if (!verticalPair
                && (family.equals(trunkFamily(level.getBlockState(position.above())))
                    || family.equals(trunkFamily(level.getBlockState(position.below()))))) {
                verticalPair = true;
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        BlockPos neighbor = position.offset(dx, dy, dz);
                        if (visited.add(neighbor)) frontier.addLast(neighbor);
                    }
                }
            }
        }
        int rootedBases = 0;
        for (BlockPos log : logs) {
            if (!logs.contains(log.below()) && isNaturalSupport(level.getBlockState(log.below()))) rootedBases++;
        }
        boolean canopy = hasCanopyNearTop(level, logs, family, maxY);
        return new Cluster(
            Set.copyOf(logs),
            BuildMaterialPalettePolicy.naturalTreeShape(
                logs.size(),
                verticalPair,
                canopy,
                rootedBases,
                maxX - minX,
                maxZ - minZ,
                maxY - minY,
                overflow
            )
        );
    }

    static List<BlockPos> orderedTargets(Cluster cluster, BlockPos seed) {
        if (!cluster.natural() || !cluster.logs().contains(seed)) return List.of();
        List<BlockPos> ordered = new ArrayList<>(cluster.logs().size());
        ordered.add(seed.immutable());
        cluster.logs().stream()
            .filter(position -> !position.equals(seed))
            .sorted(Comparator
                .comparingInt((BlockPos position) -> position.getY())
                .thenComparingDouble((BlockPos position) -> position.distSqr(seed)))
            .map(BlockPos::immutable)
            .forEachOrdered(ordered::add);
        return List.copyOf(ordered);
    }

    private static String trunkFamily(BlockState state) {
        if (!state.is(BlockTags.LOGS)) return "";
        Block block = state.getBlock();
        String cached = TRUNK_FAMILY_CACHE.get(block);
        if (cached != null) return cached;
        String id = BuiltInRegistries.BLOCK.getKey(block).toString();
        String family = BuildMaterialPalettePolicy.naturalTrunkId(id)
            ? BuildMaterialPalettePolicy.naturalTrunkFamily(id)
            : "";
        if (TRUNK_FAMILY_CACHE.size() > 2048) TRUNK_FAMILY_CACHE.clear();
        TRUNK_FAMILY_CACHE.put(block, family);
        return family;
    }

    private static boolean isNaturalSupport(BlockState state) {
        return state.is(BlockTags.DIRT)
            || state.is(BlockTags.NYLIUM)
            || state.is(Blocks.MOSS_BLOCK)
            || state.is(Blocks.MANGROVE_ROOTS)
            || state.is(Blocks.MUDDY_MANGROVE_ROOTS);
    }

    private static boolean hasCanopyNearTop(
        ServerLevel level,
        Set<BlockPos> logs,
        String family,
        int highestLogY
    ) {
        boolean isCrimson = family.endsWith(":crimson");
        boolean isWarped = !isCrimson && family.endsWith(":warped");
        for (BlockPos log : logs) {
            if (log.getY() < highestLogY - 1 || !hasCanopyNearby(level, log, isCrimson, isWarped)) continue;
            return true;
        }
        return false;
    }

    private static boolean hasCanopyNearby(
        ServerLevel level,
        BlockPos trunk,
        boolean isCrimson,
        boolean isWarped
    ) {
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -1; dy <= 4; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    probe.set(trunk.getX() + dx, trunk.getY() + dy, trunk.getZ() + dz);
                    if (!level.hasChunkAt(probe)) continue;
                    BlockState state = level.getBlockState(probe);
                    if (state.isAir()) continue;
                    if (state.getBlock() instanceof LeavesBlock
                        && state.hasProperty(LeavesBlock.PERSISTENT)
                        && state.hasProperty(LeavesBlock.DISTANCE)
                        && BuildMaterialPalettePolicy.naturalLeaf(
                            state.getValue(LeavesBlock.PERSISTENT),
                            state.getValue(LeavesBlock.DISTANCE)
                        )) return true;
                    if (isCrimson && state.is(Blocks.NETHER_WART_BLOCK)) return true;
                    if (isWarped && state.is(Blocks.WARPED_WART_BLOCK)) return true;
                }
            }
        }
        return false;
    }
}
