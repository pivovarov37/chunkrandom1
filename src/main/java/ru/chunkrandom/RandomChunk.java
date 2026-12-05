package ru.chunkrandom;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.storage.LevelResource;

/** Работает только на сервере (у создателя мира). */
public final class RandomChunk {
    private static final int FLAGS = 2 | 16; // отправить клиентам, не будить соседей
    private static final Random RANDOM = new Random();
    private static MinecraftServer current;
    private static final Set<String> done = new HashSet<>();
    private static final List<Block> choices = new ArrayList<>();

    private RandomChunk() {}

    private static Path file() {
        return current.getWorldPath(LevelResource.ROOT).resolve("chunkrandom_done.txt");
    }

    private static void use(MinecraftServer server) {
        if (server == current) return;
        current = server;
        done.clear();
        choices.clear();
        try {
            if (Files.exists(file())) done.addAll(Files.readAllLines(file(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("chunkrandom: не удалось прочитать список", e);
        }
    }

    /** Только цельные блоки: без сыпучих, жидкостей, сундуков, бедрока и TNT. */
    private static void fillChoices(ServerLevel level) {
        for (Block block : BuiltInRegistries.BLOCK) {
            BlockState s = block.defaultBlockState();
            if (!s.isAir() && !s.hasBlockEntity() && s.getFluidState().isEmpty()
                    && s.getDestroySpeed(level, BlockPos.ZERO) >= 0
                    && s.isCollisionShapeFullBlock(level, BlockPos.ZERO)
                    && !(block instanceof FallingBlock) && block != Blocks.TNT) {
                choices.add(block);
            }
        }
    }

    public static void tick(MinecraftServer server) {
        use(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator()) continue;
            ServerLevel level = (ServerLevel) player.level();
            int cx = player.getBlockX() >> 4;
            int cz = player.getBlockZ() >> 4;
            String key = level.dimension().toString() + " " + cx + " " + cz;
            if (done.contains(key)) continue;
            LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) continue;
            if (choices.isEmpty()) fillChoices(level);

            Block block = choices.get(RANDOM.nextInt(choices.size()));
            convert(level, chunk, cx, cz, block.defaultBlockState());
            done.add(key);
            try {
                Files.write(file(), List.of(key), StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                System.err.println("chunkrandom: не удалось сохранить: " + e);
            }
            server.getPlayerList().broadcastSystemMessage(
                    Component.literal("Чанк превратился в " + BuiltInRegistries.BLOCK.getKey(block)), false);
        }
    }

    private static void convert(ServerLevel level, LevelChunk chunk, int cx, int cz, BlockState target) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section.hasOnlyAir()) continue;
            int baseY = level.getSectionYFromSectionIndex(i) << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = section.getBlockState(x, y, z);
                        // Воздух, сундуки и прочее с содержимым, бедрок и порталы не трогаем.
                        if (state.isAir() || state.hasBlockEntity()) continue;
                        pos.set((cx << 4) + x, baseY + y, (cz << 4) + z);
                        if (state.getDestroySpeed(level, pos) < 0 && state.getFluidState().isEmpty()) continue;
                        // Трава и цветы исчезают, чтобы не замуровать игрока.
                        boolean plant = state.getFluidState().isEmpty()
                                && state.getCollisionShape(level, pos).isEmpty();
                        level.setBlock(pos, plant ? Blocks.AIR.defaultBlockState() : target, FLAGS);
                    }
                }
            }
        }
    }
}
