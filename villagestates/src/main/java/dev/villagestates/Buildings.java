package dev.villagestates;

import dev.villagestates.sim.Culture;
import dev.villagestates.sim.Era;
import dev.villagestates.sim.Settlement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Постройки эпох в трёх стилях. Строятся по одной, когда игрок рядом. */
public final class Buildings {
    private record Style(Block wall, Block pillar, Block floor, Block base, Block stairs, Block slab, Block fence) {
    }

    private static Style style(Culture culture) {
        return switch (culture) {
            case NORTH -> new Style(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_LOG, Blocks.SPRUCE_PLANKS,
                    Blocks.COBBLESTONE, Blocks.DARK_OAK_STAIRS, Blocks.DARK_OAK_SLAB, Blocks.SPRUCE_FENCE);
            case DESERT -> new Style(Blocks.SMOOTH_SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.ACACIA_PLANKS,
                    Blocks.SANDSTONE, Blocks.SANDSTONE_STAIRS, Blocks.SANDSTONE_SLAB, Blocks.ACACIA_FENCE);
            case FOREST -> new Style(Blocks.OAK_PLANKS, Blocks.OAK_LOG, Blocks.OAK_PLANKS,
                    Blocks.MOSSY_COBBLESTONE, Blocks.OAK_STAIRS, Blocks.OAK_SLAB, Blocks.OAK_FENCE);
        };
    }

    /** Ширина и глубина постройки каждой эпохи. */
    private static final int[][] SIZE = {{5, 5}, {9, 7}, {15, 15}, {9, 9}, {11, 9}};

    public static void tick(ServerPlayer player, StateData data) {
        ServerLevel level = player.serverLevel();
        for (Settlement s : data.world.settlements) {
            if (s.built > data.world.era().ordinal()) continue;
            if (Math.hypot(player.getX() - s.x, player.getZ() - s.z) > 96) continue;
            Era era = Era.values()[s.built];
            int w = SIZE[s.built][0], d = SIZE[s.built][1];
            BlockPos origin = findSite(level, s, w, d);
            if (origin == null) continue;
            build(level, origin, era, s);
            s.built++;
            data.setDirty();
            ServerEvents.broadcast(level.getServer(),
                    s.name + " возводит постройку (" + era.title + "): x=" + origin.getX() + " z=" + origin.getZ());
            return;
        }
    }

    private static int top(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
    }

    private static boolean natural(BlockState state) {
        return state.getFluidState().isEmpty() && (state.is(BlockTags.DIRT) || state.is(BlockTags.SAND)
                || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.TERRACOTTA)
                || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.GRAVEL) || state.is(Blocks.SANDSTONE)
                || state.is(Blocks.RED_SANDSTONE));
    }

    /** Ровный участок только на природных блоках, чтобы не ломать дома. */
    private static BlockPos findSite(ServerLevel level, Settlement s, int w, int d) {
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = level.random.nextDouble() * Math.PI * 2;
            double radius = 24 + level.random.nextInt(48);
            int x0 = s.x + (int) (Math.cos(angle) * radius) - w / 2;
            int z0 = s.z + (int) (Math.sin(angle) * radius) - d / 2;
            if (!loaded(level, x0 - 2, z0 - 2, x0 + w + 2, z0 + d + 2)) continue;
            int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
            boolean ok = true;
            for (int x = x0 - 1; ok && x <= x0 + w; x++) {
                for (int z = z0 - 1; ok && z <= z0 + d; z++) {
                    int y = top(level, x, z);
                    min = Math.min(min, y);
                    max = Math.max(max, y);
                    ok = natural(level.getBlockState(new BlockPos(x, y, z))) && max - min <= 3;
                }
            }
            if (ok) return new BlockPos(x0, (min + max + 1) / 2, z0);
        }
        return null;
    }

    private static boolean loaded(ServerLevel level, int x0, int z0, int x1, int z1) {
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) return false;
            }
        }
        return true;
    }

    private static void set(ServerLevel level, BlockPos o, int x, int y, int z, Block block) {
        level.setBlock(o.offset(x, y, z), block.defaultBlockState(), 3);
    }

    private static void box(ServerLevel level, BlockPos o, int x0, int y0, int z0, int x1, int y1, int z1,
                            Block block) {
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) set(level, o, x, y, z, block);
            }
        }
    }

    /** y = 0 это уровень пола. */
    private static void build(ServerLevel level, BlockPos o, Era era, Settlement s) {
        Style st = style(s.culture);
        int w = SIZE[era.ordinal()][0], d = SIZE[era.ordinal()][1];
        box(level, o, 0, 1, 0, w - 1, 12, d - 1, Blocks.AIR);
        box(level, o, 0, -3, 0, w - 1, -1, d - 1, st.base);
        box(level, o, 0, 0, 0, w - 1, 0, d - 1, st.floor);
        Block flag = flag(s.realm);
        switch (era) {
            case WOOD -> tower(level, o, st, flag);
            case IRON -> {
                house(level, o, st, w, d, 4, st.wall);
                roof(level, o, st, s.culture, w, d, 5);
                set(level, o, 2, 1, 2, Blocks.ANVIL);
                set(level, o, 3, 1, 2, Blocks.BLAST_FURNACE);
                set(level, o, w - 3, 1, 2, Blocks.SMITHING_TABLE);
            }
            case MEDIEVAL -> fortress(level, o, st, flag);
            case INDUSTRIAL -> workshop(level, o, st, s.culture);
            case FIREARMS -> arsenal(level, o, st, flag);
        }
    }

    private static Block flag(String realm) {
        Block[] wools = {Blocks.RED_WOOL, Blocks.BLUE_WOOL, Blocks.GREEN_WOOL, Blocks.ORANGE_WOOL,
                Blocks.PURPLE_WOOL, Blocks.CYAN_WOOL, Blocks.PINK_WOOL, Blocks.BROWN_WOOL,
                Blocks.WHITE_WOOL, Blocks.BLACK_WOOL, Blocks.LIME_WOOL, Blocks.YELLOW_WOOL};
        // Тот же порядок, что и в World.color().
        return wools[Math.floorMod(realm.hashCode(), wools.length)];
    }

    private static void banner(ServerLevel level, BlockPos o, Style st, Block wool, int x, int y, int z) {
        box(level, o, x, y, z, x, y + 3, z, st.fence);
        box(level, o, x + 1, y + 2, z, x + 2, y + 3, z, wool);
    }

    private static void tower(ServerLevel level, BlockPos o, Style st, Block flag) {
        for (int x : new int[]{0, 4}) {
            for (int z : new int[]{0, 4}) box(level, o, x, 1, z, x, 6, z, st.pillar);
        }
        box(level, o, 0, 6, 0, 4, 6, 4, st.floor);
        for (int i = 0; i < 5; i++) {
            set(level, o, i, 7, 0, st.fence);
            set(level, o, i, 7, 4, st.fence);
            set(level, o, 0, 7, i, st.fence);
            set(level, o, 4, 7, i, st.fence);
        }
        box(level, o, 2, 1, 2, 2, 5, 2, st.pillar);
        // Лестница на южной стороне столба, с люком в площадке.
        for (int y = 1; y <= 6; y++) set(level, o, 2, y, 3, Blocks.AIR);
        for (int y = 1; y <= 6; y++) {
            level.setBlock(o.offset(2, y, 3), Blocks.LADDER.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LadderBlock.FACING, Direction.SOUTH), 3);
        }
        banner(level, o, st, flag, 2, 7, 1);
    }

    private static void house(ServerLevel level, BlockPos o, Style st, int w, int d, int h, Block wall) {
        box(level, o, 0, 1, 0, w - 1, h, 0, wall);
        box(level, o, 0, 1, d - 1, w - 1, h, d - 1, wall);
        box(level, o, 0, 1, 0, 0, h, d - 1, wall);
        box(level, o, w - 1, 1, 0, w - 1, h, d - 1, wall);
        for (int x : new int[]{0, w - 1}) {
            for (int z : new int[]{0, d - 1}) box(level, o, x, 1, z, x, h, z, st.pillar);
        }
        box(level, o, w / 2, 1, d - 1, w / 2, 2, d - 1, Blocks.AIR);
        for (int x = 2; x < w - 2; x += 2) set(level, o, x, 2, 0, Blocks.GLASS_PANE);
        for (int z = 2; z < d - 2; z += 2) {
            set(level, o, 0, 2, z, Blocks.GLASS_PANE);
            set(level, o, w - 1, 2, z, Blocks.GLASS_PANE);
        }
        set(level, o, 1, 1, 1, Blocks.LANTERN);
        set(level, o, w - 2, 1, d - 2, Blocks.LANTERN);
    }

    private static void roof(ServerLevel level, BlockPos o, Style st, Culture culture, int w, int d, int y) {
        switch (culture) {
            case DESERT -> {
                // Плоская крыша с парапетом.
                box(level, o, 0, y, 0, w - 1, y, d - 1, st.wall);
                for (int x = 0; x < w; x += 2) {
                    set(level, o, x, y + 1, 0, st.slab);
                    set(level, o, x, y + 1, d - 1, st.slab);
                }
                for (int z = 0; z < d; z += 2) {
                    set(level, o, 0, y + 1, z, st.slab);
                    set(level, o, w - 1, y + 1, z, st.slab);
                }
            }
            case NORTH -> {
                // Высокая двускатная крыша.
                for (int i = 0; i < (w + 1) / 2; i++) {
                    for (int z = 0; z < d; z++) {
                        stair(level, o, i, y + i, z, st.stairs, Direction.EAST);
                        stair(level, o, w - 1 - i, y + i, z, st.stairs, Direction.WEST);
                    }
                    if (i + 1 <= w - 2 - i) {
                        box(level, o, i + 1, y + i, 0, w - 2 - i, y + i, 0, st.wall);
                        box(level, o, i + 1, y + i, d - 1, w - 2 - i, y + i, d - 1, st.wall);
                    }
                }
                if (w % 2 == 1) box(level, o, w / 2, y + w / 2, 0, w / 2, y + w / 2, d - 1, st.wall);
            }
            case FOREST -> {
                // Шатровая крыша.
                for (int i = 0; i * 2 < Math.min(w, d); i++) {
                    for (int x = i; x < w - i; x++) {
                        stair(level, o, x, y + i, i, st.stairs, Direction.SOUTH);
                        stair(level, o, x, y + i, d - 1 - i, st.stairs, Direction.NORTH);
                    }
                    for (int z = i + 1; z < d - 1 - i; z++) {
                        stair(level, o, i, y + i, z, st.stairs, Direction.EAST);
                        stair(level, o, w - 1 - i, y + i, z, st.stairs, Direction.WEST);
                    }
                }
            }
        }
    }

    private static void stair(ServerLevel level, BlockPos o, int x, int y, int z, Block stairs, Direction facing) {
        level.setBlock(o.offset(x, y, z), stairs.defaultBlockState().setValue(StairBlock.FACING, facing), 3);
    }

    private static void fortress(ServerLevel level, BlockPos o, Style st, Block flag) {
        Block stone = st.base == Blocks.SANDSTONE ? Blocks.CUT_SANDSTONE : Blocks.STONE_BRICKS;
        for (int i = 0; i < 15; i++) {
            box(level, o, i, 1, 0, i, 4, 0, stone);
            box(level, o, i, 1, 14, i, 4, 14, stone);
            box(level, o, 0, 1, i, 0, 4, i, stone);
            box(level, o, 14, 1, i, 14, 4, i, stone);
            if (i % 2 == 0) {
                set(level, o, i, 5, 0, stone);
                set(level, o, i, 5, 14, stone);
                set(level, o, 0, 5, i, stone);
                set(level, o, 14, 5, i, stone);
            }
        }
        for (int x : new int[]{0, 12}) {
            for (int z : new int[]{0, 12}) {
                box(level, o, x, 1, z, x + 2, 7, z + 2, stone);
                set(level, o, x + 1, 8, z + 1, Blocks.LANTERN);
                for (int dx = 0; dx <= 2; dx += 2) {
                    for (int dz = 0; dz <= 2; dz += 2) set(level, o, x + dx, 8, z + dz, stone);
                }
            }
        }
        box(level, o, 6, 1, 14, 8, 3, 14, Blocks.AIR);
        banner(level, o, st, flag, 7, 1, 7);
    }

    private static void workshop(ServerLevel level, BlockPos o, Style st, Culture culture) {
        house(level, o, st, 9, 9, 5, Blocks.BRICKS);
        roof(level, o, st, culture, 9, 9, 6);
        box(level, o, 1, 1, 1, 2, 10, 2, Blocks.BRICKS);
        set(level, o, 1, 11, 1, Blocks.CAMPFIRE);
        set(level, o, 5, 1, 2, Blocks.SMOKER);
        set(level, o, 6, 1, 2, Blocks.CRAFTING_TABLE);
        // Украшения из Create, если он установлен.
        create(level, o, 4, 1, 4, "andesite_casing");
        create(level, o, 4, 2, 4, "cogwheel");
        create(level, o, 6, 1, 5, "large_cogwheel");
    }

    private static void create(ServerLevel level, BlockPos o, int x, int y, int z, String id) {
        BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("create", id))
                .ifPresent(block -> set(level, o, x, y, z, block));
    }

    private static void arsenal(ServerLevel level, BlockPos o, Style st, Block flag) {
        house(level, o, st, 11, 9, 4, Blocks.POLISHED_DEEPSLATE);
        box(level, o, 0, 5, 0, 10, 5, 8, Blocks.DEEPSLATE_BRICKS);
        for (int x = 2; x < 9; x += 2) set(level, o, x, 2, 0, Blocks.IRON_BARS);
        box(level, o, 1, 1, 1, 3, 2, 1, Blocks.BARREL);
        set(level, o, 8, 1, 2, Blocks.SMITHING_TABLE);
        banner(level, o, st, flag, 4, 6, 4);
    }
}
